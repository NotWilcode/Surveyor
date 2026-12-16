package dev.skysurveyor.detection;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.detection.ShaftEvent.ShaftEntered;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;
import dev.skysurveyor.util.GameText;
import dev.skysurveyor.util.Guard;
import dev.skysurveyor.util.TextUtil;

// same data + rate as the recorder, so replays act like live
public final class LiveTracker {
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor Detection");

	private final ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), this::onEvent);
	private final List<Consumer<ShaftEvent>> listeners = new ArrayList<>();
	private final List<Runnable> worldChanges = new ArrayList<>();
	private final List<Consumer<String>> chatListeners = new ArrayList<>();
	private final List<Consumer<String>> actionBarListeners = new ArrayList<>();
	private final List<Consumer<Poll>> pollListeners = new ArrayList<>();
	private ClientLevel lastLevel;
	private int tick;

	public void addListener(Consumer<ShaftEvent> listener) {
		listeners.add(listener);
	}

	// raw legacy chat, after the tracker
	public void addChatListener(Consumer<String> listener) {
		chatListeners.add(listener);
	}

	// raw legacy action bar, after the tracker
	public void addActionBarListener(Consumer<String> listener) {
		actionBarListeners.add(listener);
	}

	// one look every 10 ticks, same lines the tracker got. scoreboard empty = couldnt read it
	public record Poll(long at, List<String> scoreboard, List<String> tab) {
	}

	// after the tracker, client thread
	public void addPollListener(Consumer<Poll> listener) {
		pollListeners.add(listener);
	}

	// after the tracker, so shaft left comes first
	public void onWorldChange(Runnable listener) {
		worldChanges.add(listener);
	}

	public boolean inMiningArea() {
		return tracker.inMiningArea();
	}

	// null = unknown, client thread
	public Pet pet() {
		return tracker.pet();
	}

	public String petLine() {
		return tracker.petLine();
	}

	// client thread only
	public Shaft currentShaft() {
		return tracker.current();
	}

	// each step + listener guarded alone, a throw here hits vanilla
	public void onGameMessage(Component message, boolean overlay) {
		String legacy = Guard.get("chat", () -> TextUtil.toLegacy(message), () -> null);
		if (legacy == null) return;
		if (overlay) {
			Guard.run("action bar", () -> tracker.onActionBar(System.currentTimeMillis(), legacy));
			Guard.each("action bar listener", actionBarListeners, legacy);
			return;
		}
		Guard.run("chat", () -> tracker.onChat(System.currentTimeMillis(), legacy, TextUtil.hoverTexts(message)));
		Guard.each("chat listener", chatListeners, legacy);
	}

	// client thread
	public void onBlockHit() {
		tracker.onBlockHit(System.currentTimeMillis());
	}

	// BlockWatch, client thread
	public void onBlockBreak(String block, List<String> gone) {
		tracker.onBlockBreak(block, gone);
	}

	// game closed in a shaft, no world change comes
	public void onQuit() {
		worldChange(System.currentTimeMillis());
	}

	public void onTick(Minecraft client) {
		tick++;
		long now = System.currentTimeMillis();
		if (client.level != lastLevel) {
			lastLevel = client.level;
			worldChange(now);
		}
		if (client.level == null || tick % 10 != 0) return;
		ClientLevel level = client.level;
		List<String> board = Guard.get("scoreboard", () -> GameText.scoreboardLines(level.getScoreboard()), () -> null);
		if (board != null) Guard.run("scoreboard", () -> tracker.onScoreboard(now, board));
		List<String> tab = Guard.get("tab list", () -> GameText.tabListLines(client), () -> null);
		if (tab == null) return;
		Guard.run("tab list", () -> tracker.onTabList(now, tab));
		Guard.each("poll listener", pollListeners, new Poll(now, board == null ? List.of() : board, tab));
	}

	private void worldChange(long now) {
		Guard.run("world change", () -> tracker.onWorldChange(now));
		Guard.each("world change listener", worldChanges);
	}

	private void onEvent(ShaftEvent event) {
		Guard.run("event log", () -> {
			switch (event) {
				case ShaftEntered entered -> LOGGER.info("Entered shaft {}", entered.shaft().id().id());
				case ShaftLeft left -> LOGGER.info("Left shaft {} after {}s", EventText.summary(left.shaft()), left.shaft().durationMillis() / 1000);
				default -> LOGGER.debug("{}", event);
			}
		});
		Guard.each("event listener", listeners, event);
	}

}
