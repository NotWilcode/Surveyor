package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.calc.Fiesta;
import dev.skysurveyor.calc.Verdict;
import dev.skysurveyor.data.FossilSpots;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftId;
import dev.skysurveyor.hud.EntryShaft;
import dev.skysurveyor.hud.EntryTemplate;
import dev.skysurveyor.hud.EntryTitle;
import dev.skysurveyor.hud.EntryTitleOverlay;
import dev.skysurveyor.hud.FreeTextArea;
import dev.skysurveyor.hud.HudData;
import dev.skysurveyor.hud.HudTyping;
import dev.skysurveyor.hud.HudValue;
import dev.skysurveyor.hud.QuickValues;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.settings.EntryTitleSettings;
import dev.skysurveyor.settings.EntryTitleSettings.ShowIn;

import static dev.skysurveyor.screen.ScreenParts.label;

// title preview on top over the world, lines + values below. saves as u go
public final class EntryTitleScreen extends BaseOwoScreen<FlowLayout> implements ModScreen {
	// fits 480x270, grows at scale 2. display choices
	private static final int PAD = 4;
	private static final int INNER_PAD = 5;
	private static final int CHIP = 14;
	private static final int CHIP_PAD = 8;
	private static final int FIELD = 16;
	private static final int GRIP = 7;
	private static final int EDITOR_MAX = 460;
	private static final int LIST_MIN = 112;
	private static final int LIST_MAX = 190;
	private static final int TIP_WIDTH = 220;
	// newest saved shafts in the picker
	private static final int SAVED_EXAMPLES = 20;
	// ticks w/o a change before typing saves
	private static final int SAVE_DELAY = 10;
	private static final String HIDDEN = "§8hidden here";
	// shaft values first, then the huds
	private static final List<String> SHAFT_TAGS = List.of("shaft_name", "corpses:lapis", "corpses:umber", "corpses:tungsten",
			"corpses:vanguard", "corpse_count", "corpse_list", "fossil", "mayhem", "event", "fiesta", "verdict");

	private record Example(String name, String tip, EntryShaft shaft) {
	}

	private final Screen parent;
	private EntryTemplate current = Surveyor.SETTINGS.get().entryTitle().template();
	private final List<Example> examples = new ArrayList<>();
	private int example;
	private final Map<UIComponent, List<FormattedCharSequence>> tips = new IdentityHashMap<>();
	private FlowLayout content;
	private KeptScroll scroll;
	private FlowLayout presetRow;
	private FlowLayout preview;
	private LabelComponent exampleLabel;
	private FlowLayout hintBox;
	private List<String> shownHints = List.of();
	private FlowLayout listContent;
	private TextBoxComponent search;
	private String shownSearch;
	private TextBoxComponent titleField;
	private final List<TextBoxComponent> lineFields = new ArrayList<>();
	private final List<FlowLayout> lineRows = new ArrayList<>();
	private final List<LabelComponent> hiddenLabels = new ArrayList<>();
	private FreeTextArea rulesArea;
	private boolean rulesOpen = !current.rules().isEmpty();
	// last field typed in, values go there
	private UIComponent typingIn;
	private UIComponent focusNext;
	private EntryTitle.Text previewText;
	private EntryTemplate.Rendered rendered;
	private FlowLayout root;
	// grip drag, -1 = none
	private int dragFrom = -1;
	private int dropAt = -1;
	private boolean unsaved;
	private int changedAt;
	private int ticks;

	public EntryTitleScreen(Screen parent) {
		super(Component.literal("Entry title"));
		this.parent = parent;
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
	protected void build(FlowLayout root) {
		this.root = root;
		examples();
		if (minecraft.level == null) root.surface(Surface.VANILLA_TRANSLUCENT);
		root.padding(Insets.of(PAD));
		root.gap(PAD);
		root.horizontalAlignment(HorizontalAlignment.CENTER);

		preview = UIContainers.verticalFlow(Sizing.fill(100), Sizing.expand());
		preview.horizontalAlignment(HorizontalAlignment.CENTER);
		preview.verticalAlignment(VerticalAlignment.BOTTOM);
		FlowLayout picker = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		picker.gap(4);
		picker.verticalAlignment(VerticalAlignment.CENTER);
		picker.child(chip("<", false, () -> step(-1)));
		exampleLabel = label("");
		picker.child(exampleLabel);
		picker.child(chip(">", false, () -> step(1)));
		preview.child(picker);
		root.child(preview);

		int listWidth = Math.clamp(width * 22 / 100, LIST_MIN, LIST_MAX);
		int editorWidth = Math.min(EDITOR_MAX, width - 2 * PAD - PAD - listWidth);
		int panelHeight = Math.min(height - 2 * PAD - 40, Math.max(height * 55 / 100, 150));
		FlowLayout bottom = UIContainers.horizontalFlow(Sizing.content(), Sizing.fixed(panelHeight));
		bottom.gap(PAD);

		FlowLayout editor = UIContainers.verticalFlow(Sizing.fixed(editorWidth), Sizing.fill(100));
		editor.surface(ScreenParts.PANEL);
		editor.padding(Insets.of(INNER_PAD));
		editor.gap(3);
		FlowLayout head = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		head.verticalAlignment(VerticalAlignment.CENTER);
		head.child(label("§fEntry title"));
		head.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		head.child(ScreenParts.closeX("§7x", Insets.horizontal(3), "close entry title editor", this::onClose));
		editor.child(head);
		presetRow = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		presetRow.gap(2);
		presetRow.verticalAlignment(VerticalAlignment.CENTER);
		editor.child(presetRow);
		content = UIContainers.verticalFlow(Sizing.fixed(editorWidth - 2 * INNER_PAD - KeptScroll.GUTTER), Sizing.content());
		content.gap(2);
		scroll = new KeptScroll(Sizing.fill(100), Sizing.expand(), content);
		editor.child(scroll);
		FlowLayout buttons = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		buttons.gap(3);
		buttons.child(button("+ Line", () -> addLine()));
		buttons.child(button(rulesOpen ? "§eRules" : "Rules", () -> {
			rulesOpen = !rulesOpen;
			rebuild();
		}));
		buttons.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		buttons.child(button("Reset", () -> pick(EntryTemplate.DEFAULT)));
		buttons.child(button("Done", this::onClose));
		editor.child(buttons);
		bottom.child(editor);
		bottom.child(buildList(listWidth));
		root.child(bottom);
		fillPresets();
		fillContent();
		fillList("");
		refreshPreview();
	}

	private void examples() {
		examples.clear();
		EntryTitleSettings settings = Surveyor.SETTINGS.get().entryTitle();
		Shaft live = Surveyor.TRACKER.currentShaft();
		if (live != null && live.id() != null) {
			String verdict = live.corpses().isEmpty() ? null : EntryTitleOverlay.verdict(live, settings);
			examples.add(new Example("This shaft", "The shaft you're in",
					EntryShaft.atEntry(live, FossilSpots.defaults()::has, Surveyor.SHAFT_EVENTS.current(), EntryTitleOverlay.fiesta(), verdict)));
		}
		List<JournalEntry> saved = Surveyor.JOURNAL.entries();
		for (int i = saved.size() - 1; i >= 0 && examples.size() < SAVED_EXAMPLES; i--) {
			JournalEntry entry = saved.get(i);
			if (entry.shaftId() == null) continue;
			Fiesta.State state = Fiesta.of(entry.fiesta(), entry.flaskMillis(), entry.durationMillis());
			String fiesta = state == null || state == Fiesta.State.NONE ? null : state.displayName();
			EntryShaft shaft = EntryShaft.of(entry, FossilSpots.defaults()::has, fiesta).fresh();
			shaft = shaft.withVerdict(savedVerdict(shaft, settings));
			examples.add(new Example(shaft.name(ShaftNames.defaults()), "A shaft from your journal", shaft));
		}
		if (examples.isEmpty()) {
			for (EntryShaft shaft : EntryShaft.examples()) {
				examples.add(new Example(shaft.name(ShaftNames.defaults()), "A made-up shaft", settings.isVerdict() ? shaft : shaft.withVerdict(null)));
			}
		}
		example = Math.clamp(example, 0, examples.size() - 1);
	}

	// as at its entry, w/ todays numbers
	private static String savedVerdict(EntryShaft shaft, EntryTitleSettings settings) {
		if (!settings.isVerdict() || shaft.type() == null || shaft.corpses().isEmpty()) return null;
		ShaftId id = new ShaftId(shaft.type() + "_" + shaft.variant(), shaft.type(), shaft.variant());
		Verdict verdict = Verdict.of(Surveyor.GUIDE.cachedGuide(), Surveyor.GUIDE.cachedNumbers(), id, shaft.corpses());
		return verdict == null ? null : verdict.text();
	}

	private void step(int by) {
		example = Math.floorMod(example + by, examples.size());
		refreshPreview();
		fillList(search.getValue());
	}

	private FlowLayout buildList(int width) {
		FlowLayout part = UIContainers.verticalFlow(Sizing.fixed(width), Sizing.fill(100));
		part.surface(ScreenParts.PANEL);
		part.padding(Insets.of(INNER_PAD));
		part.gap(3);
		part.child(label("§fValues"));
		search = UIComponents.textBox(Sizing.fill(100));
		search.verticalSizing(Sizing.fixed(14));
		search.setMaxLength(32);
		search.setHint(Component.literal("Search").setStyle(EditBox.SEARCH_HINT_STYLE));
		part.child(search);
		listContent = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		listContent.padding(Insets.right(3));
		ScrollContainer<FlowLayout> list = UIContainers.verticalScroll(Sizing.fill(100), Sizing.expand(), listContent);
		list.scrollbar(ScrollContainer.Scrollbar.flat(Color.ofArgb(0x80FFFFFF)));
		list.scrollbarThiccness(2);
		part.child(list);
		return part;
	}

	private HudData data() {
		return Surveyor.HUD.data().withShaft(examples.get(example).shaft(), ShaftNames.defaults());
	}

	private int listInner() {
		return listContent.width() > 0 ? listContent.width() - 3 : Math.clamp(width * 22 / 100, LIST_MIN, LIST_MAX) - 2 * INNER_PAD - 5;
	}

	private void fillList(String query) {
		shownSearch = query;
		listContent.children().forEach(tips::remove);
		listContent.clearChildren();
		HudData data = data();
		String q = query.strip().toLowerCase(Locale.ROOT);
		List<String> mine = SHAFT_TAGS.stream().filter(tag -> q.isEmpty() || tag.contains(q)).toList();
		if (!mine.isEmpty()) heading("This shaft");
		for (String tag : mine) {
			Tagged parsed = Tagged.of(tag);
			valueRow(tag, parsed.value(), parsed.target(), data);
		}
		for (QuickValues.Group group : QuickValues.list(query)) {
			List<QuickValues.Row> rows = group.rows().stream().filter(r -> !SHAFT_TAGS.contains(r.tag()) && r.value() != HudValue.CORPSES_LEFT).toList();
			if (rows.isEmpty()) continue;
			heading(group.name());
			for (QuickValues.Row r : rows) valueRow(r.tag(), r.value(), null, data);
		}
	}

	// tag w/ its target split off, for the now column
	private record Tagged(HudValue value, String target) {
		static Tagged of(String tag) {
			int colon = tag.indexOf(':');
			if (colon < 0) return new Tagged(HudValue.byTag(tag), null);
			return new Tagged(HudValue.CORPSES_LEFT, tag.substring(colon + 1));
		}
	}

	private void heading(String name) {
		LabelComponent heading = label("§7" + name);
		heading.margins(Insets.top(4));
		listContent.child(heading);
	}

	private void valueRow(String tag, HudValue value, String target, HudData data) {
		FlowLayout row = new HoverFlow(Sizing.fill(100), Sizing.content(), HoverFlow.ROW);
		row.gap(2);
		row.padding(Insets.vertical(1));
		String now = value == null ? "" : QuickValues.now(value, value.defaultRange(), target, data, false);
		QuickValues.row(row, font, "§f{" + tag + "}", "§8" + now, listInner());
		if (value != null) tip(row, "§f" + value.displayName() + "\n§7" + value.description() + "\n§eClick to type {" + tag + "}");
		row.mouseDown().subscribe((click, doubled) -> {
			typeValue(tag);
			return true;
		});
		listContent.child(row);
	}

	private void typeValue(String tag) {
		UIComponent field = typingIn != null && typingIn.hasParent() ? typingIn : titleField;
		if (field instanceof TextBoxComponent box) {
			HudTyping.Edit edit = HudTyping.type(box.getValue(), box.getCursorPosition(), tag);
			if (edit.text().length() <= EntryTemplate.TEXT_LIMIT) {
				box.setValue(edit.text());
				box.setCursorPosition(edit.cursor());
			}
		} else if (field instanceof FreeTextArea area) {
			HudTyping.Edit edit = HudTyping.type(area.getValue(), area.cursor(), tag);
			if (edit.text().length() <= area.limit()) area.set(edit.text(), edit.cursor());
		}
		focusNext = field;
	}

	private void fillPresets() {
		EntryTemplate.Preset now = current.preset();
		presetRow.clearChildren();
		for (EntryTemplate.Preset preset : EntryTemplate.Preset.values()) {
			presetRow.child(chip(preset.label, preset == now, () -> pick(preset.template)));
		}
		if (now == null) presetRow.child(chip("Own", true, () -> {
		}));
		presetRow.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		LabelComponent showLabel = label("§7Show in");
		showLabel.margins(Insets.right(1));
		presetRow.child(showLabel);
		ShowIn showIn = Surveyor.SETTINGS.get().entryTitle().showIn();
		for (ShowIn option : ShowIn.values()) {
			ButtonComponent chip = chip(option.label, option == showIn, () -> {
				Surveyor.SETTINGS.change(s -> s.withEntryTitle(s.entryTitle().withShowIn(option)));
				fillPresets();
			});
			tip(chip, "§f" + option.label + "\n§7" + option.tip);
			presetRow.child(chip);
		}
	}

	private void pick(EntryTemplate template) {
		current = template;
		unsaved = true;
		save();
		rebuild();
	}

	private void rebuild() {
		fillPresets();
		fillContent();
		refreshPreview();
	}

	private int keyWidth() {
		return Math.max(font.width("Title"), font.width("Line " + EntryTemplate.MAX_LINES)) + 2;
	}

	private void fillContent() {
		double offset = scroll.offset();
		content.children().forEach(tips::remove);
		content.clearChildren();
		lineFields.clear();
		lineRows.clear();
		hiddenLabels.clear();
		titleField = field(current.title());
		content.child(row(-1, "Title", titleField));
		for (int i = 0; i < current.lines().size(); i++) {
			TextBoxComponent field = field(current.lines().get(i));
			lineFields.add(field);
			FlowLayout row = row(i, "Line " + (i + 1), field);
			lineRows.add(row);
			content.child(row);
		}
		rulesArea = null;
		if (rulesOpen) {
			LabelComponent head = label("§fColour rules");
			head.margins(Insets.top(3));
			tip(head, "§7One rule a line: a {value}, a compare, a number or {value}, a colour. For example {corpses:lapis} >= 3 &a. "
					+ "A rule colours that value in every line, the first match wins.");
			content.child(head);
			rulesArea = new FreeTextArea(Sizing.fill(100), Sizing.fixed(4 * font.lineHeight + 8), true);
			rulesArea.setCharacterLimit(Math.max(EntryTemplate.RULES_LIMIT, current.rules().length()));
			rulesArea.text(current.rules());
			content.child(rulesArea);
		}
		hintBox = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		hintBox.margins(Insets.top(2));
		content.child(hintBox);
		shownHints = List.of();
		scroll.offset(offset);
		if (typingIn != null && !typingIn.hasParent()) typingIn = null;
	}

	private TextBoxComponent field(String text) {
		TextBoxComponent field = UIComponents.textBox(Sizing.expand());
		field.verticalSizing(Sizing.fixed(FIELD));
		field.setMaxLength(Math.max(EntryTemplate.TEXT_LIMIT, text.length()));
		field.text(text);
		ScreenParts.rehome(field);
		return field;
	}

	// index -1 = the title, no grip or x
	private FlowLayout row(int index, String key, TextBoxComponent field) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		row.gap(3);
		row.verticalAlignment(VerticalAlignment.CENTER);
		FlowLayout grip = UIContainers.horizontalFlow(Sizing.fixed(GRIP), Sizing.fixed(FIELD));
		if (index >= 0 && current.lines().size() > 1) {
			grip.surface(ScreenParts.GRIP);
			grip.cursorStyle(CursorStyle.MOVE);
			tip(grip, "§7Drag to move this line");
			grip.mouseDown().subscribe((click, doubled) -> {
				if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
				dragFrom = index;
				dropAt = index;
				return true;
			});
		}
		row.child(grip);
		LabelComponent name = label("§7" + key);
		name.horizontalSizing(Sizing.fixed(keyWidth()));
		row.child(name);
		row.child(field);
		LabelComponent hidden = label("");
		hidden.horizontalSizing(Sizing.fixed(font.width("hidden here") + 2));
		hiddenLabels.add(hidden);
		row.child(hidden);
		if (index >= 0) {
			FlowLayout x = ScreenParts.closeX("§7x", Insets.horizontal(2), "remove entry title line", () -> removeLine(index));
			tip(x, "§7Remove this line");
			row.child(x);
		} else {
			row.child(UIContainers.horizontalFlow(Sizing.fixed(font.width("x") + 4), Sizing.fixed(1)));
		}
		return row;
	}

	private void addLine() {
		if (current.lines().size() >= EntryTemplate.MAX_LINES) return;
		List<String> lines = new ArrayList<>(current.lines());
		lines.add("");
		edited(current.withLines(lines));
		rebuild();
		focusNext = lineFields.getLast();
	}

	private void removeLine(int index) {
		List<String> lines = new ArrayList<>(current.lines());
		if (index >= lines.size()) return;
		lines.remove(index);
		edited(current.withLines(lines));
		rebuild();
	}

	private void move(int from, int to) {
		List<String> lines = new ArrayList<>(current.lines());
		if (from < 0 || from >= lines.size()) return;
		String line = lines.remove(from);
		lines.add(Math.clamp(to > from ? to - 1 : to, 0, lines.size()), line);
		if (lines.equals(current.lines())) return;
		edited(current.withLines(lines));
		rebuild();
	}

	private void edited(EntryTemplate next) {
		if (next.equals(current)) return;
		current = next;
		unsaved = true;
		changedAt = ticks;
	}

	private void save() {
		if (!unsaved) return;
		unsaved = false;
		EntryTemplate shown = current;
		Surveyor.SETTINGS.change(s -> s.withEntryTitle(s.entryTitle().withTemplate(shown)));
	}

	@Override
	public void tick() {
		super.tick();
		ticks++;
		// polled bc caxton cancels onValueChange
		EntryTemplate next = current;
		if (titleField != null && !titleField.getValue().equals(next.title())) next = next.withTitle(titleField.getValue());
		List<String> lines = new ArrayList<>(next.lines());
		boolean linesChanged = false;
		for (int i = 0; i < lineFields.size() && i < lines.size(); i++) {
			String typed = lineFields.get(i).getValue();
			if (!typed.equals(lines.get(i))) {
				lines.set(i, typed);
				linesChanged = true;
			}
		}
		if (linesChanged) next = next.withLines(lines);
		if (rulesArea != null) {
			String rules = rulesArea.getValue().replace("\r", "");
			if (!rules.equals(next.rules())) next = next.withRules(rules);
		}
		if (!next.equals(current)) {
			boolean wasPreset = current.preset() != null;
			edited(next);
			if (wasPreset || current.preset() != null) fillPresets();
		}
		UIComponent focused = root.focusHandler().focused();
		if (focused != null && fields().contains(focused)) typingIn = focused;
		if (search != null && !search.getValue().equals(shownSearch)) fillList(search.getValue());
		refreshPreview();
		if (unsaved && ticks - changedAt >= SAVE_DELAY) save();
	}

	private List<UIComponent> fields() {
		List<UIComponent> out = new ArrayList<>();
		if (titleField != null) out.add(titleField);
		out.addAll(lineFields);
		if (rulesArea != null) out.add(rulesArea);
		return out;
	}

	private void refreshPreview() {
		if (examples.isEmpty()) return;
		Example shown = examples.get(example);
		HudData data = data();
		EntryTitle.Look look = EntryTitle.look(current, Surveyor.HUD.data(), shown.shaft(), ShaftNames.defaults());
		previewText = look.text();
		rendered = current.render(data);
		String name = "§f" + shown.name() + " §7" + (example + 1) + "/" + examples.size();
		if (!name.equals(exampleLabel.text().getString())) exampleLabel.text(Component.literal(name));
		tip(exampleLabel, "§7" + shown.tip());
		for (int i = 0; i < hiddenLabels.size(); i++) {
			boolean hidden = i == 0 ? rendered.title() == null : i - 1 < rendered.lines().size() && rendered.lines().get(i - 1) == null;
			String text = hidden ? HIDDEN : "";
			if (!text.equals(hiddenLabels.get(i).text().getString())) hiddenLabels.get(i).text(Component.literal(text));
		}
		List<String> hints = current.hints(data);
		if (!hints.equals(shownHints) && hintBox != null) {
			shownHints = hints;
			hintBox.clearChildren();
			for (String hint : hints) hintBox.child(ScreenParts.wrapped(hint));
		}
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent release) {
		if (dragFrom >= 0) {
			int from = dragFrom;
			int to = dropIndex(release.y());
			dragFrom = -1;
			dropAt = -1;
			move(from, to);
			return true;
		}
		return super.mouseReleased(release);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent drag, double dx, double dy) {
		if (dragFrom >= 0) {
			dropAt = dropIndex(drag.y());
			return true;
		}
		return super.mouseDragged(drag, dx, dy);
	}

	// 0 to lines, the gap the mouse is nearest
	private int dropIndex(double mouseY) {
		for (int i = 0; i < lineRows.size(); i++) {
			FlowLayout row = lineRows.get(i);
			if (mouseY < row.y() + row.height() / 2.0) return i;
		}
		return lineRows.size();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (focusNext != null) {
			UIComponent field = focusNext;
			focusNext = null;
			root.focusHandler().focus(field, UIComponent.FocusSource.MOUSE_CLICK);
		}
		for (TextBoxComponent field : lineFields) {
			if (!field.isFocused()) ScreenParts.rehome(field);
		}
		if (titleField != null && !titleField.isFocused()) ScreenParts.rehome(titleField);
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		drawPreview(graphics);
		if (dragFrom >= 0 && !lineRows.isEmpty()) {
			int at = Math.clamp(dropAt, 0, lineRows.size());
			FlowLayout ref = lineRows.get(Math.min(at, lineRows.size() - 1));
			int y = at < lineRows.size() ? ref.y() - 2 : ref.y() + ref.height() + 1;
			graphics.fill(ref.x(), y, ref.x() + ref.width(), y + 1, 0xFFFFFF55);
		}
		List<FormattedCharSequence> lines = ScreenParts.pick(tips, mouseX, mouseY, UIComponent::hasParent);
		if (lines != null && dragFrom < 0) graphics.setTooltipForNextFrame(font, lines, ScreenParts.FIT, mouseX, mouseY, true);
	}

	// in the free room above the panels, full size when it fits
	private void drawPreview(GuiGraphicsExtractor graphics) {
		if (previewText == null || preview == null) return;
		int pickerHeight = font.lineHeight + 8;
		int top = preview.y() + 2;
		int room = preview.height() - pickerHeight - 4;
		if (room <= 4) return;
		float full = EntryTitleOverlay.height(font, previewText, 1);
		float size = Math.min(1, room / full);
		float h = full * size;
		float titleTop = top + (room - h) / 2;
		float centerY = titleTop + (font.lineHeight + 1) * 3 * size;
		EntryTitleOverlay.draw(graphics, font, previewText, width / 2f, centerY, width - 20, size);
	}

	private ButtonComponent chip(String name, boolean on, Runnable click) {
		ButtonComponent chip = PackButton.sized((on ? "§e" : "§f") + name, CHIP_PAD, b -> click.run());
		chip.verticalSizing(Sizing.fixed(CHIP));
		return chip;
	}

	private ButtonComponent button(String name, Runnable click) {
		ButtonComponent button = PackButton.sized(name, CHIP_PAD, b -> click.run());
		button.verticalSizing(Sizing.fixed(FIELD));
		return button;
	}

	private void tip(UIComponent c, String text) {
		tips.put(c, font.split(Component.literal(text), TIP_WIDTH));
	}

	@Override
	public void onClose() {
		save();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		super.removed();
		save();
	}
}
