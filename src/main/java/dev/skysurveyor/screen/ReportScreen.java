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
import dev.skysurveyor.progression.ProgressionRows;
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
	private static final boolean GAMETEST = Boolean.getBoolean("skysurveyor.gametest");

	private final Screen parent;
	private final String id = LiveReport.newId();
	private ReportOptions options = ReportOptions.DEFAULTS;
	private FlowLayout root;
	private FlowLayout left;
	private FlowLayout preview;
	private FlowLayout jumps;
	private FlowLayout send;
	private FlowLayout jumpsRule;
	private KeptScroll previewScroll;
	private TextBoxComponent noteBox;
	private LabelComponent size;
	private LabelComponent info;
	private ButtonComponent copy;
	private ButtonComponent save;
	private final Map<String, UIComponent> sectionLabels = new LinkedHashMap<>();
	// client thread only
	// read on the io thread too, a stale build is skipped there
	private volatile int version;
	// the fetch this screen asked for, gathered again once it lands
	private boolean waitingPrices = true;
	private int pricesAt;
	// the tab may not have been open yet, its rows land later
	private boolean waitingRows = !rowsReady();
	private LiveReport.Built built;
	private int builtVersion = -1;
	private Path zip;
	private int zipVersion = -1;
	private long zipBytes;
	private boolean copied;
	private boolean saved;
	// close asks twice while nothing's saved or copied, like the resets
	private boolean closeArmed;
	private String typedNote = "";
	private int noteChangedAt = -1;
	// owo leaves the cursor at the start, typing goes after the row. needs the boxs width first
	private boolean noteToEnd;
	// copy clicked w/ a note still waiting, copies once that build lands
	private boolean copyWhenBuilt;
	private boolean saveWhenBuilt;
	private int ticks;
	private double meterShare;

	public ReportScreen(Screen parent) {
		this(parent, null);
	}

	// about = the progression row its on, null = the whole thing
	public ReportScreen(Screen parent, String about) {
		super(Component.literal("Surveyor Report"));
		this.parent = parent;
		if (about != null) {
			typedNote = about;
			noteToEnd = true;
			options = options.withAbout(About.PROGRESSION).withNote(about);
		}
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
		leave(parent);
	}

	private void leave(Screen to) {
		if (sent() || closeArmed || built == null) {
			minecraft.gui.setScreen(to);
			return;
		}
		closeArmed = true;
		fill();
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
		if (noteToEnd && noteBox != null && noteBox.width() > 0) {
			noteToEnd = false;
			noteBox.moveCursorToEnd(false);
		}
		// caxton cancels onValueChange, poll
		if (noteBox != null && !noteBox.getValue().equals(typedNote)) {
			typedNote = noteBox.getValue();
			noteChangedAt = ticks;
		}
		if (noteChangedAt >= 0 && ticks - noteChangedAt >= NOTE_WAIT) {
			noteChangedAt = -1;
			change(options.withNote(typedNote));
		}
		if (waitingRows && root != null) {
			Surveyor.PROGRESSION_ROWS.refresh();
			if (rowsReady()) {
				waitingRows = false;
				copied = false;
				saved = false;
				rebuildReport();
			}
		}
		// 1st gather ran on the old prices, checks said not fetched
		if (waitingPrices && root != null && !Surveyor.MONEY.refreshing()) {
			waitingPrices = false;
			if (Surveyor.MONEY.changes() != pricesAt) {
				copied = false;
				saved = false;
				rebuildReport();
			}
		}
	}

	private static boolean rowsReady() {
		return Surveyor.PROGRESSION_ROWS.state() == ProgressionRows.State.READY;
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
		jumpsRule = rule();
		right.child(jumpsRule);
		send = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		right.child(send);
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
		if (parent != null) bar.child(button(narrow() ? "◀" : parent instanceof SettingsScreen ? "◀ Bug reports" : "◀ Progression", b -> onClose()));
		FlowLayout title = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		title.gap(3);
		title.verticalAlignment(VerticalAlignment.CENTER);
		title.margins(Insets.left(2));
		title.child(ItemSprite.item("spider_eye").component());
		title.child(label("§fReport" + (narrow() ? "" : " §7" + id)));
		bar.child(title);
		bar.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		ButtonComponent close = button(closeArmed ? "§cNot sent, close?" : "Close", b -> leave(parent instanceof SettingsScreen ? null : parent));
		if (closeArmed) ScreenParts.tip(close, List.of("§fNot sent yet", "§7Save it and send the file to @forenick first.", "§7Click again to close anyway"));
		bar.child(close);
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
		Long picked = pickedSession(sessions);
		left.child(pickRow("None", "", picked == null, () -> change(options.withSession(ReportOptions.NONE))));
		for (LiveReport.SessionPick session : sessions) {
			String shafts = session.shafts() + (session.shafts() == 1 ? " shaft" : " shafts") + (session.running() && !narrow() ? ", now" : "");
			left.child(pickRow(when(session.start()), shafts, picked != null && session.id() == picked, () -> change(options.withSession(session.id()))));
		}

		left.child(heading("In the report", true));
		left.child(switchRow("Other mods", "Ids and versions", options.mods(), on -> change(options.withMods(on))));
		left.child(switchRow("PC", "OS, Java, GPU, packs", options.pc(), on -> change(options.withPc(on))));
		left.child(switchRow("Gear", "Tool, armor, pet, stats lines", options.gear(), on -> change(options.withGear(on))));
		left.child(switchRow("Game log", "Zip only, with scoreboard", options.recording(), on -> change(options.withRecording(on))));
		LabelComponent note = ScreenParts.wrapped("§8Names are masked, nothing is sent.");
		note.margins(Insets.top(6));
		left.child(note);
	}

	// null = none. not picked = running, else the newest
	private Long pickedSession(List<LiveReport.SessionPick> sessions) {
		if (!options.wantsSession()) return null;
		if (options.session() != null) return options.session();
		for (LiveReport.SessionPick session : sessions) {
			if (session.running()) return session.id();
		}
		return sessions.isEmpty() ? null : sessions.getFirst().id();
	}

	private FlowLayout pickRow(String name, String right, boolean on, Runnable picked) {
		FlowLayout row = new HoverFlow(Sizing.fill(100), Sizing.fixed(13), HoverFlow.ROW);
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.padding(Insets.horizontal(3));
		row.gap(4);
		if (on) row.surface(Surface.flat(0x26FFFFFF));
		row.child(label((on ? "§e● " : "§7○ ") + name));
		row.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		if (!right.isEmpty()) row.child(label("§7" + right));
		ScreenParts.clickable(row, "report session", picked);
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
		send.clearChildren();
		if (sent()) fillSend();
		// sent: send box goes on top, the heading moves down to the text
		jumps.padding(sent() ? Insets.none() : Insets.of(5, 4, 7, 7));
		jumpsRule.verticalSizing(Sizing.fixed(sent() ? 0 : 1));
		if (sent()) preview.child(line("§7What's in it"));
		else jumps.child(label("§fWhat goes in the report"));
		if (built == null) {
			preview.child(label("§7Working it out..."));
			updateBottom();
			return;
		}
		ReportText.Report report = built.report();
		preview.child(line(dim("§f" + "Surveyor report " + report.id() + ", schema " + ReportText.SCHEMA)));
		for (String line : report.head()) preview.child(line(dim("§f" + line)));
		for (ReportText.Section section : report.sections()) {
			LabelComponent title = label(dim("§e" + section.title()));
			title.margins(Insets.top(6));
			preview.child(title);
			sectionLabels.put(section.title(), title);
			for (String line : section.lines()) {
				preview.child(line(dim((line.equals(ReportOptions.LEFT_OUT) ? "§8" : lineColour(line)) + line)));
			}
			if (!narrow() && !sent()) jumps.child(jump(section.title(), title));
		}
		LabelComponent data = label(dim("§eData §8for our tools: your settings, the shafts, the HUD layout"));
		data.margins(Insets.top(6));
		preview.child(data);
		for (ReportText.Part part : report.parts()) {
			preview.child(line("§8data " + part.name() + "  " + kb(part.encoded().length()) + " packed"));
		}
		if (!report.dropped().isEmpty()) preview.child(line("§8left out, too big: " + String.join(", ", report.dropped())));
		updateBottom();
	}

	// nothing leaves the pc by itself, so say how. on top of the text
	private void fillSend() {
		FlowLayout steps = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		steps.padding(Insets.of(9, 9, 8, 8));
		steps.gap(5);
		steps.child(line("§eSurveyor sends nothing. Send this file to @forenick in a Discord DM or a GitHub issue."));
		// scale 4: button under the text, beside it squeezes the name
		FlowLayout zipRow = narrow() ? UIContainers.verticalFlow(Sizing.fill(100), Sizing.content())
				: UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		zipRow.gap(narrow() ? 3 : 6);
		zipRow.verticalAlignment(VerticalAlignment.CENTER);
		FlowLayout zipText = UIContainers.verticalFlow(narrow() ? Sizing.fill(100) : Sizing.expand(), Sizing.content());
		boolean written = zip != null && zipVersion == version;
		zipText.child(line(written ? "§f" + zip.getFileName() : "§7Saving the file..."));
		if (written) zipText.child(line("§7" + size(zipBytes) + ", in skysurveyor/reports"));
		zipRow.child(zipText);
		zipRow.child(button("Open folder", b -> Guard.run("report folder", this::openFolder)));
		steps.child(zipRow);
		send.child(steps);
		send.child(rule());
	}

	private static String size(long bytes) {
		return bytes >= 1024 * 1024 ? Format.decimal(bytes / (1024.0 * 1024)) + " MB" : kb((int) bytes);
	}

	// once sent the file matters, the text steps back
	private String dim(String text) {
		return sent() ? "§8" + ScreenParts.strip(text) : text;
	}

	private boolean sent() {
		return copied || saved;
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

	// ---- bottom: size, copy, save ----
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
		copy = button("Copy text", b -> Guard.run("report copy", this::copyReport));
		save = button("Save report", b -> Guard.run("report save", this::saveReport));
		// scale 4: two buttons need the meters room
		if (!narrow()) {
			bar.child(meter);
			bar.child(size);
		}
		bar.child(infoBox);
		bar.child(copy);
		bar.child(save);
		updateBottom();
		return bar;
	}

	private void updateBottom() {
		if (size == null) return;
		boolean ready = ready();
		int bytes = built == null ? 0 : built.bytes();
		meterShare = (double) bytes / ReportText.MAX_BYTES;
		size.text(Component.literal("§7" + (built == null ? "-" : Format.decimal(bytes / 1024.0)) + " of " + ReportText.MAX_BYTES / 1024 + " KB"));
		String text;
		// short ones at scale 4
		if (saved) text = "§aSaved";
		else if (copied) text = "§aText copied";
		else if (!ready) text = "§7Working it out...";
		else text = narrow() ? "§eSave it, send the file" : "§eSave it and send the file to @forenick";
		int room = width - 2 * PADDING - 18 - (narrow() ? 0 : METER + 6 + font.width("00.0 of 48 KB") + 6) - font.width("Copy text") - font.width("Save report")
				- 40 - 12;
		info.text(Component.literal(ScreenParts.clip(font, text, Math.max(20, room))));
		copy.active(ready);
		save.active(ready);
	}

	private boolean ready() {
		return built != null && builtVersion == version;
	}

	// ---- building ----
	private void change(ReportOptions next) {
		if (next.equals(options)) return;
		boolean leftChanged = !next.withNote(options.note()).equals(options);
		options = next;
		boolean wasSent = sent();
		copied = false;
		saved = false;
		// send box goes, the section links come back
		if (wasSent) fill();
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
				if (saveWhenBuilt) saveReport();
			}));
		});
	}

	// typed just now, the debounce hasnt sent it yet
	private void flushNote() {
		if (noteBox != null && !noteBox.getValue().equals(options.note())) {
			typedNote = noteBox.getValue();
			noteChangedAt = -1;
			change(options.withNote(typedNote));
		}
	}

	private void copyReport() {
		flushNote();
		copyWhenBuilt = !ready();
		if (copyWhenBuilt) return;
		minecraft.keyboardHandler.setClipboard(built.text());
		copied = true;
		// the last one pressed shows
		saved = false;
		closeArmed = false;
		fill();
		saveZip(null);
	}

	// the file is the report, so the folder opens w/ it
	private void saveReport() {
		flushNote();
		saveWhenBuilt = !ready();
		if (saveWhenBuilt) return;
		saved = true;
		closeArmed = false;
		fill();
		saveZip(() -> {
			// game test: no file manager on the hidden display
			if (!GAMETEST) Util.getPlatform().openPath(LiveReport.folder(minecraft.gameDirectory.toPath()));
		});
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
			long bytes = written == null ? 0 : Guard.get("report zip size", () -> {
				try {
					return Files.size(written);
				} catch (java.io.IOException e) {
					return 0L;
				}
			}, () -> 0L);
			minecraft.execute(() -> Guard.run("report zip shown", () -> {
				if (written != null && asked == version) {
					zip = written;
					zipVersion = asked;
					zipBytes = bytes;
					if (sent() && preview != null) fillPreview();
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

	private static FlowLayout rule() {
		FlowLayout rule = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(1));
		rule.surface(Surface.flat(0x1CFFFFFF));
		return rule;
	}

	private static String kb(int bytes) {
		return Format.decimal(bytes / 1024.0) + " KB";
	}
}
