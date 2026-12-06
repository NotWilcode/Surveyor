package dev.skysurveyor.screen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.debug.Checks;
import dev.skysurveyor.report.LiveReport;
import dev.skysurveyor.report.ReportOptions;
import dev.skysurveyor.report.ReportOptions.About;
import dev.skysurveyor.report.ReportText;
import dev.skysurveyor.util.DataFolder;
import dev.skysurveyor.util.Format;
import dev.skysurveyor.util.Guard;

import static dev.skysurveyor.screen.ScreenParts.PANEL;
import static dev.skysurveyor.screen.ScreenParts.label;

// mockups/reports-v1.html. clipboard + file manager only on a click, nothing is sent
public final class ReportScreen extends BaseOwoScreen<FlowLayout> implements ModScreen {
	private static final int PADDING = 8;
	private static final int BUTTON = 16;
	// display choices
	private static final int SESSIONS = 5;
	private static final int NOTE_WAIT = 10;
	private static final int METER = 60;

	private final Screen parent;
	private final String id = LiveReport.newId();
	private ReportOptions options = ReportOptions.DEFAULTS;
	private FlowLayout root;
	private FlowLayout left;
	private FlowLayout preview;
	private FlowLayout jumps;
	private KeptScroll previewScroll;
	private TextBoxComponent noteBox;
	private LabelComponent size;
	private LabelComponent info;
	private ButtonComponent copy;
	private final Map<String, UIComponent> sectionLabels = new LinkedHashMap<>();
	// client thread only
	// read on the io thread too, a stale build is skipped there
	private volatile int version;
	// the fetch this screen asked for, gathered again once it lands
	private boolean waitingPrices = true;
	private int pricesAt;
	private LiveReport.Built built;
	private int builtVersion = -1;
	private Path zip;
	private int zipVersion = -1;
	private boolean copied;
	private String typedNote = "";
	private int noteChangedAt = -1;
	// copy clicked w/ a note still waiting, copies once that build lands
	private boolean copyWhenBuilt;
	private int ticks;
	private double meterShare;

	public ReportScreen(Screen parent) {
		super(Component.literal("Surveyor Report"));
		this.parent = parent;
		pricesAt = Surveyor.MONEY.changes();
		Surveyor.MONEY.refresh();
	}

	@Override
	protected OwoUIAdapter<FlowLayout> createAdapter() {
		return OwoUIAdapter.create(this, UIContainers::verticalFlow);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	protected void build(FlowLayout root) {
		this.root = root;
		root.surface(Surface.VANILLA_TRANSLUCENT);
		root.padding(Insets.of(PADDING));
		root.gap(4);
		fill();
		rebuildReport();
	}

	// owo calls build() once, so a resize fills again
	@Override
	protected void init() {
		super.init();
		if (root != null && left != null) fill();
	}

	@Override
	public void tick() {
		super.tick();
		ticks++;
		// caxton cancels onValueChange, poll
		if (noteBox != null && !noteBox.getValue().equals(typedNote)) {
			typedNote = noteBox.getValue();
			noteChangedAt = ticks;
		}
		if (noteChangedAt >= 0 && ticks - noteChangedAt >= NOTE_WAIT) {
			noteChangedAt = -1;
			change(options.withNote(typedNote));
		}
		// 1st gather ran on the old prices, checks said not fetched
		if (waitingPrices && root != null && !Surveyor.MONEY.refreshing()) {
			waitingPrices = false;
			if (Surveyor.MONEY.changes() != pricesAt) {
				copied = false;
				rebuildReport();
			}
		}
	}

	private boolean narrow() {
		return width < 600;
	}

	private void fill() {
		root.clearChildren();
		sectionLabels.clear();
		root.child(bar());
		FlowLayout body = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.expand());
		body.gap(4);
		left = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		left.gap(2);
		fillLeft();
		KeptScroll leftScroll = new KeptScroll(Sizing.fixed(leftWidth()), Sizing.fill(100), left);
		leftScroll.surface(PANEL);
		leftScroll.paddedWithBar(6);
		body.child(leftScroll);

		FlowLayout right = UIContainers.verticalFlow(Sizing.expand(), Sizing.fill(100));
		right.surface(PANEL);
		jumps = UIContainers.ltrTextFlow(Sizing.fill(100), Sizing.content());
		jumps.padding(Insets.of(5, 4, 7, 7));
		jumps.gap(6);
		right.child(jumps);
		right.child(rule());
		preview = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		preview.gap(1);
		previewScroll = new KeptScroll(Sizing.fill(100), Sizing.expand(), preview);
		previewScroll.paddedWithBar(6);
		right.child(previewScroll);
		body.child(right);
		root.child(body);
		root.child(bottom());
		fillPreview();
	}

	private int leftWidth() {
		return width >= 900 ? 190 : width >= 600 ? 170 : 150;
	}

	private FlowLayout bar() {
		FlowLayout bar = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		bar.surface(PANEL);
		bar.padding(Insets.of(4));
		bar.gap(4);
		bar.verticalAlignment(VerticalAlignment.CENTER);
		if (parent != null) bar.child(button(narrow() ? "◀" : "◀ Bug reports", b -> onClose()));
		FlowLayout title = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		title.gap(3);
		title.verticalAlignment(VerticalAlignment.CENTER);
		title.margins(Insets.left(2));
		title.child(ItemSprite.item("spider_eye").component());
		title.child(label("§fReport" + (narrow() ? "" : " §7" + id)));
		bar.child(title);
		bar.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		bar.child(button("Done", b -> minecraft.gui.setScreen(parent instanceof SettingsScreen ? null : parent)));
		return bar;
	}

	// ---- left: what the player picks ----
	private void fillLeft() {
		left.clearChildren();
		left.child(heading("What's it about?", false));
		FlowLayout chips = UIContainers.ltrTextFlow(Sizing.fill(100), Sizing.content());
		chips.gap(2);
		for (About about : About.values()) {
			chips.child(RangeBar.chip(about.displayName(), about == options.about(), List.of("§f" + about.displayName(), "§7Goes on the report's first lines"),
					() -> Guard.run("report about", () -> change(options.withAbout(about == options.about() ? null : about)))));
		}
		left.child(chips);

		left.child(heading("What happened? §8optional", true));
		String typed = noteBox == null ? typedNote : noteBox.getValue();
		noteBox = UIComponents.textBox(Sizing.fill(100));
		noteBox.verticalSizing(Sizing.fixed(BUTTON));
		noteBox.setMaxLength(ReportOptions.NOTE_MAX);
		noteBox.text(typed);
		noteBox.setHint(Component.literal("One line, in your own words").setStyle(EditBox.SEARCH_HINT_STYLE));
		left.child(noteBox);

		left.child(heading("Which session", true));
		List<LiveReport.SessionPick> sessions = LiveReport.sessions(SESSIONS);
		if (sessions.isEmpty()) left.child(label("§8No shafts yet"));
		Long picked = pickedSession(sessions);
		for (LiveReport.SessionPick session : sessions) left.child(sessionRow(session, session.id() == picked));

		left.child(heading("In the report", true));
		left.child(switchRow("Other mods", "Ids and versions", options.mods(), on -> change(options.withMods(on))));
		left.child(switchRow("PC", "OS, Java, GPU, packs", options.pc(), on -> change(options.withPc(on))));
		left.child(switchRow("Gear", "Tool, armor, pet, stats lines", options.gear(), on -> change(options.withGear(on))));
		left.child(switchRow("Game log", "Zip only, shows your scoreboard", options.recording(), on -> change(options.withRecording(on))));
		LabelComponent note = ScreenParts.wrapped("§8Names are masked. Nothing is sent, you paste it yourself.");
		note.margins(Insets.top(6));
		left.child(note);
	}

	// null option = running, else the newest
	private Long pickedSession(List<LiveReport.SessionPick> sessions) {
		if (options.session() != null) return options.session();
		for (LiveReport.SessionPick session : sessions) {
			if (session.running()) return session.id();
		}
		return sessions.isEmpty() ? null : sessions.getFirst().id();
	}

	private FlowLayout sessionRow(LiveReport.SessionPick session, boolean on) {
		FlowLayout row = new HoverFlow(Sizing.fill(100), Sizing.fixed(13), HoverFlow.ROW);
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.padding(Insets.horizontal(3));
		row.gap(4);
		if (on) row.surface(Surface.flat(0x26FFFFFF));
		row.child(label((on ? "§e● " : "§7○ ") + when(session.start())));
		row.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		row.child(label("§7" + session.shafts() + (session.shafts() == 1 ? " shaft" : " shafts") + (session.running() && !narrow() ? ", now" : "")));
		ScreenParts.clickable(row, "report session", () -> change(options.withSession(session.id())));
		return row;
	}

	private static String when(long start) {
		return JournalScreen.day(start) + " " + JournalScreen.clock(start);
	}

	private FlowLayout switchRow(String name, String what, boolean on, Consumer<Boolean> changed) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.padding(Insets.of(1, 1, 2, 2));
		row.gap(4);
		Switch toggle = new Switch(on, false, changed);
		FlowLayout text = UIContainers.verticalFlow(Sizing.expand(), Sizing.content());
		text.child(label("§f" + name));
		if (!narrow()) text.child(label("§7" + what));
		ScreenParts.clickable(text, "report switch", toggle::toggle);
		row.child(text);
		row.child(toggle);
		return row;
	}

	private static LabelComponent heading(String text, boolean gap) {
		LabelComponent label = label("§f" + text);
		label.margins(Insets.of(gap ? 8 : 0, 2, 0, 0));
		return label;
	}

	// ---- right: the text as it'll be copied ----
	private void fillPreview() {
		preview.clearChildren();
		jumps.clearChildren();
		sectionLabels.clear();
		jumps.child(label("§fWhat will be copied"));
		if (built == null) {
			preview.child(label("§7Working it out..."));
			updateBottom();
			return;
		}
		ReportText.Report report = built.report();
		preview.child(line("§f" + "Surveyor report " + report.id() + ", schema " + ReportText.SCHEMA));
		for (String line : report.head()) preview.child(line("§f" + line));
		for (ReportText.Section section : report.sections()) {
			LabelComponent title = label("§e" + section.title());
			title.margins(Insets.top(6));
			preview.child(title);
			sectionLabels.put(section.title(), title);
			for (String line : section.lines()) {
				preview.child(line((line.equals(ReportOptions.LEFT_OUT) ? "§8" : lineColour(line)) + line));
			}
			if (!narrow()) jumps.child(jump(section.title(), title));
		}
		LabelComponent data = label("§eData §8for our tools: your settings, the shafts, the HUD layout");
		data.margins(Insets.top(6));
		preview.child(data);
		for (ReportText.Part part : report.parts()) {
			preview.child(line("§8data " + part.name() + "  " + kb(part.encoded().length()) + " packed"));
		}
		if (!report.dropped().isEmpty()) preview.child(line("§8left out, too big: " + String.join(", ", report.dropped())));
		updateBottom();
	}

	// check lines start w/ their mark
	private static String lineColour(String line) {
		for (Checks.Status status : Checks.Status.values()) {
			if (line.startsWith(status.mark() + " ")) return status.text();
		}
		return "§7";
	}

	private static LabelComponent line(String text) {
		return ScreenParts.wrapped(text);
	}

	private UIComponent jump(String title, UIComponent target) {
		String shortTitle = title.replace(", as shown", "").replaceAll(" \\(\\d+\\)$", "");
		LabelComponent label = label("§7" + shortTitle);
		ScreenParts.clickable(label, "report jump", () -> previewScroll.scrollToChild(target.y() - preview.y()));
		return label;
	}

	// ---- bottom: size, copy, folder ----
	private FlowLayout bottom() {
		FlowLayout bar = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		bar.surface(PANEL);
		bar.padding(Insets.of(4, 4, 6, 4));
		bar.gap(6);
		bar.verticalAlignment(VerticalAlignment.CENTER);
		FlowLayout meter = UIContainers.horizontalFlow(Sizing.fixed(METER), Sizing.fixed(4));
		meter.surface((graphics, c) -> {
			graphics.fill(c.x(), c.y(), c.x() + c.width(), c.y() + c.height(), 0xFF000000);
			int fill = (int) Math.round(c.width() * Math.min(1, meterShare));
			graphics.fill(c.x(), c.y(), c.x() + fill, c.y() + c.height(), 0xFF55FF55);
		});
		size = label("");
		info = label("");
		FlowLayout infoBox = UIContainers.horizontalFlow(Sizing.expand(), Sizing.content());
		infoBox.child(info);
		ButtonComponent open = button("Open folder", b -> Guard.run("report folder", this::openFolder));
		ScreenParts.tip(open, List.of("§fOpen folder", "§7The report as a zip with your journal, HUD and settings files whole,",
				"§7for when we ask for the file. Saved in skysurveyor/reports, the newest 20 stay"));
		copy = button("Copy report", b -> Guard.run("report copy", this::copyReport));
		if (!copiedNarrow()) {
			bar.child(meter);
			bar.child(size);
		}
		bar.child(infoBox);
		bar.child(open);
		bar.child(copy);
		updateBottom();
		return bar;
	}

	// the copied line needs the meters room at scale 4
	private boolean copiedNarrow() {
		return copied && narrow();
	}

	private void updateBottom() {
		if (size == null) return;
		boolean ready = ready();
		int bytes = built == null ? 0 : built.bytes();
		meterShare = (double) bytes / ReportText.MAX_BYTES;
		size.text(Component.literal("§7" + (built == null ? "-" : Format.decimal(bytes / 1024.0)) + " of " + ReportText.MAX_BYTES / 1024 + " KB"));
		String text;
		// short one at scale 4
		if (copied) text = "§a" + (narrow() ? "Copied. DM @forenick or a GitHub issue" : LiveReport.COPIED);
		else if (!ready) text = "§7Working it out...";
		else if (zip != null && zipVersion == version) text = "§7Saved as " + zip.getFileName();
		else text = narrow() ? "" : "§7Copy it, then paste it in a Discord DM to @forenick or a GitHub issue";
		int room = width - 2 * PADDING - 12 - (copiedNarrow() ? 0 : METER + 6 + font.width("00.0 of 48 KB") + 6) - font.width("Open folder") - 20
				- font.width("Copy report") - 20 - 18;
		info.text(Component.literal(ScreenParts.clip(font, text, Math.max(20, room))));
		copy.active(ready);
		copy.setMessage(Component.literal(copied ? "Copy again" : "Copy report"));
	}

	private boolean ready() {
		return built != null && builtVersion == version;
	}

	// ---- building ----
	private void change(ReportOptions next) {
		if (next.equals(options)) return;
		boolean leftChanged = !next.withNote(options.note()).equals(options);
		options = next;
		boolean meterBack = copiedNarrow();
		copied = false;
		if (meterBack) fill();
		else if (leftChanged) fillLeft();
		rebuildReport();
	}

	private void rebuildReport() {
		int asked = ++version;
		updateBottom();
		LiveReport.Gathered gathered = Guard.get("report gather", () -> LiveReport.gather(minecraft, id, options), () -> null);
		if (gathered == null) {
			info.text(Component.literal("§cCould not make the report, the log says why."));
			return;
		}
		Path folder = DataFolder.in(minecraft.gameDirectory.toPath());
		Surveyor.MONEY.run(() -> {
			// a newer one is queued, dont hold up config saves w/ this one
			if (asked != version) return;
			LiveReport.Built made = Guard.get("report build", () -> LiveReport.build(gathered, folder), () -> null);
			minecraft.execute(() -> Guard.run("report shown", () -> {
				if (asked != version || made == null) return;
				built = made;
				builtVersion = asked;
				if (preview != null) {
					Double offset = previewScroll == null ? null : previewScroll.offset();
					fillPreview();
					if (offset != null) previewScroll.offset(offset);
				}
				if (copyWhenBuilt) copyReport();
			}));
		});
	}

	private void copyReport() {
		// typed just now, the debounce hasnt sent it yet
		if (noteBox != null && !noteBox.getValue().equals(options.note())) {
			typedNote = noteBox.getValue();
			noteChangedAt = -1;
			change(options.withNote(typedNote));
		}
		copyWhenBuilt = !ready();
		if (copyWhenBuilt) return;
		minecraft.keyboardHandler.setClipboard(built.text());
		copied = true;
		fill();
		saveZip(null);
	}

	private void openFolder() {
		Path folder = LiveReport.folder(minecraft.gameDirectory.toPath());
		if (ready()) {
			saveZip(() -> Util.getPlatform().openPath(folder));
			return;
		}
		// still working it out, the zip comes w/ the next copy
		try {
			Files.createDirectories(folder);
		} catch (java.io.IOException e) {
			// file manager says so
		}
		Util.getPlatform().openPath(folder);
	}

	// zip once per version, then: client thread
	private void saveZip(Runnable then) {
		if (!ready()) return;
		if (zip != null && zipVersion == version) {
			if (then != null) then.run();
			return;
		}
		LiveReport.Built made = built;
		int asked = version;
		Path gameDir = minecraft.gameDirectory.toPath();
		Surveyor.MONEY.run(() -> {
			Path written = Guard.get("report zip", () -> {
				try {
					return LiveReport.zip(made, gameDir);
				} catch (java.io.IOException e) {
					throw new java.io.UncheckedIOException(e);
				}
			}, () -> null);
			minecraft.execute(() -> Guard.run("report zip shown", () -> {
				if (written != null && asked == version) {
					zip = written;
					zipVersion = asked;
				}
				if (then != null) {
					// folder exists even if the zip failed
					try {
						Files.createDirectories(LiveReport.folder(gameDir));
					} catch (java.io.IOException e) {
						// file manager says so
					}
					then.run();
				}
				updateBottom();
			}));
		});
	}

	private static ButtonComponent button(String text, Consumer<ButtonComponent> onPress) {
		return PackButton.sized(text, 20, onPress);
	}

	private static UIComponent rule() {
		FlowLayout rule = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(1));
		rule.surface(Surface.flat(0x1CFFFFFF));
		return rule;
	}

	private static String kb(int bytes) {
		return Format.decimal(bytes / 1024.0) + " KB";
	}
}
