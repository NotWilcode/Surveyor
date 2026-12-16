package dev.skysurveyor.journal;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.money.LiveMoney;
import dev.skysurveyor.settings.DevSettings;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.SummarySettings;
import dev.skysurveyor.util.DataFolder;
import dev.skysurveyor.util.Guard;
import dev.skysurveyor.util.SmallFile;

// live adapter of the journal run: clock, files, chat, toast. local chat or toast only, nothing sent
public final class LiveJournal {
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");

	private final JournalRun run;
	private final PriceCheck priceCheck = new PriceCheck();
	private final FirstRunHint firstRun = new FirstRunHint();
	private final LiveMoney money;
	private final LiveSettings settings;
	// every .jsonl write + load, in order per file
	private final ExecutorService io = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Surveyor journal");
		thread.setDaemon(true);
		return thread;
	});
	private final Saved<JournalEntry> saved = new Saved<>();
	private final Saved<MiningEntry> savedMining = new Saved<>();
	private final Saved<StashEntry> savedStash = new Saved<>();
	private final Saved<BreakEntry> savedBreaks = new Saved<>();
	private Consumer<ToastText> toasts = text -> {
	};
	private final List<Consumer<JournalEntry>> entryListeners = new ArrayList<>();
	// null b4 start. false = file unreadable + not moved, never save over it
	private Path archivedFile;
	private volatile boolean canSaveArchived = true;

	public LiveJournal(BooleanSupplier inMiningArea, BooleanSupplier inShaft, LiveMoney money, LiveSettings settings) {
		this.money = money;
		this.settings = settings;
		JournalRun.Pricer pricer = new JournalRun.Pricer() {
			@Override
			public JournalEntry withPrices(JournalEntry entry) {
				return money.withPrices(entry);
			}

			@Override
			public MiningEntry withPrices(MiningEntry entry) {
				return money.withPrices(entry);
			}
		};
		JournalRun.Output output = new JournalRun.Output() {
			@Override
			public void onShaft(JournalEntry entry) {
				onEntry(entry);
			}

			// fetches only whats stale
			@Override
			public void onMining(MiningEntry entry) {
				savedMining.append(entry);
				money.refresh();
			}

			@Override
			public void onStash(StashEntry entry) {
				savedStash.append(entry);
			}

			@Override
			public void onBreak(BreakEntry entry) {
				savedBreaks.append(entry);
			}

			@Override
			public void onArchived(Archived archived) {
				saveArchived(archived);
			}

			// local chat only, nothing sent
			@Override
			public void onPauseEnded(boolean shaft, boolean stillPaused) {
				Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal(Pauses.endedText(shaft, stillPaused)));
			}
		};
		run = new JournalRun(TextPatterns.defaults(), inMiningArea, inShaft, pricer, output, () -> settings.get().journal().tracking());
	}

	// client thread. the screen archives + restores here
	public void archive(Archived now) {
		run.archive(now);
		saveArchived(now);
	}

	private void saveArchived(Archived now) {
		Path file = archivedFile;
		if (file == null) return;
		io.execute(() -> {
			if (canSaveArchived) SmallFile.write(file, now.toJson());
		});
	}

	// readers ask this, not the adapter
	public JournalRun run() {
		return run;
	}

	public void onToast(Consumer<ToastText> listener) {
		toasts = listener;
	}

	public void addEntryListener(Consumer<JournalEntry> listener) {
		entryListeners.add(listener);
	}

	public void start(Minecraft client) {
		Path folder = DataFolder.in(client.gameDirectory.toPath());
		archivedFile = folder.resolve(Archived.FILE);
		// same io thread, so its handed in b4 the lists
		io.execute(() -> {
			Archived read = SmallFile.read(archivedFile, Archived::fromJson, Archived.NONE, "archived sessions");
			canSaveArchived = read != null;
			Archived loaded = read == null ? Archived.NONE : read;
			if (!loaded.isEmpty()) client.execute(() -> Guard.run("load archived", () -> run.archive(loaded)));
		});
		saved.load(client, new JournalFile(folder.resolve("journal.jsonl"), io), run::loadedShafts);
		savedMining.load(client, new JsonLinesFile<>(folder.resolve("mining.jsonl"), MiningEntry.class, entry -> entry.items() != null, io),
				run::loadedMining);
		savedStash.load(client, new JsonLinesFile<>(folder.resolve("stash.jsonl"), StashEntry.class, entry -> entry.grew() > 0, io),
				run::loadedStash);
		savedBreaks.load(client, new JsonLinesFile<>(folder.resolve("breaks.jsonl"), BreakEntry.class, entry -> entry.to() > entry.from(), io),
				run::loadedBreaks);
	}

	private static final class Saved<T> {
		// client thread
		boolean complete;
		private JsonLinesFile<T> file;

		void load(Minecraft client, JsonLinesFile<T> file, Consumer<List<T>> handIn) {
			this.file = file;
			file.load().thenAccept(loaded -> client.execute(() -> {
				complete = !file.failed();
				LOGGER.info("Loaded {} entries from {}", loaded.size(), file.path());
				Guard.run("load " + file.path().getFileName(), () -> handIn.accept(loaded));
			}));
		}

		// file null b4 start
		void append(T entry) {
			if (file != null) file.append(entry);
		}
	}

	public void onEvent(ShaftEvent event) {
		boolean wasRunning = run.searchRunning();
		long now = System.currentTimeMillis();
		run.onEvent(event, now);
		// prices age in a long shaft too
		Guard.run("price check", () -> {
			if (priceCheck.onEvent(event, now)) money.refresh();
		});
		logTimerStart(wasRunning);
	}

	public void onChat(String legacy) {
		run.onChat(legacy, System.currentTimeMillis());
	}

	public void onBlockHit() {
		boolean wasRunning = run.searchRunning();
		long now = System.currentTimeMillis();
		run.onBlockHit(now);
		Guard.run("price check block hit", () -> priceCheck.onBlockHit(now));
		logTimerStart(wasRunning);
	}

	// client thread
	public void tick(boolean atSpawn, boolean flask) {
		run.onTick(atSpawn, flask, System.currentTimeMillis());
	}

	public void onTabList(List<String> lines) {
		run.onTabList(lines, System.currentTimeMillis());
	}

	// client thread, every poll
	public void onEffects(Set<String> running) {
		run.onEffects(running);
	}

	// moneys io thread
	public void onElection(JsonObject json) {
		run.onElection(json, System.currentTimeMillis());
	}

	// client thread
	public Boolean togglePause() {
		return run.togglePause(System.currentTimeMillis());
	}

	// local chat only, nothing sent. client thread
	public void onTick(boolean inMines) {
		if (firstRun.check(inMines, saved.complete, run.entryCount())) {
			Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal(FirstRunHint.TEXT));
			if (settings.get().dev().autoRecord() == DevSettings.AutoRecord.MINING_AREAS) {
				Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal(FirstRunHint.RECORDING));
			}
		}
	}

	public void onBlockBreak(String block, int ticks, boolean clean, List<String> gone) {
		run.onBlockBreak(block, ticks, clean, gone, System.currentTimeMillis());
	}

	public void onStillMining() {
		run.onStillMining(System.currentTimeMillis());
	}

	public void onWorldChange() {
		run.onWorldChange(System.currentTimeMillis());
	}

	private void logTimerStart(boolean wasRunning) {
		if (!wasRunning && run.searchRunning()) LOGGER.info("Spawn timer started");
	}

	// for bug reports
	public Map<String, Integer> skippedLines() {
		Map<String, Integer> skipped = new LinkedHashMap<>();
		for (Saved<?> part : List.of(saved, savedMining, savedStash, savedBreaks)) {
			if (part.file != null) skipped.put(part.file.path().getFileName().toString(), part.file.skipped());
		}
		return skipped;
	}

	public void newSession() {
		run.newSession(System.currentTimeMillis());
	}

	public void close() {
		run.close(System.currentTimeMillis());
		io.shutdown();
		try {
			if (!io.awaitTermination(5, TimeUnit.SECONDS)) LOGGER.warn("Journal writes did not finish in time");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private void onEntry(JournalEntry entry) {
		saved.append(entry);
		Guard.each("entry listener", entryListeners, entry);
		SummarySettings.Show show = settings.get().summary().show();
		if (show.chat()) {
			Guard.run("chat summary", () -> {
				var chat = Minecraft.getInstance().gui.hud.getChat();
				for (String line : SummaryText.lines(entry, run.session(), money.valuer().value(entry), money.settings())) {
					chat.addClientSystemMessage(Component.literal(line));
				}
			});
		}
		if (show.toast()) {
			Guard.run("toast", () -> toasts.accept(ToastText.of(entry, run.session(), money.valuer().value(entry), money.settings().isIronman())));
		}
	}
}
