package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.calc.GameData;
import dev.skysurveyor.calc.GuideText;
import dev.skysurveyor.calc.LiveGuide;
import dev.skysurveyor.calc.Mark;
import dev.skysurveyor.calc.MathSheet;
import dev.skysurveyor.calc.MathSheet.Part;
import dev.skysurveyor.calc.ShaftModel;
import dev.skysurveyor.calc.Verdict;
import dev.skysurveyor.calc.YourNumbers;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftId;
import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.money.CoinBreakdown;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.settings.MoneySettings;
import dev.skysurveyor.util.Guard;

import static dev.skysurveyor.screen.ScreenParts.PANEL;
import static dev.skysurveyor.screen.ScreenParts.clickable;
import static dev.skysurveyor.screen.ScreenParts.label;
import static dev.skysurveyor.screen.ScreenParts.tip;

// every sum behind a calculator cell (calculator-design.md "Math screen", mockups/calculator-math-v2.html)
public final class MathScreen extends BaseOwoScreen<FlowLayout> implements ModScreen {
	// display choices, not game numbers
	private static final int PADDING = 8;
	private static final int SMALL = 14;
	private static final int INDEX_MIN = 132;
	private static final int INDEX_MAX = 180;
	private static final int LINE = 12;
	private static final int GAP = 6;
	private static final int RESULT_MIN = 52;
	private static final int FORMULA_MIN = 40;
	private static final int GEM_NAME = 56;
	// narrower = no section list (scale 3), no formula column (scale 4)
	private static final int INDEX_FROM = 800;
	private static final int FORMULA_FROM = 560;
	private static final int RULE = 0x1CFFFFFF;
	private static final int CHIP_EDGE = 0x30FFFFFF;
	private static final int LIVE_TICKS = 40;
	private static final int PICKED = 0x14FFFFFF;

	private final Screen parent;
	// null = the first row, picked on build
	private MathSheet.Pick pick;
	private String current = "gain";
	private int shown = -1;
	private FlowLayout root;
	private KeptScroll scroll;
	private FlowLayout column;
	// null = no section list (narrow)
	private FlowLayout indexList;
	// what the sections were built w/, for a live swap
	private int inner;
	private int builtWidth;
	private int builtHeight;
	private boolean formula;
	private LabelComponent copied;
	// till another cell is picked, rebuilds keep it
	private boolean copyShown;
	private MathSheet.Sheet sheet;
	// in a shaft of the picked gem
	private boolean live;
	private int ticks;
	private final Map<String, UIComponent> sections = new HashMap<>();
	private final Map<String, IndexItem> indexItems = new HashMap<>();

	private record IndexItem(FlowLayout row, LabelComponent title, String text) {
	}

	public MathScreen(Screen parent, MathSheet.Pick pick) {
		super(Component.literal("Surveyor Calculator math"));
		this.parent = parent;
		this.pick = pick;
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

	// built off thread, a newer guide redraws
	@Override
	public void tick() {
		super.tick();
		Guard.run("math screen tick", () -> {
			Surveyor.GUIDE.refresh();
			// in a shaft the freeze clock + mining left move, entering or leaving one redraws
			boolean inPick = pick != null && pick.code().equals(shaftGem(Surveyor.TRACKER.currentShaft(), Surveyor.GUIDE.cachedGuide()));
			if (root == null) return;
			if (Surveyor.GUIDE.version() != shown || inPick != live) rebuild();
			else if (live && ++ticks % LIVE_TICKS == 0) refreshLive(moment(Surveyor.TRACKER.currentShaft()));
		});
	}

	@Override
	protected void build(FlowLayout root) {
		this.root = root;
		root.surface(Surface.VANILLA_TRANSLUCENT);
		root.padding(Insets.of(PADDING));
		root.gap(4);
		fill();
	}

	// owo calls build() once, a resize or f11 fills again
	@Override
	protected void init() {
		super.init();
		if (root != null && (width != builtWidth || height != builtHeight)) rebuild();
	}

	private void rebuild() {
		Double offset = scroll == null ? null : scroll.offset();
		fill();
		if (offset != null && scroll != null) scroll.offset(offset);
	}

	private void fill() {
		builtWidth = width;
		builtHeight = height;
		shown = Surveyor.GUIDE.version();
		root.clearChildren();
		sections.clear();
		indexItems.clear();
		scroll = null;
		indexList = null;
		ShaftModel.Guide guide = Surveyor.GUIDE.cachedGuide();
		YourNumbers numbers = Surveyor.GUIDE.cachedNumbers();
		sheet = null;
		if (guide != null && numbers != null) {
			Shaft shaft = Surveyor.TRACKER.currentShaft();
			String gem = shaftGem(shaft, guide);
			if (pick == null) pick = gem != null ? livePick(guide, shaft) : MathSheet.first(guide);
			MathSheet.Moment moment = pick.code().equals(gem) ? moment(shaft) : null;
			live = moment != null;
			sheet = MathSheet.build(guide, numbers, GameData.defaults(), ShaftNames.defaults(), pick, prices(), moment, Surveyor.GUIDE.cachedColdPace(), scope());
			if (sheet != null) pick = sheet.pick();
		}
		root.child(bar(guide));
		if (sheet == null) {
			String text = numbers == null ? "§7Working out your numbers" : "§7Waiting for Bazaar prices";
			FlowLayout wait = UIContainers.verticalFlow(Sizing.fill(100), Sizing.expand());
			wait.surface(PANEL);
			wait.padding(Insets.of(6));
			wait.child(label(text));
			root.child(wait);
			root.child(footer());
			return;
		}
		FlowLayout body = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.expand());
		body.gap(4);
		boolean index = width >= INDEX_FROM;
		if (index) {
			indexList = index();
			body.child(indexList);
		}
		column = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		column.gap(9);
		inner = width - 2 * PADDING - (index ? indexWidth(sheet) + 4 : 0) - 2 * 6 - KeptScroll.GUTTER - 2;
		formula = width >= FORMULA_FROM;
		for (MathSheet.Section section : sheet.sections()) {
			UIComponent box = section(section, inner, formula);
			sections.put(section.id(), box);
			column.child(box);
		}
		scroll = new KeptScroll(Sizing.expand(), Sizing.fill(100), column);
		scroll.surface(PANEL);
		scroll.padding(Insets.of(4, 6, 6, 6 - KeptScroll.GUTTER));
		column.padding(Insets.right(KeptScroll.GUTTER));
		body.child(scroll);
		root.child(body);
		root.child(footer());
	}

	// in a shaft only section 10 moves: swap it + its list entry in place, the rest stays
	private void refreshLive(MathSheet.Moment moment) {
		ShaftModel.Guide guide = Surveyor.GUIDE.cachedGuide();
		YourNumbers numbers = Surveyor.GUIDE.cachedNumbers();
		MathSheet.Sheet next = sheet == null || guide == null || numbers == null ? null
				: MathSheet.withLive(sheet, guide, numbers, GameData.defaults(), ShaftNames.defaults(), prices(), moment, Surveyor.GUIDE.cachedColdPace(), scope());
		MathSheet.Section section = next == null ? null : next.section("live");
		UIComponent old = sections.get("live");
		IndexItem item = indexItems.get("live");
		// a wider result widens the list, all moves then
		if (section == null || old == null || indexList != null && (item == null || indexWidth(next) != indexWidth(sheet))) {
			rebuild();
			return;
		}
		sheet = next;
		UIComponent box = section(section, inner, formula);
		swap(column, old, box);
		sections.put(section.id(), box);
		if (item != null) swap(indexList, item.row(), indexItem(section));
	}

	private static void swap(FlowLayout parent, UIComponent old, UIComponent now) {
		int at = parent.children().indexOf(old);
		parent.removeChild(old);
		parent.child(at, now);
	}

	private static MathSheet.Scope scope() {
		return new MathSheet.Scope(LiveGuide.range().displayName(), Surveyor.SETTINGS.get().calculator().minedShafts().count());
	}

	// gem of the shaft u are in, null = none or not in the guide
	private static String shaftGem(Shaft shaft, ShaftModel.Guide guide) {
		ShaftId id = shaft == null ? null : shaft.id();
		return id == null || id.type() == null || guide == null || guide.row(id.type()) == null ? null : id.type();
	}

	// opened from the chip in a shaft: that shaft
	private static MathSheet.Pick livePick(ShaftModel.Guide guide, Shaft shaft) {
		String type = shaft.id().type();
		List<GameData.Layout> layouts = MathSheet.layouts(guide, GameData.defaults(), type);
		int layout = 0;
		for (int i = 0; i < layouts.size(); i++) {
			if (layouts.get(i).variant().equals(shaft.id().variant())) layout = i;
		}
		return new MathSheet.Pick(type, layout, Verdict.lapis(shaft.corpses()));
	}

	private static MathSheet.Moment moment(Shaft shaft) {
		long now = System.currentTimeMillis();
		List<String> keys = new ArrayList<>();
		Map<String, JournalStats.CorpseCount> counts = CorpseCounts.of(shaft);
		for (CorpseType type : CorpseType.KEY_LOOT) {
			JournalStats.CorpseCount count = counts.get(type.label());
			if (count != null && count.looted() < count.total()) keys.add(type.label());
		}
		return new MathSheet.Moment(shaft.id(), List.copyOf(shaft.corpses()), now - shaft.enteredAt(), List.copyOf(shaft.coldSteps()),
				shaft.campfiresPlaced().size(), keys, Surveyor.JOURNAL.efficiency(now) != null);
	}

	private static MathSheet.Prices prices() {
		MoneySettings settings = Surveyor.MONEY.settings();
		return new MathSheet.Prices(settings.gemTierUsed() == MoneySettings.GemTier.FINE ? "Fine" : "Flawless", CoinBreakdown.sellName(settings, ShaftValue.Part.MINED));
	}

	// ---- top bar ----
	private FlowLayout bar(ShaftModel.Guide guide) {
		FlowLayout bar = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		bar.surface(PANEL);
		bar.padding(Insets.of(4));
		bar.gap(4);
		bar.verticalAlignment(VerticalAlignment.CENTER);
		boolean words = width >= FORMULA_FROM;
		// narrow: shorter title, then none, so Close stays on screen
		int room = width - 2 * PADDING - 8 - controlsWidth(guide, words);
		String full = "§fSurveyor §bCalculator math";
		// calculator tab's emerald before it, like settings' command block
		int icon = ItemSprite.SIZE + 3;
		String text = font.width(full) + icon + 8 + 4 <= room ? full : font.width("§bMath") + icon + 8 + 4 <= room ? "§bMath" : null;
		if (text != null) {
			FlowLayout title = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
			title.gap(3);
			title.verticalAlignment(VerticalAlignment.CENTER);
			title.margins(Insets.of(0, 0, 2, 6));
			title.child(ItemSprite.EMERALD.component());
			title.child(label(text));
			bar.child(title);
		}
		if (sheet != null && guide != null) {
			bar.child(small("◀", b -> Guard.run("math gem", () -> stepGem(guide, -1))));
			FlowLayout gem = UIContainers.horizontalFlow(Sizing.fixed(Math.max(GEM_NAME, font.width(gemName(guide)) + 4)), Sizing.content());
			gem.horizontalAlignment(HorizontalAlignment.CENTER);
			gem.child(label(ShaftNames.defaults().colorCode(sheet.pick().code()) + gemName(guide)));
			bar.child(gem);
			bar.child(small("▶", b -> Guard.run("math gem", () -> stepGem(guide, 1))));
			if (sheet.layouts().size() > 1) {
				bar.child(spacer());
				if (words) bar.child(label("§7Layout"));
				for (int i = 0; i < sheet.layouts().size(); i++) {
					int index = i;
					bar.child(chip(sheet.layouts().get(i), i == pick.layout(), List.of("§fLayout " + sheet.layouts().get(i), "§7Work this layout out below"),
							() -> repick(new MathSheet.Pick(pick.code(), index, pick.lapis()))));
				}
			}
			bar.child(spacer());
			if (words) bar.child(label("§7Lapis"));
			for (int k = 0; k <= ShaftModel.MAX_LAPIS; k++) {
				int count = k;
				bar.child(chip(String.valueOf(k), k == pick.lapis(), List.of("§f" + GuideText.lapis(k), "§7Lapis corpses looted in the shaft"),
						() -> repick(new MathSheet.Pick(pick.code(), pick.layout(), count))));
			}
		}
		bar.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.content()));
		copied = label(copyShown ? "§aCopied" : "");
		bar.child(copied);
		if (sheet != null) {
			bar.child(button("Copy", b -> Guard.run("math copy", () -> {
				minecraft.keyboardHandler.setClipboard(sheet.plain());
				copyShown = true;
				copied.text(Component.literal("§aCopied"));
			})));
		}
		bar.child(button("Done", b -> onClose()));
		return bar;
	}

	// all of the bar but the title, gaps in
	private int controlsWidth(ShaftModel.Guide guide, boolean words) {
		int w = 2 * (font.width("Copy") + 20 + 4) + font.width("Copied") + 4;
		if (sheet == null || guide == null) return w;
		w += 2 * (font.width("◀") + 10 + 4) + Math.max(GEM_NAME, font.width(gemName(guide)) + 4) + 4;
		if (sheet.layouts().size() > 1) {
			w += 8 + (words ? font.width("Layout") + 4 : 0);
			for (String layout : sheet.layouts()) w += font.width(layout) + 8 + 4;
		}
		w += 8 + (words ? font.width("Lapis") + 4 : 0) + (ShaftModel.MAX_LAPIS + 1) * (font.width("0") + 8 + 4);
		return w;
	}

	// widest item, title + result
	private int indexWidth(MathSheet.Sheet of) {
		int widest = 0;
		for (MathSheet.Section section : of.sections()) {
			widest = Math.max(widest, font.width(section.number() + " " + section.title()) + font.width(section.result().text()) + 4 + 3 * 4 + 2 * 3);
		}
		return Math.clamp(widest + 8, INDEX_MIN, INDEX_MAX);
	}

	private String gemName(ShaftModel.Guide guide) {
		ShaftModel.Row row = guide.row(sheet.pick().code());
		return row == null ? sheet.pick().code() : row.gem().name();
	}

	private void stepGem(ShaftModel.Guide guide, int step) {
		List<ShaftModel.Row> rows = guide.rows();
		int at = 0;
		for (int i = 0; i < rows.size(); i++) {
			if (rows.get(i).gem().code().equals(pick.code())) at = i;
		}
		int next = Math.floorMod(at + step, rows.size());
		repick(new MathSheet.Pick(rows.get(next).gem().code(), 0, pick.lapis()));
	}

	private void repick(MathSheet.Pick next) {
		pick = next;
		copyShown = false;
		rebuild();
	}

	private static UIComponent spacer() {
		return UIContainers.horizontalFlow(Sizing.fixed(4), Sizing.fixed(1));
	}

	private static FlowLayout chip(String text, boolean on, List<String> tip, Runnable click) {
		// same look as the range bar (review 12-03)
		return RangeBar.chip(text, on, tip, () -> Guard.run("math chip", click));
	}

	private static ButtonComponent button(String text, Consumer<ButtonComponent> onPress) {
		return PackButton.sized(text, 20, onPress);
	}

	private ButtonComponent small(String text, Consumer<ButtonComponent> onPress) {
		ButtonComponent button = PackButton.button(Component.literal(text), onPress);
		button.horizontalSizing(Sizing.fixed(font.width(text) + 10));
		button.verticalSizing(Sizing.fixed(SMALL));
		return button;
	}

	// ---- section list ----
	private FlowLayout index() {
		FlowLayout list = UIContainers.verticalFlow(Sizing.fixed(indexWidth(sheet)), Sizing.fill(100));
		list.surface(PANEL);
		list.padding(Insets.of(4));
		list.gap(1);
		LabelComponent heading = label(sheet.heading());
		heading.margins(Insets.of(0, 3, 3, 3));
		list.child(heading);
		list.child(rule());
		for (MathSheet.Section section : sheet.sections()) list.child(indexItem(section));
		return list;
	}

	private FlowLayout indexItem(MathSheet.Section section) {
		boolean on = section.id().equals(current);
		FlowLayout item = new HoverFlow(Sizing.fill(100), Sizing.fixed(13), HoverFlow.ROW);
		item.verticalAlignment(VerticalAlignment.CENTER);
		item.padding(Insets.horizontal(3));
		item.gap(4);
		if (on) item.surface(Surface.flat(PICKED));
		item.child(label("§8" + section.number()));
		LabelComponent title = label((on ? "§e" : "§f") + section.title());
		item.child(title);
		indexItems.put(section.id(), new IndexItem(item, title, section.title()));
		item.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		item.child(label(colourOr(section.result().text(), "§f")));
		item.mouseDown().subscribe((event, doubleClick) -> {
			if (event.button() != 0) return false;
			Guard.run("math jump", () -> jump(section.id()));
			return true;
		});
		return item;
	}

	// restyles the list in place, the sheet stays
	private void jump(String id) {
		pickIndex(current, false);
		current = id;
		pickIndex(id, true);
		UIComponent target = sections.get(id);
		if (target != null && column != null && scroll != null) scroll.scrollToChild(target.y() - column.y());
	}

	private void pickIndex(String id, boolean on) {
		IndexItem item = indexItems.get(id);
		if (item == null) return;
		item.row().surface(on ? Surface.flat(PICKED) : Surface.BLANK);
		item.title().text(Component.literal((on ? "§e" : "§f") + item.text()));
	}

	private static UIComponent rule() {
		FlowLayout line = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(1));
		line.surface(Surface.flat(RULE));
		line.margins(Insets.vertical(2));
		return line;
	}

	// ---- sections ----
	private FlowLayout section(MathSheet.Section section, int inner, boolean formulaColumn) {
		FlowLayout box = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		FlowLayout head = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(LINE));
		head.verticalAlignment(VerticalAlignment.CENTER);
		head.gap(4);
		head.child(label("§8" + section.number()));
		head.child(label("§f" + section.title()));
		if (formulaColumn && !section.what().isEmpty()) head.child(label("§7" + section.what()));
		head.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		head.child(label(colourOr(section.result().text(), "§f")));
		box.child(head);
		box.child(rule());
		// columns per section, like a grid
		int nameWidth = 0;
		int formulaWidth = 0;
		int numbersWidth = 0;
		int resultWidth = RESULT_MIN;
		for (MathSheet.Line line : section.lines()) {
			if (!(line instanceof MathSheet.Sum sum)) continue;
			nameWidth = Math.max(nameWidth, font.width(sum.name().text()));
			if (!sum.formula().isEmpty()) formulaWidth = Math.max(formulaWidth, font.width("= " + sum.formula()));
			numbersWidth = Math.max(numbersWidth, partsWidth(sum.numbers()) + (sum.numbers().isEmpty() ? 0 : font.width("= ")));
			if (!ScreenParts.strip(sum.result().text()).isEmpty()) {
				resultWidth = Math.max(resultWidth, font.width("= " + sum.result().text()) + (sum.result().mark() != null ? 8 : 0));
			}
		}
		int free = inner - nameWidth - resultWidth - numbersWidth - 3 * GAP;
		int formula = formulaColumn ? Math.min(formulaWidth, free) : 0;
		if (formula < FORMULA_MIN) formula = 0;
		int numbers = inner - nameWidth - resultWidth - (formula > 0 ? formula + 3 * GAP : 2 * GAP);
		for (MathSheet.Line line : section.lines()) {
			switch (line) {
				case MathSheet.Sum sum -> box.child(sumRow(sum, nameWidth, formula, numbers, resultWidth));
				case MathSheet.Say say -> box.child(sayRow(say.parts(), inner));
				case MathSheet.Walk walk -> box.child(walkTable(walk));
				case MathSheet.Sub sub -> {
					LabelComponent label = label("§e" + sub.text());
					label.margins(Insets.of(4, 1, 0, 0));
					box.child(label);
				}
			}
		}
		return box;
	}

	private FlowLayout sumRow(MathSheet.Sum sum, int nameWidth, int formulaWidth, int numbersWidth, int resultWidth) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(LINE));
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.gap(GAP);
		FlowLayout name = cell(nameWidth, false);
		Part n = sum.name();
		LabelComponent nameLabel = label((n.layout() >= 0 ? "§6" : "§f") + n.text());
		name.child(nameLabel);
		List<String> tip = new ArrayList<>(n.tip().isEmpty() ? List.of("§f" + n.text()) : n.tip());
		if (!sum.formula().isEmpty() && n.tip().isEmpty()) tip.add("§7" + sum.formula());
		if (tip.size() > 1) tip(name, tip);
		if (n.layout() >= 0) {
			clickable(name, "math click", () -> repick(new MathSheet.Pick(pick.code(), n.layout(), pick.lapis())));
		}
		row.child(name);
		if (formulaWidth > 0) {
			FlowLayout formula = cell(formulaWidth, false);
			if (!sum.formula().isEmpty()) formula.child(label(ScreenParts.clip(font, "§7= " + sum.formula(), formulaWidth)));
			if (font.width("= " + sum.formula()) > formulaWidth) tip(formula, List.of("§f" + n.text(), "§7" + sum.formula()));
			row.child(formula);
		}
		FlowLayout numbers = cell(numbersWidth, false);
		numbers.allowOverflow(false);
		if (!sum.numbers().isEmpty()) {
			numbers.child(label("§7= "));
			parts(numbers, sum.numbers(), "§7");
		}
		row.child(numbers);
		FlowLayout result = cell(resultWidth, true);
		if (!ScreenParts.strip(sum.result().text()).isEmpty()) {
			result.child(label("§f= "));
			parts(result, List.of(sum.result()), "§f");
		}
		// line over a total, like a sum on paper
		if (sum.total()) result.surface((graphics, c) -> graphics.fill(c.x(), c.y(), c.x() + c.width(), c.y() + 1, CHIP_EDGE));
		row.child(result);
		return row;
	}

	private UIComponent sayRow(List<Part> parts, int inner) {
		// plain text wraps, else it runs off at scale 4
		if (parts.size() == 1 && parts.getFirst().mark() == null && parts.getFirst().jump() == null) {
			LabelComponent label = label(colourOr(parts.getFirst().text(), "§7"));
			label.horizontalSizing(Sizing.fixed(inner));
			label.margins(Insets.vertical(2));
			return label;
		}
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(LINE));
		row.verticalAlignment(VerticalAlignment.CENTER);
		parts(row, parts, "§7");
		return row;
	}

	private FlowLayout walkTable(MathSheet.Walk walk) {
		List<String[]> rows = new ArrayList<>();
		rows.add(new String[] {"", "§8Cell", "§8Its rate", "§8How often", "§8Loop"});
		for (MathSheet.WalkRow r : walk.rows()) {
			if (r.number() < 0) {
				rows.add(new String[] {"", r.cell(), "", "", ""});
				continue;
			}
			String c = r.lowers() ? "§8" : "§f";
			String cell = r.lowers() ? "§8" + ScreenParts.strip(r.cell()) + " lowers it" : r.cell();
			rows.add(new String[] {"§8" + r.number(), cell, c + r.rate(), (r.lowers() ? "§8" : "§7") + r.often(), c + r.loop()});
		}
		int[] widths = new int[5];
		for (String[] r : rows) {
			for (int i = 0; i < 5; i++) widths[i] = Math.max(widths[i], font.width(r[i]));
		}
		FlowLayout table = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		table.margins(Insets.of(2, 2, 6, 0));
		for (String[] r : rows) {
			FlowLayout line = UIContainers.horizontalFlow(Sizing.content(), Sizing.fixed(11));
			line.verticalAlignment(VerticalAlignment.CENTER);
			line.gap(10);
			for (int i = 0; i < 5; i++) {
				FlowLayout cell = cell(widths[i], i != 1);
				cell.child(label(r[i]));
				line.child(cell);
			}
			table.child(line);
		}
		return table;
	}

	private int partsWidth(List<Part> parts) {
		int w = 0;
		for (Part part : parts) w += font.width(part.text()) + (part.mark() != null && part.mark().inSums() ? 8 : 0);
		return w;
	}

	// a label per part, so each has its own hover + click
	private void parts(FlowLayout into, List<Part> parts, String plain) {
		for (Part part : parts) {
			String colour = part.jump() != null ? "§6" : part.mark() != null ? part.mark().numberColour() : plain;
			String text = part.jump() != null ? ScreenParts.strip(part.text()) : part.text();
			FlowLayout bit = UIContainers.horizontalFlow(Sizing.content(), Sizing.fixed(LINE));
			bit.verticalAlignment(VerticalAlignment.CENTER);
			bit.child(label(colour + text));
			if (part.mark() != null && part.mark().inSums()) {
				UIComponent icon = GuidePanel.icon(part.mark());
				icon.margins(Insets.of(0, 0, 2, 1));
				bit.child(icon);
			}
			if (part.jump() != null) {
				String target = part.jump();
				tip(bit, List.of("§f" + title(target), "§6Click to jump there"));
				clickable(bit, "math click", () -> jump(target));
			} else if (!part.tip().isEmpty()) {
				tip(bit, part.tip());
			}
			into.child(bit);
		}
	}

	private String title(String id) {
		MathSheet.Section section = sheet.section(id);
		return section == null ? id : section.title();
	}

	private static FlowLayout cell(int width, boolean right) {
		FlowLayout cell = UIContainers.horizontalFlow(Sizing.fixed(Math.max(0, width)), Sizing.fixed(LINE));
		cell.verticalAlignment(VerticalAlignment.CENTER);
		cell.horizontalAlignment(right ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT);
		return cell;
	}

	// white unless the text has its own colour
	private static String colourOr(String text, String colour) {
		return text.startsWith("§") ? text : colour + text;
	}

	// ---- footer ----
	private FlowLayout footer() {
		FlowLayout footer = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		footer.gap(10);
		footer.verticalAlignment(VerticalAlignment.CENTER);
		int used = 0;
		for (Mark mark : Mark.values()) {
			FlowLayout key = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
			key.verticalAlignment(VerticalAlignment.CENTER);
			key.child(label(mark.legend()));
			UIComponent icon = GuidePanel.icon(mark);
			icon.margins(Insets.left(2));
			key.child(icon);
			footer.child(key);
			used += font.width(mark.label()) + 7 + 10;
		}
		footer.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		int room = width - 2 * PADDING - used;
		for (String hint : List.of("Hover a number for where it comes from", "Click an orange one to jump")) {
			int w = font.width(hint) + 10;
			if (w > room) break;
			room -= w;
			footer.child(label("§8" + hint));
		}
		return footer;
	}

}
