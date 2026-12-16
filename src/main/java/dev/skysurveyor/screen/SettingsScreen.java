package dev.skysurveyor.screen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.ColorPickerComponent;
import io.wispforest.owo.ui.component.DiscreteSliderComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.debug.Checks;
import dev.skysurveyor.debug.EventLog;
import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.EditHudScreen;
import dev.skysurveyor.money.ItemPanel;
import dev.skysurveyor.money.ItemRules;
import dev.skysurveyor.money.LiveMoney;
import dev.skysurveyor.money.PriceBook;
import dev.skysurveyor.settings.Setting;
import dev.skysurveyor.settings.Setting.Action;
import dev.skysurveyor.settings.Setting.Choice;
import dev.skysurveyor.settings.Setting.Option;
import dev.skysurveyor.settings.Settings;
import dev.skysurveyor.settings.SettingsList;
import dev.skysurveyor.settings.SettingsList.Category;
import dev.skysurveyor.settings.SettingsList.Preview;
import dev.skysurveyor.settings.SettingsList.Section;
import dev.skysurveyor.settings.TitleSettings;
import dev.skysurveyor.sound.AlertSound;
import dev.skysurveyor.sound.BuiltInSound;
import dev.skysurveyor.sound.LiveSounds;
import dev.skysurveyor.sound.SoundFiles;
import dev.skysurveyor.sound.SoundPick;
import dev.skysurveyor.util.DataFolder;
import dev.skysurveyor.util.Format;

import static dev.skysurveyor.screen.ScreenParts.label;
import static dev.skysurveyor.screen.ScreenParts.wrapped;

// mockup docs/mockups/settings-v3.html
public final class SettingsScreen extends BaseOwoScreen<FlowLayout> implements ModScreen {
	private static final int ROW_FILL = 0x0CFFFFFF;
	private static final int ROW_HOVER = 0x18FFFFFF;
	private static final Surface SIDE_HOVER = Surface.flat(0x18FFFFFF);
	private static final Surface SIDE_SELECTED = Surface.flat(0x26FFFFFF);
	private static final int PADDING = 8;
	private static final int GAP = 4;
	private static final int BAR_PADDING = 4;
	private static final int BAR_GAP = 4;
	private static final int SIDE_PADDING = 3;
	private static final int MAIN_PADDING = 7;
	private static final int SCROLLBAR = 3;
	private static final int HELP_PADDING = 7;
	private static final int BUTTON = 16;
	private static final int FIELD = 44;
	// display choices
	private static final int ROW_TOP = 3;
	private static final int ROW_LEFT = 6;
	private static final int ROW_RIGHT = 5;
	private static final int ROW_GAP = 6;
	private static final int INDENT = 10;
	// roomy, caxton fonts run wider
	private static final int DROP_PAD = 18;
	private static final int SWATCH = 12;
	// display choices
	private static final int LIST_SWATCH = 7;
	private static final int SLIDER = 90;
	private static final int PICKER_WIDTH = 150;
	private static final int PICKER_HEIGHT = 60;
	// display choices, the mockup's popup
	private static final int SOUND_INNER = 172;
	private static final Surface SOUND_POPUP = Surface.flat(0xFA0C0C0C).and(Surface.outline(0xFF8A8A8A));
	// text narrower = control under it
	private static final int MIN_TEXT = 140;
	// at or below = every control under its text, like the mockup at scale 4
	private static final int STACK_WIDTH = 480;
	// above = help pane on the right
	private static final int PANE_WIDTH = 640;
	private static final int TIP_WIDTH = 200;
	// quiet ticks before a typed number applies
	private static final int TYPE_DELAY = 10;
	private static final String EDIT = "Edit";
	private static final int EDIT_PAD = 12;
	private static final Identifier SEARCH_ICON = icon("search_icon");
	private static final Identifier RESET_ICON = icon("reset_icon");
	private static final Identifier RESET_ALL_ICON = icon("reset_red_icon");
	private static final Identifier SPEAKER_ICON = icon("speaker_icon");
	private static final Identifier SPEAKER_OFF_ICON = icon("speaker_off_icon");

	private final Screen parent;
	private Settings settings = Surveyor.SETTINGS.get();
	private String query = "";
	private String category = SettingsList.MONEY;
	private FlowLayout root;
	private FlowLayout side;
	private FlowLayout body;
	private FlowLayout main;
	private KeptScroll mainScroll;
	// null = no pane at this size
	private FlowLayout help;
	private KeptScroll helpScroll;
	private TextBoxComponent search;
	private IconButton resetAll;
	private static final int OPTION_INDENT = 6;
	private static final int OPTION_RULE = 0xFF555555;
	// asks twice in place like the calculator + edit hud (review 12-03). any other click lets go
	private boolean resetArmed;
	private final Dropdown.Open dropdown = new Dropdown.Open();
	// the i's in the help pane, closed again for the next setting
	private boolean infoOpen;
	private boolean codesOpen;
	private final Map<UIComponent, List<FormattedCharSequence>> listTips = new IdentityHashMap<>();
	private LabelComponent bazaarAge;
	private LabelComponent binsAge;
	private String bazaarText;
	private String binsText;
	private LabelComponent saveNote;
	private String saveText;
	private final List<Row> rows = new ArrayList<>();
	// title text boxes in the pane, gone w/ it
	private final List<TitleField> titleFields = new ArrayList<>();
	// null = no preview shown
	private FlowLayout previewBox;
	// what the pane shows, so a refresh keeps its scroll
	private Object helpFor;
	// built once per size, a category or search only re-adds them
	private final Map<Setting, Row> built = new IdentityHashMap<>();
	// what the page lists now, folding changes it
	private List<Setting> shown = List.of();
	private final List<TextBoxComponent> homeFields = new ArrayList<>();
	private final Map<UIComponent, List<FormattedCharSequence>> tips = new IdentityHashMap<>();
	private String sideKey;
	// row under the mouse, row the pane shows
	private Row hovered;
	private Setting hot;
	// bug reports page: the checks block. hotCheck = pane shows it
	private final Map<UIComponent, Checks.Check> checkRows = new LinkedHashMap<>();
	private Checks.Check hotCheck;
	private boolean checksOpen;
	private List<Checks.Check> shownChecks = List.of();
	private List<Checks.Check> checks;
	private int checksAt;
	private int builtWidth;
	private int builtHeight;
	private int ticks;

	public SettingsScreen(Screen parent) {
		super(Component.literal("Surveyor Settings"));
		this.parent = parent;
		Surveyor.MONEY.refresh();
	}

	private static Identifier icon(String name) {
		return Identifier.fromNamespaceAndPath("skysurveyor", "textures/gui/" + name + ".png");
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
		flushTyped();
		minecraft.gui.setScreen(parent);
	}

	@Override
	protected void build(FlowLayout root) {
		this.root = root;
		dropdown.attach(root, width, height);
		root.surface(Surface.VANILLA_TRANSLUCENT);
		root.padding(Insets.of(PADDING));
		// no gap: owo counts the dropdown in it, the page jumped. margins instead
		rebuild();
	}

	// owo calls build() once, rebuild on resize
	@Override
	protected void init() {
		super.init();
		if (root != null && (width != builtWidth || height != builtHeight)) rebuild();
	}

	@Override
	public void tick() {
		super.tick();
		String typed = search.getValue();
		if (!typed.equals(query)) {
			query = typed;
			hot = null;
			hotCheck = null;
			fillBody();
		}
		for (Row row : List.copyOf(rows)) row.poll();
		pollTitles();
		// hand edit picked up on the io thread
		Settings now = Surveyor.SETTINGS.get();
		if (!now.equals(settings)) {
			settings = now;
			changed();
		}
		if (++ticks % 10 == 0) updatePrices();
		// display choice, checks move slowly. status only, the prices line ticks every second. never under an open list
		if (ticks % 40 == 0 && !searching() && category.equals(SettingsList.DEV) && dropdown.key() == null
				&& !statuses(checksNow()).equals(statuses(shownChecks))) {
			fillBody();
		}
		updateSaveNote();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		homeFields.forEach(ScreenParts::rehome);
		homeFields.clear();
		trackHover(mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		drawTip(graphics, mouseX, mouseY);
	}

	private void rebuild() {
		builtWidth = width;
		builtHeight = height;
		flushTyped();
		built.clear();
		rows.clear();
		hot = null;
		hotCheck = null;
		hovered = null;
		sideKey = null;
		dropdown.close();
		root.clearChildren();
		root.child(topBar());
		body = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.expand());
		body.gap(GAP);
		body.margins(Insets.vertical(GAP));
		side = UIContainers.verticalFlow(Sizing.fixed(sideWidth()), Sizing.fill(100));
		side.surface(ScreenParts.PANEL);
		side.padding(Insets.of(SIDE_PADDING));
		side.gap(1);
		main = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		main.gap(2);
		mainScroll = new KeptScroll(Sizing.expand(), Sizing.fill(100), main);
		mainScroll.surface(ScreenParts.PANEL);
		mainScroll.padding(Insets.of(MAIN_PADDING));
		mainScroll.scrollbarThiccness(SCROLLBAR);
		body.child(side);
		body.child(mainScroll);
		help = null;
		helpScroll = null;
		if (pane()) {
			help = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
			help.gap(3);
			helpScroll = new KeptScroll(Sizing.fixed(helpWidth()), Sizing.fill(100), help);
			helpScroll.surface(ScreenParts.PANEL);
			helpScroll.padding(Insets.of(HELP_PADDING - 1, HELP_PADDING, HELP_PADDING, HELP_PADDING));
			body.child(helpScroll);
		}
		root.child(body);
		FlowLayout footer = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		footer.gap(16);
		saveNote = label("");
		saveText = null;
		updateSaveNote();
		footer.child(saveNote);
		root.child(footer);
		fillBody();
	}

	private FlowLayout topBar() {
		FlowLayout bar = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		bar.surface(ScreenParts.PANEL);
		bar.padding(Insets.of(BAR_PADDING));
		bar.gap(BAR_GAP);
		bar.verticalAlignment(VerticalAlignment.CENTER);
		FlowLayout title = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		title.gap(3);
		title.verticalAlignment(VerticalAlignment.CENTER);
		title.margins(Insets.left(2));
		title.child(ItemSprite.COMMAND_BLOCK.component());
		title.child(label(width <= STACK_WIDTH ? "§fSettings" : "§fSurveyor §7Settings"));
		bar.child(title);
		bar.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.content()));
		resetAll = new IconButton(Component.literal("Reset all"), RESET_ALL_ICON, 8, 8, b -> pressResetAll());
		resetAll.height(BUTTON);
		resetAll.margins(Insets.right(6));
		updateResetAll();
		bar.child(resetAll);
		// same spot as the journal's, not a category (player review 12-04)
		IconButton editHud = IconButton.item(Component.literal("Edit HUD"), ItemSprite.ARMOR_STAND, b -> {
			flushTyped();
			minecraft.gui.setScreen(new EditHudScreen(this, Surveyor.HUD));
		});
		editHud.height(BUTTON);
		editHud.margins(Insets.right(6));
		bar.child(editHud);
		bar.child(UIComponents.texture(SEARCH_ICON, 0, 0, 8, 8, 8, 8));
		String typed = search == null ? "" : search.getValue();
		search = UIComponents.textBox(Sizing.fixed(width <= 480 ? 100 : width <= 640 ? 130 : 160));
		search.verticalSizing(Sizing.fixed(BUTTON));
		search.setMaxLength(64);
		search.text(typed);
		search.setHint(Component.literal("Search settings").setStyle(EditBox.SEARCH_HINT_STYLE));
		homeFields.add(search);
		bar.child(search);
		// done = closes, like edit hud
		ButtonComponent back = PackButton.button(Component.literal("Done"), b -> onClose());
		// same as owo's content(6)
		back.horizontalSizing(Sizing.fixed(font.width("Done") + 20));
		back.margins(Insets.left(2));
		bar.child(back);
		return bar;
	}

	// fits "Bug reports 1" in the vanilla font
	private int sideWidth() {
		// +8 for the 16 wide item icons
		return width <= 640 ? 112 : 124;
	}

	private boolean pane() {
		return width > PANE_WIDTH;
	}

	// mockup 250 at 960
	private int helpWidth() {
		return Math.clamp(width * 26 / 100, 200, 340);
	}

	private int helpInner() {
		return helpWidth() - 2 * HELP_PADDING - SCROLLBAR;
	}

	private int mainInner() {
		int used = 2 * PADDING + sideWidth() + GAP + 2 * MAIN_PADDING + SCROLLBAR + 2;
		if (pane()) used += helpWidth() + GAP;
		return width - used;
	}

	private boolean searching() {
		return !query.isBlank();
	}

	// added in one go, owo relayouts per child
	private void fillBody() {
		flushTyped();
		dropdown.close();
		rows.clear();
		bazaarAge = null;
		binsAge = null;
		bazaarText = null;
		binsText = null;
		hovered = null;
		main.clearChildren();
		List<UIComponent> list = new ArrayList<>();
		if (searching()) fillSearch(list);
		else fillCategory(list, category(category));
		main.children(list);
		shown = rows.stream().map(r -> r.setting).toList();
		fillSide();
		refreshRows();
		updatePrices();
		fillHelp();
	}

	private static Category category(String id) {
		return SettingsList.CATEGORIES.stream().filter(c -> c.id().equals(id)).findFirst().orElse(SettingsList.CATEGORIES.getFirst());
	}

	// counts or hits change it, else kept
	private void fillSide() {
		Checks.Status worst = Checks.worst(checksNow());
		StringBuilder key = new StringBuilder(category).append('|').append(query).append('|').append(worst);
		for (Category c : SettingsList.CATEGORIES) {
			if (searching()) key.append('|').append(c.matching(query).settings().size());
		}
		if (key.toString().equals(sideKey)) return;
		sideKey = key.toString();
		side.clearChildren();
		List<UIComponent> entries = new ArrayList<>();
		boolean lined = false;
		for (Category c : SettingsList.CATEGORIES) {
			if (c.apart() && !lined) {
				lined = true;
				entries.add(UIContainers.verticalFlow(Sizing.fill(100), Sizing.expand()));
				FlowLayout line = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(1));
				line.surface(Surface.flat(0x1CFFFFFF));
				line.margins(Insets.of(3, 3, 2, 2));
				entries.add(line);
			}
			int hits = searching() ? c.matching(query).settings().size() : 0;
			boolean on = !searching() && c.id().equals(category);
			FlowLayout row = clickRow(18, on, () -> {
				category = c.id();
				query = "";
				search.setValue("");
				hot = null;
				hotCheck = null;
				fillBody();
				mainScroll.offset(0);
			});
			row.padding(Insets.horizontal(4));
			row.gap(4);
			row.child(ItemSprite.item(c.icon()).component());
			boolean dim = searching() ? hits == 0 : c.apart() && !on;
			// search hits only, a changed count read like a notification
			String number = searching() && hits > 0 ? "§7" + hits : "";
			// one line, clipped if the count leaves no room
			int room = sideWidth() - 2 * SIDE_PADDING - 8 - ItemSprite.SIZE - 4 - 4 - (number.isEmpty() ? 0 : 4 + font.width(number));
			row.child(label((on ? "§e" : dim ? "§8" : "§f") + ScreenParts.clip(font, c.name(), room)));
			row.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
			if (!number.isEmpty()) row.child(label(number));
			if (!searching() && worst != null && c.id().equals(SettingsList.DEV)) row.child(dot(worst));
			entries.add(row);
		}
		side.children(entries);
	}

	private FlowLayout clickRow(int height, boolean selected, Runnable click) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(height));
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.surface(selected ? SIDE_SELECTED : Surface.BLANK);
		if (selected) return row;
		row.cursorStyle(CursorStyle.HAND);
		row.mouseEnter().subscribe(() -> row.surface(SIDE_HOVER));
		row.mouseLeave().subscribe(() -> row.surface(Surface.BLANK));
		row.mouseDown().subscribe((event, doubleClick) -> {
			click.run();
			return true;
		});
		return row;
	}

	private void fillSearch(List<UIComponent> list) {
		boolean any = false;
		// edit hud is the button up top now, not a setting
		// 3+ letters, else "s" or "e" shows it too
		String typed = query.strip().toLowerCase(Locale.ROOT);
		if (typed.length() >= 3 && "edit hud /sv hud".contains(typed)) {
			list.add(wrapped("§7Edit HUD is the button next to search. /sv hud opens it too."));
			any = true;
		}
		for (Category c : SettingsList.CATEGORIES) {
			Category hits = c.matching(query);
			if (hits.sections().isEmpty()) continue;
			LabelComponent head = label("§e" + c.name());
			head.margins(Insets.of(any ? 10 : 2, 1, 0, 0));
			list.add(head);
			// folded ones show too, not indented
			for (Setting setting : hits.settings()) addRow(list, setting, false);
			any = true;
		}
		if (!any) list.add(wrapped("§8No settings match \"" + query.strip() + "\""));
	}

	private void fillCategory(List<UIComponent> list, Category c) {
		if (!pane()) {
			LabelComponent intro = label("§7" + c.description());
			intro.horizontalSizing(Sizing.fixed(mainInner()));
			intro.margins(Insets.bottom(2));
			list.add(intro);
		}
		boolean first = true;
		if (c.id().equals(SettingsList.DEV)) {
			checks(list);
			first = false;
		}
		for (Section section : c.sections()) {
			list.add(sectionHead(section.name(), first));
			first = false;
			for (Setting setting : section.settings()) {
				if (!setting.folded(settings)) addRow(list, setting, setting.isChild());
			}
		}
		if (c.id().equals(SettingsList.MONEY)) prices(list);
	}

	// what's off 1st w/ what to do, the fine ones fold into one line (mockups/reports-v1.html)
	private void checks(List<UIComponent> list) {
		checkRows.clear();
		List<Checks.Check> all = checksNow();
		shownChecks = all;
		long open = all.stream().filter(ch -> ch.status() == Checks.Status.BAD || ch.status() == Checks.Status.WARN).count();
		list.add(sectionHead("Checks" + (open > 0 ? "  §7" + open + " to look at" : ""), true));
		// cant tell yet folds w/ the fine ones, only real problems take room
		List<Checks.Check> folded = new ArrayList<>();
		for (Checks.Check check : all) {
			if (check.status() == Checks.Status.OK || check.status() == Checks.Status.WAIT) folded.add(check);
			else list.add(checkRow(check, false));
		}
		if (folded.isEmpty()) return;
		if (checksOpen) {
			for (Checks.Check check : folded) list.add(checkRow(check, true));
			list.add(foldRow("§7Show less", false));
		} else {
			long fine = folded.stream().filter(ch -> ch.status() == Checks.Status.OK).count();
			long waiting = folded.size() - fine;
			String count = (fine > 0 ? fine + " fine" : "") + (fine > 0 && waiting > 0 ? ", " : "") + (waiting > 0 ? waiting + " can't tell yet" : "");
			String names = String.join(", ", folded.stream().map(Checks.Check::name).toList());
			list.add(foldRow("§f" + count + (narrow() ? "" : "  §7" + names), true));
		}
	}

	// owo tooltips dont wrap. colour code at the start carries to each piece
	private List<String> wrap(List<String> lines) {
		List<String> out = new ArrayList<>();
		for (String line : lines) {
			String colour = line.startsWith("§") && line.length() > 1 ? line.substring(0, 2) : "";
			out.addAll(ScreenParts.wrap(font, TIP_WIDTH, colour, line.substring(colour.length())));
		}
		return out;
	}

	private static List<String> statuses(List<Checks.Check> checks) {
		return checks.stream().map(c -> c.id() + " " + c.status()).toList();
	}

	// one run per tick, the sidebar, page + tick all ask
	private List<Checks.Check> checksNow() {
		if (checks == null || checksAt != ticks) {
			checks = Checks.sorted(Surveyor.CHECKS.run());
			checksAt = ticks;
		}
		return checks;
	}

	private boolean narrow() {
		return width <= 480;
	}

	private FlowLayout checkRow(Checks.Check check, boolean thin) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fixed(mainInner()), Sizing.content());
		row.surface(Surface.flat(ROW_FILL));
		row.padding(Insets.of(ROW_TOP, ROW_TOP, ROW_LEFT, ROW_RIGHT));
		row.gap(6);
		row.margins(Insets.top(2));
		row.verticalAlignment(thin ? VerticalAlignment.CENTER : VerticalAlignment.TOP);
		FlowLayout dot = dot(check.status());
		// on the name line
		if (!thin) dot.margins(Insets.top(2));
		row.child(dot);
		int textWidth = mainInner() - ROW_LEFT - ROW_RIGHT - 4 - 6;
		FlowLayout text = UIContainers.verticalFlow(Sizing.fixed(textWidth), Sizing.content());
		if (thin) {
			text.child(label(ScreenParts.clip(font, "§f" + check.name() + "  §7" + check.line(), textWidth)));
		} else {
			text.child(label("§f" + check.name()));
			LabelComponent line = label("§7" + check.line());
			line.horizontalSizing(Sizing.fixed(textWidth));
			text.child(line);
			if (check.fix() != null) {
				LabelComponent fix = label("§f" + check.fix());
				fix.horizontalSizing(Sizing.fixed(textWidth));
				text.child(fix);
			}
		}
		row.child(text);
		List<String> tip = new ArrayList<>(List.of("§f" + check.name(), "§7Now: " + check.line()));
		if (check.help() != null) tip.add("§7" + check.help());
		if (check.fix() != null) tip.add("§f" + check.fix());
		// pane shows it at scale 2
		if (!pane()) ScreenParts.tip(row, wrap(tip));
		checkRows.put(row, check);
		return row;
	}

	private FlowLayout foldRow(String text, boolean open) {
		FlowLayout row = clickRow(16, false, () -> {
			checksOpen = open;
			fillBody();
		});
		row.horizontalSizing(Sizing.fixed(mainInner()));
		row.padding(Insets.horizontal(ROW_LEFT));
		row.margins(Insets.top(2));
		row.gap(6);
		if (open) row.child(dot(Checks.Status.OK));
		row.child(label(ScreenParts.clip(font, text, mainInner() - ROW_LEFT - ROW_RIGHT - 12)));
		return row;
	}

	private static FlowLayout dot(Checks.Status status) {
		FlowLayout dot = UIContainers.horizontalFlow(Sizing.fixed(4), Sizing.fixed(4));
		dot.surface(Surface.flat(status.dot()));
		return dot;
	}

	private void checkHelp(List<UIComponent> parts, Checks.Check check) {
		parts.add(helpLine("§f" + check.name()));
		if (check.help() != null) parts.add(helpLine("§7" + check.help()));
		if (check.fix() != null) {
			LabelComponent head = helpLine("§fWhat to do");
			head.margins(Insets.top(3));
			parts.add(head);
			parts.add(helpLine("§7" + check.fix()));
		}
		LabelComponent now = helpLine("§8Now: " + check.line());
		now.margins(Insets.top(2));
		parts.add(now);
	}

	private void addRow(List<UIComponent> list, Setting setting, boolean indented) {
		Row row = built.computeIfAbsent(setting, Row::new);
		row.place(indented);
		list.add(row.box);
		rows.add(row);
	}

	private FlowLayout sectionHead(String name, boolean first) {
		FlowLayout head = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		head.gap(4);
		head.verticalAlignment(VerticalAlignment.CENTER);
		head.margins(Insets.of(first ? 2 : 9, 1, 0, 0));
		head.child(label("§f" + name));
		head.child(UIComponents.box(Sizing.expand(), Sizing.fixed(1)).color(Color.ofArgb(0x1CFFFFFF)).fill(true));
		return head;
	}

	private void prices(List<UIComponent> list) {
		list.add(sectionHead("Prices", false));
		FlowLayout box = UIContainers.verticalFlow(Sizing.fixed(mainInner()), Sizing.content());
		box.surface(Surface.flat(ROW_FILL));
		box.padding(Insets.of(ROW_TOP, ROW_TOP, ROW_LEFT, ROW_RIGHT));
		box.gap(1);
		box.margins(Insets.top(2));
		FlowLayout ages = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		ages.gap(12);
		bazaarAge = label("");
		binsAge = label("");
		ages.child(bazaarAge);
		ages.child(binsAge);
		box.child(ages);
		list.add(box);
	}

	// pane: the hot setting, else the category
	private void fillHelp() {
		if (help == null) return;
		saveTitles();
		help.clearChildren();
		titleFields.clear();
		previewBox = null;
		Object now = hot != null ? hot : hotCheck != null ? hotCheck : category;
		if (!Objects.equals(now, helpFor)) {
			infoOpen = false;
			codesOpen = false;
		}
		List<UIComponent> parts = new ArrayList<>();
		if (hot != null) settingHelp(parts, hot);
		else if (hotCheck != null) checkHelp(parts, hotCheck);
		else categoryHelp(parts);
		help.children(parts);
		if (!Objects.equals(now, helpFor)) helpScroll.offset(0);
		helpFor = now;
	}

	// typed text shows here, the boxes stay
	private void fillPreview() {
		if (previewBox == null || hot == null) return;
		Preview preview = SettingsList.preview(hot);
		previewBox.clearChildren();
		if (preview != null) previewBox.children(SettingsPreviews.of(preview, settings, font, helpInner(), hot.name()));
	}

	private void categoryHelp(List<UIComponent> parts) {
		Category c = category(category);
		parts.add(helpLine(searching() ? "§fSearch" : "§f" + c.name()));
		if (!searching()) parts.add(helpLine("§7" + c.description()));
	}

	private void settingHelp(List<UIComponent> parts, Setting setting) {
		String info = SettingsList.info(setting);
		parts.add(headWithInfo("§f" + setting.name(), info != null));
		parts.add(helpLine("§7" + setting.description()));
		if (info != null && infoOpen) parts.add(helpLine("§7" + info));
		if (setting instanceof Action action && SettingsList.PER_ITEM.equals(action.id())) perItemHelp(parts);
		if (setting instanceof Choice<?> choice) options(parts, choice);
		String unused = setting.unused(settings);
		if (unused != null) parts.add(helpLine("§8" + unused + "."));
		Preview preview = SettingsList.preview(setting);
		if (preview != null) {
			previewBox = UIContainers.verticalFlow(Sizing.content(), Sizing.content());
			previewBox.gap(3);
			previewBox.children(SettingsPreviews.of(preview, settings, font, helpInner(), setting.name()));
			parts.add(previewBox);
		}
		List<AlertText> texts = AlertText.of(setting.name());
		if (!texts.isEmpty()) titleEditor(parts, texts);
	}

	// own picks, as the panel shows them
	private void perItemHelp(List<UIComponent> parts) {
		ItemRules rules = settings.money().rules();
		if (rules.isEmpty()) {
			LabelComponent all = helpLine("§7Everything at Sell price.");
			all.margins(Insets.top(4));
			parts.add(all);
			return;
		}
		Map<String, String> names = new HashMap<>();
		Surveyor.MONEY.allItemIds().forEach((name, id) -> names.putIfAbsent(id, name));
		boolean first = true;
		for (Map.Entry<String, ItemRules.Rule> rule : rules.rules().entrySet()) {
			ItemRules.Rule r = rule.getValue();
			String state = Boolean.FALSE.equals(r.count()) ? "§8not counted"
					: r.sell() != null ? (settings.money().isIronman() ? "§8" : "§e") + PerItemScreen.chip(r.sell()) : "§fcounted";
			FlowLayout row = UIContainers.horizontalFlow(Sizing.fixed(helpInner()), Sizing.content());
			if (first) row.margins(Insets.top(4));
			first = false;
			String name = ItemPanel.name(rule.getKey(), names.getOrDefault(rule.getKey(), rule.getKey()));
			row.child(label("§f" + ScreenParts.clip(font, name, helpInner() - font.width(ScreenParts.strip(state)) - 6)));
			row.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
			row.child(label(state));
			parts.add(row);
		}
	}

	// own title text, the preview above follows
	private void titleEditor(List<UIComponent> parts, List<AlertText> texts) {
		FlowLayout head = headWithInfo("§fTitle text", true, codesOpen, open -> codesOpen = open);
		head.margins(Insets.top(8));
		parts.add(head);
		String name = texts.getFirst().placeholder();
		if (codesOpen) parts.add(helpLine("§7& and a code for colours: &c red, &a green, &6 gold, &7 grey, &l bold."
				+ (name == null ? "" : " " + name + " is its name.") + " An empty line under it shows none."));
		for (AlertText text : texts) {
			String what = text.part();
			parts.add(helpLine("§7" + (what.isEmpty() ? "Title" : what + " title")));
			parts.add(titleBox(text, false));
			parts.add(helpLine("§7" + (what.isEmpty() ? "Line under it" : what + " line")));
			parts.add(titleBox(text, true));
		}
		if (texts.stream().anyMatch(t -> !settings.titles().isDefault(t))) {
			LabelComponent reset = helpLine("§eReset text");
			reset.cursorStyle(CursorStyle.HAND);
			reset.mouseDown().subscribe((event, doubleClick) -> {
				for (TitleField field : titleFields) field.pending = false;
				apply(s -> {
					TitleSettings titles = s.titles();
					for (AlertText text : texts) titles = titles.reset(text);
					return s.withTitles(titles);
				});
				fillHelp();
				return true;
			});
			parts.add(reset);
		}
	}

	private TextBoxComponent titleBox(AlertText text, boolean line) {
		TextBoxComponent box = UIComponents.textBox(Sizing.fixed(helpInner()));
		box.verticalSizing(Sizing.fixed(BUTTON));
		box.setMaxLength(TitleSettings.MAX_LENGTH);
		box.text(line ? settings.titles().line(text) : settings.titles().title(text));
		homeFields.add(box);
		titleFields.add(new TitleField(text, line, box));
		return box;
	}

	private boolean titleTyping() {
		for (TitleField field : titleFields) {
			if (field.box.isFocused()) return true;
		}
		return false;
	}

	// polled bc caxton cancels onValueChange
	private void pollTitles() {
		for (TitleField field : List.copyOf(titleFields)) {
			String value = field.box.getValue();
			if (!value.equals(field.last)) {
				field.last = value;
				field.pending = true;
				field.typedAt = ticks;
			}
			if (field.pending && (!field.box.isFocused() || ticks - field.typedAt >= TYPE_DELAY)) {
				field.pending = false;
				apply(s -> s.withTitles(s.titles().with(field.text, field.line, value)));
				// a rebuild drops the rest, they saved first
				return;
			}
		}
	}

	// before the pane goes, no rebuild
	private void saveTitles() {
		TitleSettings titles = settings.titles();
		for (TitleField field : titleFields) {
			if (!field.pending) continue;
			field.pending = false;
			titles = titles.with(field.text, field.line, field.box.getValue());
		}
		if (titles.equals(settings.titles())) return;
		TitleSettings next = titles;
		settings = Surveyor.SETTINGS.change(s -> s.withTitles(next));
		updateResetAll();
	}

	private static final class TitleField {
		private final AlertText text;
		private final boolean line;
		private final TextBoxComponent box;
		private String last;
		private boolean pending;
		private int typedAt;

		TitleField(AlertText text, boolean line, TextBoxComponent box) {
			this.text = text;
			this.line = line;
			this.box = box;
			last = box.getValue();
		}
	}

	// indented under a line, apart from the setting's own text (player review 12-04)
	private <T> void options(List<UIComponent> parts, Choice<T> choice) {
		T value = choice.get().apply(settings);
		FlowLayout group = UIContainers.verticalFlow(Sizing.content(), Sizing.content());
		group.margins(Insets.of(5, 1, 1, 0));
		group.padding(Insets.left(OPTION_INDENT));
		group.gap(3);
		group.surface((graphics, c) -> graphics.fill(c.x(), c.y(), c.x() + 1, c.y() + c.height(), OPTION_RULE));
		for (Option<T> option : choice.options()) {
			FlowLayout block = UIContainers.verticalFlow(Sizing.content(), Sizing.content());
			block.child(helpLine((option.value().equals(value) ? "§e" : "§f") + option.label(), OPTION_INDENT));
			block.child(helpLine("§7" + option.tip(), OPTION_INDENT));
			group.child(block);
		}
		parts.add(group);
	}

	private LabelComponent helpLine(String text) {
		return helpLine(text, 0);
	}

	private FlowLayout headWithInfo(String text, boolean info) {
		return headWithInfo(text, info, infoOpen, open -> infoOpen = open);
	}

	// name + i, a click refills the pane w/ the details
	private FlowLayout headWithInfo(String text, boolean info, boolean open, Consumer<Boolean> toggled) {
		FlowLayout head = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		head.gap(4);
		head.verticalAlignment(VerticalAlignment.CENTER);
		LabelComponent name = label(text);
		name.horizontalSizing(Sizing.fixed(Math.min(font.width(text) + 2, helpInner() - Info.SIZE - 4)));
		head.child(name);
		if (info) head.child(Info.icon(open, () -> {
			toggled.accept(!open);
			fillHelp();
		}).holder);
		return head;
	}

	private LabelComponent helpLine(String text, int indent) {
		LabelComponent line = label(text);
		line.horizontalSizing(Sizing.fixed(helpInner() - indent));
		return line;
	}

	private void updateResetAll() {
		boolean any = !SettingsList.allDefault(settings);
		if (!any) resetArmed = false;
		resetAll.active(any);
		resetAll.icon(any ? RESET_ALL_ICON : RESET_ICON);
		String text = !any ? "§8Reset all" : resetArmed ? "§cReally reset all?" : "§cReset all";
		if (!text.equals(resetAll.getMessage().getString())) resetAll.text(Component.literal(text));
		tip(resetAll, resetArmed ? "§fReally reset all?\n§7Click again: every Surveyor setting goes back to its default.\n§7Your journal, HUD, personal bests and game logs stay. This can't be undone"
				: "§fReset every setting to its default. Asks first.");
	}

	private void pressResetAll() {
		flushTyped();
		if (!resetArmed) {
			resetArmed = true;
			updateResetAll();
			return;
		}
		resetArmed = false;
		Surveyor.SETTINGS.change(SettingsList::resetAll);
		// tick picks up the change
		updateResetAll();
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
		if (resetArmed && !resetAll.isInBoundingBox(click.x(), click.y())) {
			resetArmed = false;
			updateResetAll();
		}
		if (dropdown.click(click.x(), click.y())) return true;
		return super.mouseClicked(click, doubled);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		dropdown.scroll(mouseX, mouseY);
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent key) {
		if (key.isEscape() && dropdown.close()) return true;
		return super.keyPressed(key);
	}

	// row under the mouse lights up and fills the pane. pane keeps it while the mouse is right of the side
	private void trackHover(int mouseX, int mouseY) {
		Row over = null;
		// open list keeps its row, rows under it dont light up
		if (dropdown.over(mouseX, mouseY)) over = (Row) dropdown.key();
		else if (mainScroll.isInBoundingBox(mouseX, mouseY)) {
			for (Row row : rows) {
				if (row.box.hasParent() && row.box.isInBoundingBox(mouseX, mouseY)) {
					over = row;
					break;
				}
			}
		}
		hovered = over;
		// typing a title keeps its pane
		if (help == null || titleTyping()) return;
		Checks.Check check = null;
		if (over == null && mainScroll.isInBoundingBox(mouseX, mouseY)) {
			for (Map.Entry<UIComponent, Checks.Check> row : checkRows.entrySet()) {
				if (row.getKey().hasParent() && row.getKey().isInBoundingBox(mouseX, mouseY)) check = row.getValue();
			}
		}
		if (check != null && check != hotCheck) {
			hotCheck = check;
			hot = null;
			fillHelp();
			return;
		}
		if (check == null && over != null) hotCheck = null;
		Setting want = hot;
		if (over != null) want = over.setting;
		else if (!(mouseX >= mainScroll.x() && mouseY >= body.y() && mouseY < body.y() + body.height())) want = null;
		if (want != hot) {
			hot = want;
			fillHelp();
		}
	}

	private void updatePrices() {
		if (bazaarAge == null) return;
		PriceBook book = Surveyor.MONEY.book();
		long now = System.currentTimeMillis();
		String bazaar = "§7Bazaar " + age(book.bazaarAt(), LiveMoney.BAZAAR_MAX_AGE, now);
		String bins = "§7Lowest BIN " + age(book.binsAt(), LiveMoney.BINS_MAX_AGE, now);
		// .text() relayouts the page even when nothing changed
		if (!bazaar.equals(bazaarText)) bazaarAge.text(Component.literal(bazaarText = bazaar));
		if (!bins.equals(binsText)) binsAge.text(Component.literal(binsText = bins));
	}

	private void updateSaveNote() {
		// same words as edit hud
		String text = Surveyor.SETTINGS.saveError() == null ? "" : "§cCouldn't save your settings (config.json). The log says why";
		if (!text.equals(saveText)) saveNote.text(Component.literal(saveText = text));
	}

	// gray = waits for next shaft or journal open
	private static String age(long at, long maxAge, long now) {
		boolean fresh = at > 0 && now - at <= maxAge;
		if (!fresh && Surveyor.MONEY.refreshing()) return "§7fetching";
		if (at <= 0) return "§8never";
		return (fresh ? "§a" : "§7") + Format.ago(now - at);
	}

	// true = changed
	private boolean apply(Function<Settings, Settings> change) {
		// click lands before the tick
		flushTyped();
		Settings next = Surveyor.SETTINGS.change(change);
		if (next.equals(settings)) return false;
		settings = next;
		changed();
		return true;
	}

	// a fold opened or closed = new list, else refresh in place
	private void changed() {
		// f.e. auto-record is a check
		checks = null;
		updateResetAll();
		if (!searching() && !category(category).shown(settings).equals(shown)) {
			fillBody();
			return;
		}
		refreshRows();
		fillSide();
		// typing: the boxes stay, only the preview follows
		if (titleTyping()) fillPreview();
		else fillHelp();
	}

	private void flushTyped() {
		for (Row row : List.copyOf(rows)) row.flush();
		saveTitles();
	}

	private void refreshRows() {
		for (Row row : rows) row.refresh();
	}

	private void tip(UIComponent c, String text) {
		tips.put(c, font.split(Component.literal(text), TIP_WIDTH));
	}

	// removed parts keep their old bounds, so hasParent
	private void drawTip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		List<FormattedCharSequence> lines = null;
		if (dropdown.over(mouseX, mouseY)) lines = ScreenParts.pick(listTips, mouseX, mouseY, UIComponent::hasParent);
		else if (resetAll.isInBoundingBox(mouseX, mouseY)) lines = tips.get(resetAll);
		else if (mainScroll.isInBoundingBox(mouseX, mouseY) || helpScroll != null && helpScroll.isInBoundingBox(mouseX, mouseY)) {
			Map<UIComponent, List<FormattedCharSequence>> all = new IdentityHashMap<>(tips);
			for (Row row : rows) all.putAll(row.tips);
			lines = ScreenParts.pick(all, mouseX, mouseY, UIComponent::hasParent);
		}
		if (lines != null) graphics.setTooltipForNextFrame(font, lines, ScreenParts.FIT, mouseX, mouseY, true);
	}

	private int controlWidth(Setting setting) {
		return switch (setting) {
			case Choice<?> choice -> dropWidth(choice) + (colours(choice) ? SWATCH + 2 : 0);
			case Setting.Number number when number.slider() -> SLIDER;
			case Setting.Number number -> fieldWidth(number) + 3 + font.width(number.unit());
			case Setting.Toggle toggle -> Switch.width(font, true) + (toggle.swatch() == null ? 0 : SWATCH + 4)
					+ (toggle.beside() == null ? 0 : font.width(toggle.beside().name()) + 4 + fieldWidth(toggle.beside()) + 4
							+ (toggle.beside().unit().isEmpty() ? 0 : font.width(toggle.beside().unit()) + 6))
					+ (AlertSound.ofSetting(toggle.name()) == null ? 0 : BUTTON + 2)
					+ (toggle.panel() == null ? 0 : font.width(EDIT) + EDIT_PAD + 2)
					+ (toggle.pick() == null ? 0 : dropWidth(toggle.pick()) + 2);
			case Action action -> font.width(action.button()) + actionPad(action);
		};
	}

	// opens a panel: same size as the Edit beside a toggle
	private static int actionPad(Action action) {
		return SettingsList.PER_ITEM.equals(action.id()) ? EDIT_PAD : 20;
	}

	private int fieldWidth(Setting.Number number) {
		int widest = Math.max(font.width(Setting.Number.format(number.max())), font.width(number.defaultText()));
		return Math.max(FIELD, widest + 16);
	}

	private static boolean colours(Choice<?> choice) {
		return choice.options().stream().anyMatch(o -> o.rgb() != null);
	}

	// widest pick, so it doesnt jump
	private int dropWidth(Choice<?> choice) {
		return Dropdown.buttonWidth(font, choice.options().stream().map(Option::label).toList(), DROP_PAD);
	}

	private void runAction(Action action, Row row) {
		switch (action.id()) {
			case SettingsList.PER_ITEM -> {
				flushTyped();
				minecraft.gui.setScreen(new PerItemScreen(this));
			}
			case SettingsList.MAKE_REPORT -> {
				flushTyped();
				minecraft.gui.setScreen(new ReportScreen(this));
			}
			case SettingsList.OPEN_LOGS -> {
				Path logs = DataFolder.logs(minecraft.gameDirectory.toPath().resolve(DataFolder.NAME));
				try {
					Files.createDirectories(logs);
				} catch (IOException e) {
					// file manager says so
				}
				Util.getPlatform().openPath(logs);
			}
			default -> {
			}
		}
	}

	// Edit beside a toggle
	private void openPanel(String panel) {
		flushTyped();
		if (SettingsList.PORTAL_PANEL.equals(panel)) minecraft.gui.setScreen(new PortalScreen(this));
		if (SettingsList.ENTRY_TITLE_PANEL.equals(panel)) minecraft.gui.setScreen(new EntryTitleScreen(this));
	}

	// screenshot test
	public void openSounds(String setting) {
		for (Row row : rows) {
			if (row.setting.name().equals(setting) && row.alertSound != null) row.toggleSounds();
		}
	}

	private final class Row {
		private final Setting setting;
		private final FlowLayout box;
		// only while shown, drawTip reads them
		private final Map<UIComponent, List<FormattedCharSequence>> tips = new IdentityHashMap<>();
		private int indent;
		private final FlowLayout text;
		private final FlowLayout nameRow;
		private final LabelComponent line;
		private String lineText;
		private String noteText;
		private final FlowLayout extra;
		private final IconButton reset;
		// null = not a choice
		private ButtonComponent dropButton;
		// null = no colours in the choice
		private FlowLayout choiceSwatch;
		private DiscreteSliderComponent slider;
		private Switch toggle;
		private FlowLayout swatch;
		// null = no sound on this row
		private final AlertSound alertSound;
		private IconButton speaker;
		// kept over a refresh of the popup, null = fresh
		private KeptScroll soundScroll;
		private boolean filesInfo;
		// null = not read yet
		private List<String> soundFiles;
		// null = closed. not in extra, refresh mid drag rebuilds
		private FlowLayout pickerBox;
		private LabelComponent pickerHex;
		private ColorPickerComponent picker;
		// picker moved by us, not a drag
		private boolean syncingPicker;
		// unsaved drag colour
		private Integer pendingColor;
		private int colorAt;
		private TextBoxComponent field;
		private String lastText;
		private boolean pending;
		private int typedAt;
		private boolean wasFocused;
		// the number on a toggle row
		private TextBoxComponent sideField;
		private String sideLast;
		private boolean sidePending;
		private int sideTypedAt;
		private boolean sideWasFocused;

		Row(Setting setting) {
			this.setting = setting;
			alertSound = AlertSound.ofSetting(setting.name());
			// text sized for the indented spot, search just has room to spare
			int content = mainInner() - ROW_LEFT - ROW_RIGHT - (setting.isChild() ? INDENT : 0);
			// +2 slack, labels measure a px wider than font.width
			int controlWidth = controlWidth(setting) + 2;
			boolean beside = builtWidth > STACK_WIDTH && content - controlWidth - ROW_GAP >= MIN_TEXT;
			int textWidth = beside ? content - controlWidth - ROW_GAP : content;

			box = beside ? UIContainers.horizontalFlow(Sizing.fixed(mainInner()), Sizing.content())
					: UIContainers.verticalFlow(Sizing.fixed(mainInner()), Sizing.content());
			box.padding(Insets.of(ROW_TOP, ROW_TOP, ROW_LEFT, ROW_RIGHT));
			box.gap(beside ? 0 : 3);
			box.verticalAlignment(VerticalAlignment.CENTER);
			box.surface((graphics, c) -> {
				int left = c.x() + indent;
				graphics.fill(left, c.y(), c.x() + c.width(), c.y() + c.height(), hovered == this || hot == setting ? ROW_HOVER : ROW_FILL);
			});

			text = UIContainers.verticalFlow(Sizing.fixed(textWidth), Sizing.content());
			text.gap(1);
			nameRow = UIContainers.horizontalFlow(Sizing.content(), Sizing.fixed(12));
			nameRow.gap(3);
			nameRow.verticalAlignment(VerticalAlignment.CENTER);
			text.child(nameRow);
			line = label(lineText = "");
			line.horizontalSizing(Sizing.fixed(textWidth));
			text.child(line);
			extra = UIContainers.verticalFlow(Sizing.fixed(textWidth), Sizing.content());
			text.child(extra);
			if (setting instanceof Setting.Toggle t && t.swatch() != null) {
				pickerBox = UIContainers.verticalFlow(Sizing.fixed(textWidth), Sizing.content());
				pickerBox.gap(2);
				text.child(pickerBox);
			}
			box.child(text);
			// content sized: owo clips to a fixed parent, labels ran 1 px over and cut the box's left edge
			FlowLayout control = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
			control.gap(2);
			control.verticalAlignment(VerticalAlignment.CENTER);
			if (beside) {
				control.horizontalAlignment(HorizontalAlignment.RIGHT);
				control.margins(Insets.left(ROW_GAP));
				// search rows are wider, control stays right
				box.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
			}
			control(control);
			box.child(control);

			reset = new IconButton(Component.empty(), RESET_ICON, 8, 8, b -> apply(setting::reset));
			reset.horizontalSizing(Sizing.fixed(12));
			reset.verticalSizing(Sizing.fixed(12));
			tips.put(reset, split("§fReset to " + setting.defaultText()));
			// no pane = the row's hover says it all
			if (!pane()) tips.put(text, rowTip());
		}

		// indented under its parent or flush in search. padding, a resize didnt take
		void place(boolean indented) {
			indent = indented ? INDENT : 0;
			box.padding(Insets.of(ROW_TOP, ROW_TOP, ROW_LEFT + indent, ROW_RIGHT));
		}

		private List<FormattedCharSequence> split(String text) {
			return font.split(Component.literal(text), TIP_WIDTH);
		}

		private List<FormattedCharSequence> rowTip() {
			StringBuilder tip = new StringBuilder("§f" + setting.name() + "\n§7" + setting.description());
			if (setting instanceof Choice<?> choice) {
				tip.append("\n");
				for (Option<?> option : choice.options()) tip.append("\n §f").append(option.label()).append("§7: ").append(option.tip());
			}
			if (!(setting instanceof Action)) tip.append("\n§8Default: ").append(setting.defaultText());
			return split(tip.toString());
		}

		private void control(FlowLayout control) {
			switch (setting) {
				case Choice<?> choice -> {
					dropButton = PackButton.button(Component.literal(""), b -> dropdown.toggle(this, b, () -> dropdownList(b)));
					dropButton.horizontalSizing(Sizing.fixed(dropWidth(choice)));
					dropButton.verticalSizing(Sizing.fixed(BUTTON));
					if (colours(choice)) {
						choiceSwatch = UIContainers.horizontalFlow(Sizing.fixed(SWATCH), Sizing.fixed(SWATCH));
						choiceSwatch.cursorStyle(CursorStyle.HAND);
						choiceSwatch.margins(Insets.right(2));
						choiceSwatch.mouseDown().subscribe((event, doubleClick) -> {
							dropdown.toggle(this, dropButton, () -> dropdownList(dropButton));
							return true;
						});
						control.child(choiceSwatch);
					}
					control.child(dropButton);
				}
				case Setting.Number number when number.slider() -> {
					slider = UIComponents.discreteSlider(Sizing.fixed(SLIDER), number.min(), number.max());
					slider.verticalSizing(Sizing.fixed(BUTTON));
					slider.snap(true);
					slider.setFromDiscreteValue(number.get().applyAsDouble(settings));
					slider.message(text -> Component.literal(text + number.unit()));
					// saved once the drag ends, not every step
					slider.slideEnd().subscribe(() -> {
						double v = Math.round(slider.discreteValue() / number.step()) * number.step();
						apply(s -> number.set().apply(s, v));
					});
					tips.put(slider, split("§f" + setting.name() + "\n§8Default: " + number.defaultText()));
					control.child(slider);
				}
				case Setting.Number number -> {
					// room for the biggest value
					field = UIComponents.textBox(Sizing.fixed(fieldWidth(number)));
					field.verticalSizing(Sizing.fixed(BUTTON));
					field.setMaxLength(24);
					field.text(Setting.Number.format(number.get().applyAsDouble(settings)));
					// box cuts past max length, compare w/ what it holds
					lastText = field.getValue();
					homeFields.add(field);
					tips.put(field, split("§f" + setting.name() + "\n§8Default: " + number.defaultText()));
					control.child(field);
					LabelComponent unit = label("§f" + number.unit());
					unit.margins(Insets.left(1));
					control.child(unit);
				}
				case Setting.Toggle t -> {
					if (t.beside() != null) {
						Setting.Number number = t.beside();
						LabelComponent name = label("§7" + number.name());
						name.margins(Insets.right(2));
						control.child(name);
						sideField = UIComponents.textBox(Sizing.fixed(fieldWidth(number)));
						sideField.verticalSizing(Sizing.fixed(BUTTON));
						sideField.setMaxLength(24);
						sideField.text(Setting.Number.format(number.get().applyAsDouble(settings)));
						sideLast = sideField.getValue();
						homeFields.add(sideField);
						tips.put(sideField, split("§f" + number.name() + "\n§7" + number.description() + "\n§8Default: " + number.defaultText()));
						control.child(sideField);
						if (!number.unit().isEmpty()) {
							LabelComponent unit = label("§f" + number.unit());
							unit.margins(Insets.of(0, 0, 1, 5));
							control.child(unit);
						}
					}
					if (t.swatch() != null) {
						swatch = UIContainers.horizontalFlow(Sizing.fixed(SWATCH), Sizing.fixed(SWATCH));
						swatch.cursorStyle(CursorStyle.HAND);
						swatch.margins(Insets.right(2));
						swatch.mouseDown().subscribe((event, doubleClick) -> {
							togglePicker(t.swatch());
							return true;
						});
						control.child(swatch);
					}
					if (alertSound != null) {
						speaker = new IconButton(Component.empty(), SPEAKER_ICON, 8, 8, b -> toggleSounds());
						speaker.horizontalSizing(Sizing.fixed(BUTTON));
						speaker.verticalSizing(Sizing.fixed(BUTTON));
						control.child(speaker);
					}
					if (t.panel() != null) {
						ButtonComponent edit = PackButton.sized(EDIT, EDIT_PAD, b -> openPanel(t.panel()));
						edit.margins(Insets.right(2));
						control.child(edit);
					}
					if (t.pick() != null) {
						dropButton = PackButton.button(Component.literal(""), b -> dropdown.toggle(this, b, () -> dropdownList(b)));
						dropButton.horizontalSizing(Sizing.fixed(dropWidth(t.pick())));
						dropButton.verticalSizing(Sizing.fixed(BUTTON));
						dropButton.margins(Insets.right(2));
						tips.put(dropButton, split("§f" + t.pick().name() + "\n§8Default: " + t.pick().defaultText()));
						control.child(dropButton);
					}
					toggle = new Switch(t.get().test(settings), true, on -> apply(s -> t.set().apply(s, on)));
					tips.put(toggle, split("§f" + setting.name() + "\n§8Default: " + (t.get().test(Settings.DEFAULTS) ? "On" : "Off")));
					control.child(toggle);
				}
				case Action action -> {
					ButtonComponent button;
					if (actionPad(action) == EDIT_PAD) button = PackButton.sized(action.button(), EDIT_PAD, b -> runAction(action, this));
					else {
						button = PackButton.button(Component.literal(action.button()), b -> runAction(action, this));
						button.horizontalSizing(Sizing.fixed(font.width(action.button()) + actionPad(action)));
						button.verticalSizing(Sizing.fixed(BUTTON));
					}
					control.child(button);
				}
			}
		}

		// under its button, above if no room. right edges line up
		FlowLayout dropdownList(ButtonComponent anchor) {
			Choice<?> choice = setting instanceof Setting.Toggle t ? t.pick() : (Choice<?>) setting;
			FlowLayout items = UIContainers.verticalFlow(Sizing.content(), Sizing.content());
			listTips.clear();
			int listWidth = Dropdown.width(anchor.width(), font, choice.options().stream().map(o -> o.label() + Dropdown.DEFAULT_TAG).toList())
					+ (colours(choice) ? LIST_SWATCH + 4 : 0);
			fillList(items, choice, listWidth);
			return Dropdown.under(items, choice.options().size(), listWidth, Dropdown.Anchor.of(anchor), height, PADDING);
		}

		private <T> void fillList(FlowLayout items, Choice<T> choice, int listWidth) {
			T value = choice.get().apply(settings);
			for (Option<T> option : choice.options()) {
				boolean picked = option.value().equals(value);
				String text = Dropdown.itemText(option.label(), picked, choice.isDefault(option));
				FlowLayout item = Dropdown.item(Sizing.fixed(listWidth), Dropdown.ITEM, text, () -> {
					dropdown.close();
					if (!picked) apply(s -> choice.set().apply(s, option.value()));
				});
				if (option.rgb() != null) {
					FlowLayout square = UIContainers.horizontalFlow(Sizing.fixed(LIST_SWATCH), Sizing.fixed(LIST_SWATCH));
					square.surface(Surface.flat(0xFF000000 | option.rgb()).and(Surface.outline(0xFF000000)));
					square.margins(Insets.right(4));
					item.child(0, square);
				}
				// pane lists them all already
				if (!pane()) listTips.put(item, split("§f" + option.label() + "\n§7" + option.tip()));
				items.child(item);
			}
		}

		private void toggleSounds() {
			soundScroll = null;
			filesInfo = false;
			dropdown.toggle(this, speaker, this::soundPopup);
			if (!dropdown.isOpen(this)) return;
			Minecraft client = Minecraft.getInstance();
			Path folder = LiveSounds.folder(client);
			// read off the render thread on every open, files dropped in since show up
			CompletableFuture.supplyAsync(() -> SoundFiles.list(folder), Util.nonCriticalIoPool()).thenAcceptAsync(files -> {
				if (files.equals(soundFiles)) return;
				soundFiles = files;
				if (dropdown.isOpen(this)) dropdown.refresh();
			}, client);
		}

		// under the speaker like the choice lists, scrolls when the screen is short
		private UIComponent soundPopup() {
			listTips.clear();
			String picked = settings.sounds().pick(alertSound);
			String fallback = alertSound.fallback().id();
			FlowLayout body = UIContainers.verticalFlow(Sizing.fixed(SOUND_INNER), Sizing.content());
			int needed = 0;
			// two columns, one ran past the screen at scale 2
			List<String[]> sounds = new ArrayList<>();
			sounds.add(new String[]{"None", SoundPick.NONE});
			for (BuiltInSound sound : BuiltInSound.values()) sounds.add(new String[]{sound.label(), sound.id()});
			int perColumn = (sounds.size() + 1) / 2;
			FlowLayout columns = UIContainers.horizontalFlow(Sizing.fixed(SOUND_INNER), Sizing.content());
			for (int c = 0; c < 2; c++) {
				FlowLayout column = UIContainers.verticalFlow(Sizing.fixed(SOUND_INNER / 2), Sizing.content());
				for (String[] sound : sounds.subList(c * perColumn, Math.min(sounds.size(), (c + 1) * perColumn))) {
					column.child(soundItem(sound[0], sound[1], picked, fallback, SOUND_INNER / 2));
				}
				columns.child(column);
			}
			body.child(columns);
			needed += perColumn * Dropdown.ITEM;
			FlowLayout line = UIContainers.horizontalFlow(Sizing.fixed(SOUND_INNER), Sizing.fixed(1));
			line.surface(Surface.flat(0x50FFFFFF));
			line.margins(Insets.vertical(3));
			body.child(line);
			needed += 7;
			FlowLayout files = UIContainers.horizontalFlow(Sizing.content(), Sizing.fixed(10));
			files.gap(4);
			files.verticalAlignment(VerticalAlignment.CENTER);
			files.child(label("§7Your files" + (soundFiles == null ? " §8..." : soundFiles.isEmpty() ? " §8none" : "")));
			files.child(Info.icon(filesInfo, () -> {
				filesInfo = !filesInfo;
				dropdown.refresh();
			}).holder);
			body.child(files);
			needed += 10;
			if (filesInfo) needed += popupText(body, "§7Your own .ogg files go in the sounds folder. Alerts also follow Minecraft's UI volume.", 1);
			for (String name : soundFiles == null ? List.<String>of() : soundFiles) body.child(soundItem(name, SoundPick.FILE + name, picked, fallback, SOUND_INNER));
			needed += (soundFiles == null ? 0 : soundFiles.size()) * Dropdown.ITEM;
			ButtonComponent open = PackButton.button(Component.literal("Open sounds folder"), b -> openSoundsFolder());
			open.horizontalSizing(Sizing.fixed(SOUND_INNER));
			open.verticalSizing(Sizing.fixed(BUTTON));
			open.margins(Insets.top(4));
			body.child(open);
			DiscreteSliderComponent volume = UIComponents.discreteSlider(Sizing.fixed(SOUND_INNER), 0, 100);
			volume.verticalSizing(Sizing.fixed(BUTTON));
			volume.setFromDiscreteValue(settings.sounds().volume(alertSound));
			volume.message(text -> Component.literal("Volume: " + text + "%"));
			// saved + heard once the drag ends, not every step
			volume.slideEnd().subscribe(() -> {
				int v = (int) Math.round(volume.discreteValue());
				apply(s -> s.withSounds(s.sounds().withVolume(alertSound, v)));
				Surveyor.SOUNDS.play(Minecraft.getInstance(), alertSound);
			});
			volume.margins(Insets.top(2));
			body.child(volume);
			needed += BUTTON * 2 + 6;

			FlowLayout head = UIContainers.horizontalFlow(Sizing.fixed(SOUND_INNER), Sizing.fixed(12));
			head.verticalAlignment(VerticalAlignment.CENTER);
			head.child(label("§f" + setting.name()));
			head.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
			LabelComponent x = label("§7x");
			x.margins(Insets.horizontal(3));
			ScreenParts.clickable(x, "close sound panel", dropdown::close);
			head.child(x);

			// panel = 4 padding + head 12 + gap 2
			int extra = 8 + 14;
			Dropdown.Anchor anchor = Dropdown.Anchor.of(speaker);
			int below = height - PADDING - (anchor.y() + anchor.height() + 2);
			int above = anchor.y() - 2 - PADDING;
			// below, else above, else the roomier side scrolled
			boolean up = needed + extra > below && (needed + extra <= above || above > below);
			int bodyHeight = Math.max(40, Math.min(needed, (up ? above : below) - extra));
			UIComponent shown = body;
			int panelWidth = SOUND_INNER + 8;
			if (bodyHeight < needed) {
				double keep = soundScroll == null ? 0 : soundScroll.offset();
				soundScroll = new KeptScroll(Sizing.fixed(SOUND_INNER + KeptScroll.GUTTER), Sizing.fixed(bodyHeight), body);
				soundScroll.offset(keep);
				shown = soundScroll;
				panelWidth += KeptScroll.GUTTER;
			} else soundScroll = null;
			FlowLayout panel = UIContainers.verticalFlow(Sizing.content(), Sizing.content());
			panel.surface(SOUND_POPUP);
			panel.padding(Insets.of(4));
			panel.gap(2);
			panel.child(head);
			panel.child(shown);
			int shownHeight = Math.min(needed, bodyHeight) + extra;
			int top = up ? anchor.y() - 2 - shownHeight : anchor.y() + anchor.height() + 2;
			int left = Math.max(PADDING, anchor.x() + anchor.width() - panelWidth);
			panel.positioning(Positioning.absolute(left - PADDING, top - PADDING));
			return panel;
		}

		// wraps in the popup, returns its height
		private int popupText(FlowLayout body, String text, int top) {
			LabelComponent label = label(text);
			label.horizontalSizing(Sizing.fixed(SOUND_INNER));
			label.margins(Insets.of(top, 1, 0, 0));
			body.child(label);
			return font.split(Component.literal(text), SOUND_INNER).size() * font.lineHeight + top + 1;
		}

		// click picks + plays it, so picking is trying
		private FlowLayout soundItem(String label, String id, String picked, String fallback, int width) {
			String text = Dropdown.itemText(label, id.equals(picked), id.equals(fallback));
			return Dropdown.item(Sizing.fixed(width), Dropdown.ITEM, text, () -> {
				apply(s -> s.withSounds(s.sounds().with(alertSound, id)));
				Surveyor.SOUNDS.play(Minecraft.getInstance(), alertSound);
				dropdown.refresh();
			});
		}

		private void openSoundsFolder() {
			Path folder = LiveSounds.folder(Minecraft.getInstance());
			Util.nonCriticalIoPool().execute(() -> {
				try {
					Files.createDirectories(folder);
					Util.getPlatform().openPath(folder);
				} catch (IOException e) {
					Surveyor.EVENT_LOG.add(System.currentTimeMillis(), EventLog.Kind.ERROR, "Could not open the sounds folder: " + e.getMessage());
				}
			});
		}

		private void togglePicker(Setting.Swatch of) {
			if (!pickerBox.children().isEmpty()) {
				flushColor();
				pickerBox.clearChildren();
				picker = null;
				return;
			}
			picker = new ColorPickerComponent();
			picker.horizontalSizing(Sizing.fixed(Math.min(PICKER_WIDTH, pickerBox.width() > 0 ? pickerBox.width() : PICKER_WIDTH)));
			picker.verticalSizing(Sizing.fixed(PICKER_HEIGHT));
			picker.showAlpha(false);
			picker.selectedColor(Color.ofRgb(of.get().applyAsInt(settings)));
			picker.onChanged().subscribe(color -> {
				if (syncingPicker) return;
				pendingColor = color.rgb();
				colorAt = ticks;
				paintSwatch(pendingColor);
			});
			pickerHex = label("§7" + of.name() + " §f" + Format.hex(of.get().applyAsInt(settings)));
			pickerBox.child(picker);
			pickerBox.child(pickerHex);
		}

		private void paintSwatch(int rgb) {
			swatch.surface(Surface.flat(0xFF000000 | rgb).and(Surface.outline(0xFF000000)));
			Setting.Swatch of = ((Setting.Toggle) setting).swatch();
			tips.put(swatch, split("§f" + of.name() + " §7" + Format.hex(rgb) + "\n§7Click to pick\n§8Default: "
					+ Format.hex(of.get().applyAsInt(Settings.DEFAULTS))));
			if (pickerHex != null) pickerHex.text(Component.literal("§7" + of.name() + " §f" + Format.hex(rgb)));
		}

		private void flushColor() {
			if (pendingColor == null || !(setting instanceof Setting.Toggle t)) return;
			int rgb = pendingColor;
			pendingColor = null;
			apply(s -> t.swatch().set().apply(s, rgb));
		}

		// copied and the like, till the page is rebuilt
		void note(String text) {
			noteText = text;
			refresh();
		}

		// polled bc caxton cancels onValueChange
		void poll() {
			if (pendingColor != null && ticks - colorAt >= TYPE_DELAY) flushColor();
			pollSide();
			if (!(setting instanceof Setting.Number) || field == null) return;
			boolean focused = field.isFocused();
			if (!field.getValue().equals(lastText)) {
				lastText = field.getValue();
				pending = true;
				typedAt = ticks;
				refresh();
			}
			if (pending && (!focused || ticks - typedAt >= TYPE_DELAY)) flush();
			// bad text, saved value back
			else if (wasFocused && !focused) refresh();
			wasFocused = focused;
		}

		private void pollSide() {
			if (sideField == null) return;
			boolean focused = sideField.isFocused();
			if (!sideField.getValue().equals(sideLast)) {
				sideLast = sideField.getValue();
				sidePending = true;
				sideTypedAt = ticks;
				refresh();
			}
			if (sidePending && (!focused || ticks - sideTypedAt >= TYPE_DELAY)) flushSide();
			// bad text, saved value back
			else if (sideWasFocused && !focused) refresh();
			sideWasFocused = focused;
		}

		private void flushSide() {
			if (!sidePending || sideField == null || !(setting instanceof Setting.Toggle t) || t.beside() == null) return;
			sidePending = false;
			Setting.Number number = t.beside();
			Double value = number.parse(sideField.getValue());
			if (value == null || !apply(s -> number.set().apply(s, value))) refresh();
		}

		void flush() {
			flushColor();
			flushSide();
			if (!pending || field == null || !(setting instanceof Setting.Number number)) return;
			pending = false;
			Double value = number.parse(field.getValue());
			if (value == null || !apply(s -> number.set().apply(s, value))) refresh();
		}

		void refresh() {
			String unused = setting.unused(settings);
			boolean changed = !setting.isDefault(settings);
			nameRow.clearChildren();
			nameRow.child(label((unused == null ? "§f" : "§8") + setting.name()));
			if (changed) nameRow.child(reset);
			// why it's unused is in the side panel
			String text = noteText != null ? noteText : (unused != null ? "§8" : "§7") + setting.line(settings);
			// .text() relayouts, only on a real change
			if (!text.equals(lineText)) line.text(Component.literal(lineText = text));
			extra.clearChildren();
			// not used = looks and acts off
			boolean active = unused == null;
			switch (setting) {
				case Choice<?> choice -> {
					refreshChoice(choice);
					dropButton.active(active);
				}
				case Setting.Number number when number.slider() -> {
					slider.active(active);
					double value = number.get().applyAsDouble(settings);
					// reset or hand edit
					if (Math.abs(slider.discreteValue() - value) > 1e-9) slider.setFromDiscreteValue(value);
				}
				case Setting.Number number -> {
					field.setEditable(active);
					double value = number.get().applyAsDouble(settings);
					Double typed = number.parse(field.getValue());
					// reset or hand edit, never while typing
					if (!field.isFocused() && (typed == null || typed != value)) {
						field.setValue(Setting.Number.format(value));
						lastText = field.getValue();
						pending = false;
						typed = value;
					}
					if (typed == null) {
						LabelComponent error = label("§cNot a number from " + Setting.Number.format(number.min()) + " to "
								+ Setting.Number.format(number.max()) + ", still using " + Setting.Number.format(value) + number.unit());
						error.horizontalSizing(Sizing.fill(100));
						extra.child(error);
					}
				}
				case Setting.Toggle t -> {
					toggle.on(t.get().test(settings));
					toggle.active(active);
					if (sideField != null) refreshSide(t.beside(), active);
					if (t.pick() != null) {
						refreshChoice(t.pick());
						dropButton.active(active && t.get().test(settings));
					}
					if (speaker != null) {
						SoundPick pick = SoundPick.parse(settings.sounds().pick(alertSound));
						boolean silent = pick instanceof SoundPick.Silent || settings.sounds().volume(alertSound) == 0;
						speaker.icon(silent ? SPEAKER_OFF_ICON : SPEAKER_ICON);
						speaker.active(active && t.get().test(settings));
						String name = pick == null ? alertSound.fallback().label() : SoundPick.label(pick);
						tips.put(speaker, split("§fSound: " + name + (silent ? "" : ", " + settings.sounds().volume(alertSound) + "%")));
						if (!t.get().test(settings) && dropdown.isOpen(this)) dropdown.close();
					}
					if (swatch != null && pendingColor == null) {
						int rgb = t.swatch().get().applyAsInt(settings);
						paintSwatch(rgb);
						// reset or hand edit while its open
						if (picker != null && picker.selectedColor().rgb() != rgb) {
							syncingPicker = true;
							try {
								picker.selectedColor(Color.ofRgb(rgb));
							} finally {
								syncingPicker = false;
							}
						}
					}
				}
				case Action action -> {
				}
			}
		}

		private void refreshSide(Setting.Number number, boolean active) {
			sideField.setEditable(active);
			double value = number.get().applyAsDouble(settings);
			Double typed = number.parse(sideField.getValue());
			// reset or hand edit, never while typing
			if (!sideField.isFocused() && (typed == null || typed != value)) {
				sideField.setValue(Setting.Number.format(value));
				sideLast = sideField.getValue();
				sidePending = false;
				typed = value;
			}
			if (typed == null) {
				LabelComponent error = label("§cNot a number from " + Setting.Number.format(number.min()) + " to "
						+ Setting.Number.format(number.max()) + ", still using " + Setting.Number.format(value));
				error.horizontalSizing(Sizing.fill(100));
				extra.child(error);
			}
		}

		private <T> void refreshChoice(Choice<T> choice) {
			T value = choice.get().apply(settings);
			String label = choice.options().stream().filter(o -> o.value().equals(value)).map(Option::label).findFirst().orElse(String.valueOf(value));
			String message = "§f" + label + Dropdown.ARROW;
			if (!message.equals(dropButton.getMessage().getString())) dropButton.setMessage(Component.literal(message));
			if (choiceSwatch != null) {
				Integer rgb = choice.options().stream().filter(o -> o.value().equals(value)).map(Option::rgb).findFirst().orElse(null);
				choiceSwatch.surface(rgb == null ? Surface.BLANK : Surface.flat(0xFF000000 | rgb).and(Surface.outline(0xFF000000)));
			}
		}
	}
}
