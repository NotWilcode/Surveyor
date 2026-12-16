package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import io.wispforest.owo.ui.util.FocusHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.calc.Fiesta;
import dev.skysurveyor.calc.FiestaText;
import dev.skysurveyor.calc.FreezeClock;
import dev.skysurveyor.calc.GameData;
import dev.skysurveyor.calc.GuideHelp;
import dev.skysurveyor.calc.GuideProgress;
import dev.skysurveyor.calc.GuideText;
import dev.skysurveyor.calc.Layouts;
import dev.skysurveyor.calc.Learner;
import dev.skysurveyor.calc.LiveGuide;
import dev.skysurveyor.calc.Mark;
import dev.skysurveyor.calc.MathSheet;
import dev.skysurveyor.calc.NumberId;
import dev.skysurveyor.calc.PastShafts;
import dev.skysurveyor.calc.ShaftModel;
import dev.skysurveyor.calc.Verdict;
import dev.skysurveyor.calc.YourNumbers;
import dev.skysurveyor.calc.YourNumbers.Num;
import dev.skysurveyor.calc.YourNumbers.Source;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.money.CoinBreakdown;
import dev.skysurveyor.money.Coins;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.settings.CalculatorSettings.KeyLoot;
import dev.skysurveyor.util.Format;

import static dev.skysurveyor.screen.ScreenParts.PANEL;
import static dev.skysurveyor.screen.ScreenParts.clickable;
import static dev.skysurveyor.screen.ScreenParts.label;
import static dev.skysurveyor.screen.ScreenParts.tip;

// Docs/calculator-design.md, mockups/calculator-v3.html
final class GuidePanel {
	// display choices, not game numbers
	private static final int GAP = 5;
	// all 4 dont fit
	private static final int TILES_NARROW = 2;
	private static final int TILE_MIN = 100;
	private static final int ROW = 13;
	private static final int BOX_MIN = 46;
	private static final int ICON = 5;
	// click room round the yellow mark
	private static final int ICON_SLOT = ICON + 4;
	private static final String GEMS = "gems";
	private static final String UNDO = "§8Click the " + Mark.SET.colourName() + " mark to undo";
	// widest values a box shows, bold packs run wider
	private static final String[] BOX_SAMPLES = {"888.8k", "8m 88s", "88:88", "88.8%"};
	private static final int MISS_MIN = 30;
	// narrower = segments stack
	private static final int SEGMENT_MIN = 230;
	private static final int TIP_WIDTH = 220;
	// box around on / off chips, so they dont read as range options
	private static final int TOGGLE_EDGE = 0x40FFFFFF;
	private static final int HELP_MIN = 200;
	private static final int HELP_GAP = 12;
	private static final String HELP_CHIP = "? " + GuideHelp.BUTTON;
	private static final String MATH_CHIP = "Math";
	// same icon as settings' reset all
	private static final Identifier RESET_ALL_ICON = Identifier.fromNamespaceAndPath("skysurveyor", "textures/gui/reset_red_icon.png");

	private final JournalScreen screen;
	private final List<Field> fields = new ArrayList<>();
	// fields not rehomed since the build
	private boolean needsRehome;
	// guide version on show
	private int shown = -1;
	// closed till asked for, kept while the game runs. display choice (nick 11-26)
	private static boolean helpOpen;
	// reset all asks twice, like settings. any other rebuild lets go
	private boolean resetArmed;
	private boolean keepArmed;
	// off by more = yellow. display choice
	private static final double PAST_OFF = 0.10;
	// the value shown as a box rn, null = all plain
	private String editingKey;
	// text a box couldnt read, kept so u see why. key -> text
	private final Map<String, String> unread = new HashMap<>();
	// key of the box to focus after the rebuild
	private String refocus;
	// for the past line's click. from the last build
	private KeptScroll scroll;
	private FlowLayout column;
	private FlowLayout pastPanel;

	private static final class Field {
		final java.util.function.Function<String, Double> parse;
		// config.json key, per fiesta state for 3
		final String key;
		final TextBoxComponent box;
		final String shown;
		boolean wasFocused;

		Field(java.util.function.Function<String, Double> parse, String key, TextBoxComponent box, String shown) {
			this.parse = parse;
			this.key = key;
			this.box = box;
			this.shown = shown;
		}
	}

	GuidePanel(JournalScreen screen) {
		this.screen = screen;
	}

	YourNumbers numbers() {
		return Surveyor.GUIDE.numbers();
	}

	// 0 = the range
	private static int minedShafts() {
		return Surveyor.SETTINGS.get().calculator().minedShafts().count();
	}

	// null = no prices yet
	ShaftModel.Guide guide() {
		return Surveyor.GUIDE.guide();
	}

	// a newer guide landed
	boolean stale() {
		return Surveyor.GUIDE.version() != shown;
	}

	void build(FlowLayout content, int width) {
		fields.clear();
		needsRehome = true;
		shown = Surveyor.GUIDE.version();
		if (!keepArmed) resetArmed = false;
		keepArmed = false;
		YourNumbers yours = numbers();
		FlowLayout column = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		column.gap(GAP);
		int inner = width - 2 * JournalScreen.PADDING - KeptScroll.GUTTER - 2;
		column.child(rangeRow(inner, yours));
		GuideProgress progress = Surveyor.GUIDE.cachedProgress();
		if (progress.shows()) column.child(progressRow(progress, inner));
		if (helpOpen) column.child(helpPanel(inner));
		if (yours == null) {
			// 1st build still running, stale() redraws
			String text = Surveyor.GUIDE.failed() ? "§cCouldn't work out your numbers, the log says why" : "§7Working out your numbers";
			column.child(JournalScreen.panelWith(label(text), Sizing.fill(100), Sizing.content()));
			content.child(column);
			return;
		}
		ShaftModel.Guide worth = guide();
		if (worth == null) {
			column.child(tiles(tileList(yours, null), inner));
			column.child(noPrices());
		} else {
			column.child(listAndBox(yours, worth, inner));
		}
		column.child(segments(yours, inner));
		if (!yours.layouts().isEmpty()) {
			column.child(layoutPanel(yours, inner, false));
			column.child(layoutPanel(yours, inner, true));
		}
		pastPanel = pastPanel(inner);
		column.child(pastPanel);
		KeptScroll scroll = screen.scroll(Sizing.fill(100), Sizing.fill(100), column);
		this.scroll = scroll;
		this.column = column;
		scroll.tag("guide");
		column.padding(Insets.right(KeptScroll.GUTTER));
		content.child(scroll);
	}

	// every range on show, so u see what u can pick. same range as entry title + hud
	// yours null = still working out
	private FlowLayout rangeRow(int inner, YourNumbers yours) {
		Font font = font();
		int mined = minedShafts();
		List<String> wordTip = List.of("§f" + RangeBar.WORD, "§7Which sessions your spawn numbers come from,", "§7the rows with this mark", "§7Recent sessions follow how you play now,",
				"§7more sessions give steadier numbers", mined > 0 ? "§8Mining numbers use your newest " + mined + " mined shafts" : "§8Mining numbers use it too",
				"§8Change that in Settings, Journal", "§8Corpse odds always use every shaft");
		FlowLayout help = chip(HELP_CHIP, helpOpen,
				List.of("§f" + GuideHelp.BUTTON, "§7" + (helpOpen ? "Hide" : "Show") + " what this page tells you and", "§7where its numbers come from"), () -> {
					helpOpen = !helpOpen;
					screen.rebuild(true);
				});
		// opens a screen, so a button not a chip (ui-system-v1)
		ButtonComponent math = PackButton.button(Component.literal(MATH_CHIP), b -> openMath(null));
		math.horizontalSizing(Sizing.fixed(font.width(MATH_CHIP) + 12));
		math.verticalSizing(Sizing.fixed(14));
		ScreenParts.applyTooltip(math, List.of(Component.literal("§fEvery sum behind the list")));
		FlowLayout extra = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		extra.gap(RangeBar.GAP);
		extra.verticalAlignment(VerticalAlignment.CENTER);
		int extraWidth = font.width(MATH_CHIP) + 12 + RangeBar.GAP + chipWidth(font, HELP_CHIP);
		if (yours != null && anyTyped(yours)) {
			IconButton reset = resetAll();
			// apart from the chips
			reset.margins(Insets.right(8));
			extra.child(reset);
			extraWidth += reset.horizontalSizing().get().value + 8 + RangeBar.GAP;
		}
		extra.child(math);
		extra.child(help);
		return RangeBar.build(font, inner, LiveGuide.range(), wordTip, rangeMark(), range -> {
			LiveGuide.range(range);
			screen.rebuild(true);
		}, extra, extraWidth);
	}

	// null = the first row
	private void openMath(MathSheet.Pick pick) {
		Minecraft.getInstance().gui.setScreen(new MathScreen(screen, pick));
	}

	// gone once nothing is missing
	static FlowLayout progressRow(GuideProgress progress, int inner) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		row.surface(PANEL);
		row.padding(Insets.of(4, 4, 6, 6));
		row.gap(4);
		UIComponent icon = icon(Source.START);
		// level w/ the 1st text line
		icon.margins(Insets.top(2));
		row.child(icon);
		row.child(helpText(progress.line(), inner - 12 - ICON - 4));
		tip(row, progress.hover());
		return row;
	}

	private static int chipWidth(Font font, String text) {
		return RangeBar.chipWidth(font, text);
	}

	private static FlowLayout chip(String text, boolean on, List<String> tip, Runnable click) {
		return RangeBar.chip(text, on, tip, click);
	}

	// GuideHelp's blocks, read across. columns by width
	private FlowLayout helpPanel(int inner) {
		FlowLayout panel = panel(Sizing.fill(100), GuideHelp.TITLE, null);
		int space = inner - 12;
		int columns = Math.max(1, Math.min(3, (space + HELP_GAP) / (HELP_MIN + HELP_GAP)));
		int columnWidth = (space - (columns - 1) * HELP_GAP) / columns;
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		row.gap(HELP_GAP);
		row.margins(Insets.top(3));
		List<FlowLayout> flows = new ArrayList<>();
		for (int i = 0; i < columns; i++) {
			FlowLayout flow = UIContainers.verticalFlow(Sizing.fixed(columnWidth), Sizing.content());
			flow.gap(8);
			flows.add(flow);
			row.child(flow);
		}
		List<GuideHelp.Block> blocks = GuideHelp.blocks(minedShafts());
		for (int i = 0; i < blocks.size(); i++) {
			GuideHelp.Block block = blocks.get(i);
			FlowLayout box = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
			box.gap(3);
			box.child(label("§f" + block.title()));
			for (GuideHelp.Line line : block.lines()) {
				if (line.icon() == null) {
					box.child(helpText("§7" + line.text(), columnWidth));
					continue;
				}
				FlowLayout iconLine = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
				iconLine.gap(4);
				UIComponent icon = icon(line.icon());
				// level w/ the 1st text line
				icon.margins(Insets.top(2));
				iconLine.child(icon);
				iconLine.child(helpText(line.icon().mark().line() + "§7: " + line.text(), columnWidth - ICON - 4));
				box.child(iconLine);
			}
			flows.get(i % columns).child(box);
		}
		panel.child(row);
		return panel;
	}

	// fixed width = owo wraps it
	private static LabelComponent helpText(String text, int width) {
		LabelComponent label = label(text);
		label.horizontalSizing(Sizing.fixed(width));
		return label;
	}

	// name = hover title
	private record Col(String key, String title, int width, String name, String tip) {
		Col(String key, String title, int width, String tip) {
			this(key, title, width, title, tip);
		}
	}

	// dropped in this order
	private static final List<String> DROP = List.of("campfire", "umber", "tungsten");
	private static final List<String> LEFT = List.of("name", "from", "campfire");
	private static final int COL_GAP = 4;
	private static final int FROM_GAP = 6;
	private static final int YES = 0x601D7A2A;
	private static final int CLOSE = 0x606A5D13;
	private static final int NO = 0x605E1C1C;
	private static final int SWATCH = 7;
	private static final String CELL_WORDS = "What mining a shaft makes over leaving it and spawning the next one";

	// the list w/ one box beside it: tiles, campfire, past shafts, legend (mockup calculator-header-v1)
	// no room for both = tiles on top like before
	private FlowLayout listAndBox(YourNumbers yours, ShaftModel.Guide worth, int inner) {
		List<Tile> tiles = tileList(yours, worth);
		String same = sameCampfire(worth);
		List<Tile> rows = new ArrayList<>(tiles);
		if (same != null) rows.add(new Tile("Campfire", campfireValue(same), campfireLineTip(worth)));
		Tile past = pastTile();
		if (past != null) rows.add(past);
		int boxWidth = boxWidth(rows);
		int tableInner = inner - boxWidth - GAP;
		FlowLayout wrap;
		if (width(columns(worth, same).cols()) > tableInner - 12) {
			wrap = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
			wrap.gap(GAP);
			wrap.child(tiles(tiles, inner));
			wrap.child(table(yours, worth, inner, false));
			return wrap;
		}
		wrap = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		wrap.gap(GAP);
		wrap.child(table(yours, worth, tableInner, true));
		wrap.child(sideBox(tiles, rows, past, worth, boxWidth, tableHeight(worth.rows().size())));
		return wrap;
	}

	// same sum as table(beside): padding, title, lapis heading, header, divider, rows, 1 px gaps
	private static int tableHeight(int rows) {
		return 10 + 3 * ROW + 1 + rows * ROW + (3 + rows);
	}

	private int boxWidth(List<Tile> rows) {
		Font font = font();
		int most = Math.max(font.width("At your numbers"), swatchesWidth(font) + 8);
		for (Tile t : rows) most = Math.max(most, font.width("§7" + t.name()) + 12 + font.width(t.value()));
		return most + 12;
	}

	private FlowLayout sideBox(List<Tile> tiles, List<Tile> rows, Tile past, ShaftModel.Guide worth, int width, int height) {
		FlowLayout box = panel(Sizing.fixed(width), "At your numbers", null);
		box.verticalSizing(Sizing.fixed(height));
		for (int i = 0; i < rows.size(); i++) {
			Tile t = rows.get(i);
			// money | fiesta + campfire | past shafts
			boolean group = i == tiles.size() - 1 || t == past;
			if (i > 0 && group) box.child(sideDivider());
			box.child(sideRow(t, t == past ? this::toPast : null));
		}
		box.child(UIContainers.verticalFlow(Sizing.fill(100), Sizing.expand()));
		box.child(sideDivider());
		FlowLayout legend = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW));
		legend.verticalAlignment(VerticalAlignment.CENTER);
		List<FlowLayout> swatches = swatches(worth);
		for (int i = 0; i < swatches.size(); i++) {
			// expand is % of what's left, 2 gaps = 50 each
			if (i > 0) legend.child(UIContainers.horizontalFlow(Sizing.expand(50), Sizing.fixed(1)));
			legend.child(swatches.get(i));
		}
		box.child(legend);
		return box;
	}

	private static UIComponent sideDivider() {
		UIComponent line = JournalScreen.divider();
		line.margins(Insets.vertical(2));
		return line;
	}

	// click null = only a hover
	private static FlowLayout sideRow(Tile t, Runnable click) {
		FlowLayout row = click == null ? UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW))
				: new HoverFlow(Sizing.fill(100), Sizing.fixed(ROW), HoverFlow.ROW);
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.child(label("§7" + t.name()));
		row.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		row.child(label(t.value()));
		tip(row, t.tip());
		if (click != null) clickable(row, "guide past", click);
		return row;
	}

	private record Cols(List<Col> cols, int cell) {
	}

	// every column before any drop out. same null = campfire column
	private static Cols columns(ShaftModel.Guide worth, String sameCampfire) {
		Font font = font();
		int nameWidth = 0;
		for (ShaftModel.Row row : worth.rows()) nameWidth = Math.max(nameWidth, font.width(row.gem().name()));
		// "+556.7k" beats "+12.1M", lost its + on scale 3 lol
		int cell = font.width("+12.1M");
		int keyCell = font.width("-12.1M");
		for (ShaftModel.Row row : worth.rows()) {
			if (row.perFine() == null) continue;
			for (ShaftModel.Shaft shaft : row.lapis()) cell = Math.max(cell, font.width(Coins.signed(shaft.gain())));
			for (CorpseType type : CorpseType.KEY_LOOT) {
				Double gain = worth.keyGain(row, 0, type.label());
				if (gain != null) keyCell = Math.max(keyCell, font.width(Coins.signed(gain)));
			}
		}
		cell += 6;
		List<Col> cols = new ArrayList<>();
		cols.add(new Col("name", "Shaft", nameWidth + 4, "Hover a gem for its ticks, price\nand coins per hour inside"));
		for (int k = 0; k <= ShaftModel.MAX_LAPIS; k++) {
			cols.add(new Col("lapis" + k, String.valueOf(k), cell, GuideText.lapis(k), "Mining it over leaving, with " + k + " Lapis looted\n"
					+ "§aGreen §7mine, §eyellow §7a small gain, §cred §7skip\n§8Yellow from 0 up to " + Coins.format(worth.band()) + "\n§8"
					+ Format.percent(worth.lapisChance()[k]) + " of shafts have " + k + " Lapis"));
		}
		// widest answer, not only the title
		int answer = Math.max(font.width(GuideText.lapis(ShaftModel.MAX_LAPIS)), font.width("no price"));
		cols.add(new Col("from", "Mine from", Math.max(font.width("Mine from"), answer) + 4 + FROM_GAP,
				"Mine it from this many Lapis looted:\nthe first green cell\n§cSkip §7never green"));
		// one answer for every row = one line under the table (review 3.6)
		if (sameCampfire == null) {
			cols.add(new Col("campfire", "Campfire", Math.max(font.width("Campfire"), answer) + 4,
					"Place one from this many Lapis looted:\nthe first green count\n§7Never never green"));
		}
		for (CorpseType key : CorpseType.KEY_LOOT) {
			String type = key.label();
			cols.add(new Col(type.toLowerCase(Locale.ROOT), type + " key", Math.max(font.width(type + " key"), keyCell) + 6,
					"Looting it first: its loot and the Pristine\nit adds, minus the key\n§8Yellow from 0 up to " + Coins.format(worth.keyBand())));
		}
		return new Cols(cols, cell);
	}

	// beside = the box has the legend, past line + campfire line
	private FlowLayout table(YourNumbers yours, ShaftModel.Guide worth, int inner, boolean beside) {
		ShaftNames names = ShaftNames.defaults();
		String sameCampfire = sameCampfire(worth);
		Cols all = columns(worth, sameCampfire);
		List<Col> cols = all.cols();
		int cell = all.cell();
		int available = inner - 12;
		for (String drop : DROP) {
			if (width(cols) <= available) break;
			cols.removeIf(c -> c.key().equals(drop));
		}
		int lapisWidth = cell + Math.max(0, available - width(cols)) / (ShaftModel.MAX_LAPIS + 1);

		FlowLayout panel = UIContainers.verticalFlow(beside ? Sizing.expand() : Sizing.fill(100), Sizing.content());
		panel.surface(PANEL);
		panel.padding(Insets.of(5, 5, 6, 6));
		panel.gap(1);
		if (beside) {
			// fixed, tableHeight() counts on it
			FlowLayout title = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW));
			title.padding(Insets.of(0, 4, 2, 2));
			title.child(label(clip("§7" + CELL_WORDS, available - 4)));
			panel.child(title);
		} else {
			panel.child(cellLegend(worth, available));
		}
		panel.child(lapisHeading(cols, lapisWidth, !beside));
		FlowLayout header = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW));
		header.gap(COL_GAP);
		header.verticalAlignment(VerticalAlignment.CENTER);
		for (Col col : cols) {
			LabelComponent title = label("§7" + col.title());
			FlowLayout box = cellBox(col, lapisWidth, !LEFT.contains(col.key()));
			box.child(title);
			List<String> tipLines = new ArrayList<>(List.of("§f" + col.name()));
			for (String line : col.tip().split("\n")) tipLines.add(line.startsWith("§") ? line : "§7" + line);
			tip(box, tipLines);
			header.child(box);
		}
		panel.child(header);
		panel.child(JournalScreen.divider());
		int index = 0;
		for (ShaftModel.Row row : worth.rows()) {
			FlowLayout line = new HoverFlow(Sizing.fill(100), Sizing.fixed(ROW), HoverFlow.ROW);
			line.gap(COL_GAP);
			line.verticalAlignment(VerticalAlignment.CENTER);
			if (index++ % 2 == 1) line.surface(Surface.flat(0x08FFFFFF));
			String code = row.gem().code();
			for (Col col : cols) {
				FlowLayout box = cellBox(col, lapisWidth, !LEFT.contains(col.key()));
				switch (col.key()) {
					case "name" -> {
						// no mined shaft of it: ticks + efficiency are worked out, not his
						boolean measured = Surveyor.GUIDE.cachedMeasured().contains(code);
						box.child(label(names.colorCode(code) + row.gem().name()));
						// the starting value ring, "?" is only help (review 2.9)
						if (!measured) {
							UIComponent ring = icon(Source.START);
							ring.margins(Insets.left(3));
							box.child(ring);
						}
						List<String> lines = gemTip(row, yours, names, worth);
						if (!measured) {
							lines.add("");
							lines.add("§eNot measured");
							lines.add("§7No mined " + row.gem().name() + " shaft yet, so its row");
							lines.add("§7is worked out from your other shafts");
						}
						tip(box, lines);
					}
					case "from" -> box.child(label(row.perFine() == null ? "§8no price" : GuideText.mineFrom(row)));
					case "campfire" -> {
						if (row.perFine() == null) {
							box.child(label("§8-"));
						} else if (worth.campfireCost() == null) {
							box.child(label("§8no price"));
						} else {
							box.child(label(GuideText.campfire(row, worth.band())));
							tip(box, campfireTip(row, worth));
						}
					}
					case "tungsten", "umber" -> {
						String type = CorpseType.valueOf(col.key().toUpperCase(Locale.ROOT)).label();
						// never mined = nothing for pristine
						Double gain = row.mineFrom() == null ? worth.keyGainSkipped(type) : worth.keyGain(row, 0, type);
						if (gain == null) {
							box.child(label("§8-"));
						} else {
							box.surface(Surface.flat(state(gain, worth.keyBand())));
							box.child(label(GuideText.colour(gain, worth.keyBand()) + Coins.signed(gain)));
							tip(box, keyTip(row, worth, type));
						}
					}
					default -> {
						int k = col.key().charAt(5) - '0';
						ShaftModel.Shaft shaft = row.lapis().get(k);
						if (row.perFine() == null) {
							box.child(label("§8-"));
						} else {
							box.surface(Surface.flat(state(shaft.gain(), worth.band())));
							box.child(label(GuideText.colour(shaft.gain(), worth.band()) + Coins.signed(shaft.gain())));
							tip(box, cellTip(row, k, worth));
							clickable(box, "math open", () -> openMath(new MathSheet.Pick(code, 0, k)));
						}
					}
				}
				line.child(box);
			}
			panel.child(line);
		}
		if (sameCampfire != null && !beside) panel.child(campfireLine(sameCampfire, worth));
		return panel;
	}

	// null = rows differ, no price or nothing priced
	private static String sameCampfire(ShaftModel.Guide worth) {
		if (worth.campfireCost() == null) return null;
		String same = null;
		for (ShaftModel.Row row : worth.rows()) {
			if (row.perFine() == null) continue;
			String text = GuideText.campfire(row, worth.band());
			if (same != null && !same.equals(text)) return null;
			same = text;
		}
		return same;
	}

	private static UIComponent campfireLine(String same, ShaftModel.Guide worth) {
		String plain = ScreenParts.strip(same);
		String text = plain.equals("Never") ? "§7A campfire never pays at your numbers"
				: "§7A campfire pays in every shaft from §a" + plain + (plain.equals("Always") ? "" : " looted");
		LabelComponent line = label(text);
		line.margins(Insets.of(3, 0, 2, 0));
		tip(line, campfireLineTip(worth));
		return line;
	}

	// box value: "Never pays", "Always", "From 2 Lapis"
	private static String campfireValue(String same) {
		String plain = ScreenParts.strip(same);
		return plain.equals("Never") ? "§7Never pays" : plain.equals("Always") ? "§aAlways" : "§aFrom " + plain;
	}

	private static List<String> campfireLineTip(ShaftModel.Guide worth) {
		List<String> tip = new ArrayList<>();
		tip.add("§fCampfire");
		tip.add("§7Adds §f" + NumberId.CAMPFIRE.format(worth.campfire()) + " §7of mining, costs §c" + Coins.format(worth.campfireCost()));
		ShaftModel.Row bestRow = null;
		int bestK = 0;
		for (ShaftModel.Row row : worth.rows()) {
			if (row.perFine() == null) continue;
			for (int k = 0; k <= ShaftModel.MAX_LAPIS; k++) {
				if (bestRow == null || row.lapis().get(k).campfire() > bestRow.lapis().get(bestK).campfire()) {
					bestRow = row;
					bestK = k;
				}
			}
		}
		if (bestRow != null) {
			double gain = bestRow.lapis().get(bestK).campfire();
			tip.add("§7Best gain over leaving: " + bestRow.gem().name() + " at " + GuideText.lapis(bestK) + " "
					+ GuideText.colour(gain, worth.band()) + Coins.signed(gain));
		}
		tip.add("§8The Campfire column comes back when shafts differ");
		return tip;
	}

	// what a cell is + the colours, always on (review 11-27)
	private static FlowLayout cellLegend(ShaftModel.Guide worth, int available) {
		Font font = font();
		FlowLayout swatches = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		swatches.gap(10);
		swatches.verticalAlignment(VerticalAlignment.CENTER);
		for (FlowLayout s : swatches(worth)) swatches.child(s);
		LabelComponent words = label("§7" + CELL_WORDS);
		boolean oneRow = font.width(CELL_WORDS) + 12 + swatchesWidth(font) <= available;
		FlowLayout legend = oneRow ? UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content()) : UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		legend.gap(oneRow ? 12 : 3);
		legend.verticalAlignment(VerticalAlignment.CENTER);
		legend.padding(Insets.of(0, 4, 2, 2));
		legend.child(oneRow ? words : helpText("§7" + CELL_WORDS, available - 4));
		if (oneRow) legend.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		legend.child(swatches);
		return legend;
	}

	private static List<FlowLayout> swatches(ShaftModel.Guide worth) {
		String band = Coins.format(worth.band());
		String keyBand = Coins.format(worth.keyBand());
		return List.of(swatch(YES, "§aMine", List.of("§aMine", "§7Makes " + band + " or more over leaving", "§8Key columns from " + keyBand)),
				swatch(CLOSE, "§eYour call", List.of("§eYour call", "§7Makes 0 up to " + band + " over leaving", "§8Key columns up to " + keyBand,
						"§8Change it in Settings, Journal")),
				swatch(NO, "§cSkip", List.of("§cSkip", "§7Makes less than leaving")));
	}

	private static int swatchesWidth(Font font) {
		return 20 + 3 * (SWATCH + 3) + font.width("Mine") + font.width("Your call") + font.width("Skip");
	}

	private static FlowLayout swatch(int colour, String text, List<String> tip) {
		FlowLayout item = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		item.gap(3);
		item.verticalAlignment(VerticalAlignment.CENTER);
		FlowLayout square = UIContainers.horizontalFlow(Sizing.fixed(SWATCH), Sizing.fixed(SWATCH));
		square.surface(Surface.flat(colour));
		item.child(square);
		item.child(label(text));
		tip(item, tip);
		return item;
	}

	// "Lapis corpses" over its 5 columns
	private FlowLayout lapisHeading(List<Col> cols, int lapisWidth, boolean withPast) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW));
		row.gap(COL_GAP);
		for (int i = 0; i < cols.size(); i++) {
			Col col = cols.get(i);
			if (!col.key().startsWith("lapis")) {
				// right of the lapis group: how the list did on ur past shafts (review 3.7)
				if (!col.key().equals("name")) {
					if (!withPast) break;
					int room = cols.subList(i, cols.size()).stream().mapToInt(Col::width).sum() + (cols.size() - i - 1) * COL_GAP;
					row.child(pastLine(room));
					break;
				}
				row.child(UIContainers.horizontalFlow(Sizing.fixed(col.width()), Sizing.fixed(ROW)));
				continue;
			}
			if (!col.key().equals("lapis0")) continue;
			int lapisCols = ShaftModel.MAX_LAPIS + 1;
			FlowLayout group = UIContainers.verticalFlow(Sizing.fixed(lapisCols * lapisWidth + (lapisCols - 1) * COL_GAP), Sizing.fixed(ROW));
			group.horizontalAlignment(HorizontalAlignment.CENTER);
			group.verticalAlignment(VerticalAlignment.BOTTOM);
			group.gap(1);
			group.child(label("§fLapis corpses"));
			FlowLayout line = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(1));
			line.surface(Surface.flat(TOGGLE_EDGE));
			group.child(line);
			tip(group, List.of("§fLapis corpses", "§7How many Lapis corpses you loot in the shaft", "§8Hover a column for how often you get that many"));
			row.child(group);
		}
		return row;
	}

	// "Your last 12 shafts: 13% under the list", a click goes to past shafts
	private UIComponent pastLine(int room) {
		FlowLayout box = UIContainers.horizontalFlow(Sizing.fixed(room), Sizing.fixed(ROW));
		box.horizontalAlignment(HorizontalAlignment.RIGHT);
		box.verticalAlignment(VerticalAlignment.BOTTOM);
		Tile past = pastTile();
		if (past == null) return box;
		PastShafts.Check check = Surveyor.GUIDE.cachedPast();
		double off = check.medianOff();
		int count = check.lines().size();
		String miss = "§f" + Format.percent(Math.abs(off)) + (off >= 0 ? " §7over" : " §7under");
		String text = "§7Your last " + (count == 1 ? "shaft: " : count + " shafts: ") + miss + " the list ›";
		// narrow screens
		if (font().width(text) > room) text = "§7Last " + count + ": " + miss + " ›";
		LabelComponent label = label(clip(text, room));
		box.child(label);
		tip(label, past.tip());
		clickable(label, "guide past", this::toPast);
		return box;
	}

	// same as pastLine for the box, null = nothing to say
	private static Tile pastTile() {
		PastShafts.Check check = Surveyor.GUIDE.cachedPast();
		if (check.lines().isEmpty() || check.medianOff() == null) return null;
		double off = check.medianOff();
		int count = check.lines().size();
		return new Tile(count == 1 ? "Your last shaft" : "Your last " + count + " shafts",
				"§f" + Format.percent(Math.abs(off)) + (off >= 0 ? " §7over ›" : " §7under ›"),
				List.of("§fPast shafts", (count == 1 ? "§7Your mined shaft made " : "§7The middle of your newest " + count + " mined shafts made ")
						+ Format.percent(Math.abs(off)) + (off >= 0 ? " more" : " less"), "§7than the list said", "§8Click for Past shafts"));
	}

	// open it if folded, scroll its title to the top
	private void toPast() {
		if (scroll == null || pastPanel == null || column == null) return;
		scroll.scrollToChild(pastPanel.y() - column.y());
		if (!open("past")) Surveyor.SETTINGS.change(s -> s.withCalculator(s.calculator().withFolded("past", false)));
		screen.rebuild(true);
	}

	private static int width(List<Col> cols) {
		return cols.stream().mapToInt(Col::width).sum() + COL_GAP * (cols.size() - 1);
	}

	private static FlowLayout cellBox(Col col, int lapisWidth, boolean right) {
		int width = col.key().startsWith("lapis") ? lapisWidth : col.width();
		FlowLayout box = UIContainers.horizontalFlow(Sizing.fixed(width), Sizing.fixed(ROW));
		box.verticalAlignment(VerticalAlignment.CENTER);
		box.horizontalAlignment(right ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT);
		// else "+4.7M Always" reads as one cell
		box.padding(col.key().equals("from") ? Insets.left(FROM_GAP) : Insets.horizontal(right ? 2 : 0));
		return box;
	}

	private static int state(double gain, double band) {
		return switch (Verdict.State.of(gain, band)) {
			case MINE -> YES;
			case CLOSE -> CLOSE;
			case SKIP -> NO;
		};
	}

	// null = u freeze b4 the route ends
	private static String routeEnd(ShaftModel.Guide worth, String layout) {
		ShaftModel.Row row = worth.layouts().get(layout);
		if (row == null) return null;
		double inside = row.lapis().getFirst().seconds();
		return inside < worth.freeze() - 1 ? "route done after " + NumberId.FREEZE.format(inside) : null;
	}

	private static List<String> gemTip(ShaftModel.Row row, YourNumbers yours, ShaftNames names, ShaftModel.Guide worth) {
		List<String> lines = new ArrayList<>();
		lines.add("§f" + row.gem().name());
		lines.add("§7" + NumberId.TICKS_4000.format(row.ticks()) + " ticks a block, " + NumberId.TICKS_4000.format(row.boostTicks()) + " in boost");
		if (row.perFine() == null) lines.add("§8No price for its gems yet");
		else lines.add("§7Fine at §6" + Coins.format(row.perFine()) + " §7(" + CoinBreakdown.sellName(Surveyor.MONEY.settings()) + ")");
		// was the Inside / h column
		if (row.perFine() != null) {
			lines.add("§7Inside §f" + Coins.format(row.insidePerHour()) + " / h §7with no Lapis looted");
			lines.add("§8Gems and other drops, setup time counted");
		}
		lines.add("§7" + Format.percent(row.chance()) + " of the shafts you spawn");
		List<GameData.Layout> layouts = GameData.defaults().layoutsOf(row.gem().code()).stream().filter(l -> yours.layouts().containsKey(l.id())).toList();
		if (layouts.isEmpty()) return lines;
		lines.add("");
		lines.add("§7Efficiency per layout");
		for (GameData.Layout layout : layouts) {
			YourNumbers.LayoutNum num = yours.layouts().get(layout.id());
			lines.add("§7" + Layouts.name(names, layout) + " §f" + Layouts.format(num.efficiency().value()) + " §8"
					+ num.efficiency().source().mark().label().toLowerCase(Locale.ROOT) + ", " + Format.percent(num.weight()) + " of them");
			String end = routeEnd(worth, layout.id());
			if (end != null) lines.add("§8  " + end);
		}
		return lines;
	}

	private static List<String> cellTip(ShaftModel.Row row, int k, ShaftModel.Guide worth) {
		ShaftModel.Shaft shaft = row.lapis().get(k);
		List<String> lines = new ArrayList<>();
		lines.add("§f" + row.gem().name() + ", " + GuideText.lapis(k));
		lines.add("§7" + NumberId.FREEZE.format(shaft.seconds())
				+ (shaft.seconds() < worth.freeze() - 1 ? " inside on average, a route ends before you freeze" : " inside until you freeze"));
		lines.add("");
		lines.add("§7Gems §8" + Math.round(shaft.fine()) + " Fine §6+" + Coins.format(shaft.gems()));
		lines.add("§7Other drops §6+" + Coins.format(shaft.other()));
		lines.add("§7Leaving instead §c-" + Coins.format(shaft.away() * worth.leaving()));
		lines.add("§8" + NumberId.FREEZE.format(shaft.away()) + " with the way back, at " + Coins.format(worth.perHour(worth.leaving())) + " / h");
		lines.add("§8That is your loop with the yellow ones mined too");
		lines.add("");
		lines.add("§fGain over leaving " + GuideText.colour(shaft.gain(), worth.band()) + Coins.signed(shaft.gain()));
		if (k < ShaftModel.MAX_LAPIS) {
			double more = row.lapis().get(k + 1).gain() - shaft.gain();
			lines.add("§8One more Lapis " + Coins.signed(more));
		}
		lines.add("");
		lines.add("§eClick for the math");
		return lines;
	}

	private static List<String> keyTip(ShaftModel.Row row, ShaftModel.Guide worth, String type) {
		List<String> lines = new ArrayList<>();
		lines.add("§f" + type + " corpse in " + row.gem().name());
		lines.add("§7Loot §6+" + Coins.format(worth.keyLoot()));
		// no gem price = no pristine
		Double gain = worth.keyGain(row, 0, type);
		if (gain != null) lines.add("§7Pristine it adds §6+" + Coins.format(row.lapis().getFirst().pristine()));
		lines.add("§7Key §c-" + Coins.format(worth.keyCosts().get(type)));
		lines.add("");
		double skipped = worth.keyGainSkipped(type);
		if (gain != null) lines.add("§fGain " + GuideText.colour(gain, worth.keyBand()) + Coins.signed(gain) + " §7if you mine the shaft");
		lines.add("§7Skipping it, no Pristine " + GuideText.colour(skipped, worth.keyBand()) + Coins.signed(skipped));
		lines.add("§8Same at any Lapis count");
		lines.add("§8Worth less the later you loot it");
		return lines;
	}

	private static List<String> campfireTip(ShaftModel.Row row, ShaftModel.Guide worth) {
		List<String> lines = new ArrayList<>();
		lines.add("§fA campfire in " + row.gem().name());
		lines.add("§7Adds §f" + NumberId.CAMPFIRE.format(worth.campfire()) + " §7of mining, costs §c" + Coins.format(worth.campfireCost()));
		lines.add("§7Gain over leaving:");
		for (int k = 0; k <= ShaftModel.MAX_LAPIS; k++) {
			double gain = row.lapis().get(k).campfire();
			lines.add("§7" + GuideText.lapis(k) + " " + GuideText.colour(gain, worth.band()) + Coins.signed(gain));
		}
		return lines;
	}

	private static FlowLayout noPrices() {
		return JournalScreen.panelWith(label("§7Waiting for Bazaar prices"), Sizing.fill(100), Sizing.content());
	}

	List<String> footer() {
		return List.of("§7Hover a cell for how it adds up", "§7Click it for the math", "§7Click a number to type your own");
	}

	private record Tile(String name, String value, List<String> tip) {
	}

	private static List<Tile> tileList(YourNumbers yours, ShaftModel.Guide worth) {
		List<Tile> tiles = new ArrayList<>();
		// freeze, campfire + spawn gem are in your numbers (review 11-27). no prices = fiesta only
		if (worth != null) {
			// green only is the headline, cells stay vs the best loop (nick 11-26, research/11 s18)
			String leaving = Coins.format(worth.perHour(worth.greenOnly())) + " / h";
			List<String> tip = new ArrayList<>(List.of("§fLeaving is worth " + leaving, "§7What you make per hour if you leave, spawn",
					"§7again and mine only the green shafts", ""));
			tip.add("§7Yellow ones too §f" + Coins.format(worth.perHour(worth.leaving())) + " / h");
			tip.add("§8A cell's gain is against that one");
			tip.add("");
			double cycle = yours.get(NumberId.SPAWN) + yours.get(NumberId.NOT_MINING);
			tip.add("§7A skipped shaft takes §f" + NumberId.SPAWN.format(cycle));
			tip.add("§7A green one §f" + NumberId.FREEZE.format(worth.away()) + " §7more on average, way back counted");
			if (!yours.ownPace()) tip.add("§8Starting values until your mining is tracked");
			tiles.add(new Tile("Leaving is worth", "§6" + leaving, tip));
			tiles.add(new Tile("Worth mining", "§f" + Format.percent(worth.minedShare()) + " §7of shafts",
					List.of("§fWorth mining " + Format.percent(worth.minedShare()), "§7Share of the shafts you spawn that are green:",
							"§7each cell by how often you spawn that gem", "§7and get that many Lapis",
							"§8Yellow ones too " + Format.percent(worth.minedShare() + worth.closeShare()))));
			double adds = worth.perHour(worth.greenOnly() - worth.skipAll());
			String addsText = (adds >= 0 ? "+" : "-") + Coins.format(Math.abs(adds)) + " / h";
			tiles.add(new Tile("Mining adds", (adds > 0 ? "§a" : "§7") + addsText,
					List.of("§fMining adds " + addsText, "§7What mining the green shafts adds per hour", "§7over skipping every shaft", "",
							"§7Skip all §f" + Coins.format(worth.perHour(worth.skipAll())) + " / h", "§7Green ones mined §f" + Coins.format(worth.perHour(worth.greenOnly())) + " / h")));
		}
		long now = System.currentTimeMillis();
		Fiesta.Reading fiesta = Surveyor.JOURNAL.fiesta(now);
		Long flask = Surveyor.flaskRunning() ? Surveyor.EFFECTS.left().get(Consumable.FIESTA_FLASK) : null;
		tiles.add(new Tile("Mining Fiesta", FiestaText.tile(fiesta, flask), FiestaText.tip(fiesta, flask, now)));
		return tiles;
	}

	private FlowLayout tiles(List<Tile> tiles, int inner) {
		// as wide as their text when all fit on one line (review 1.5)
		int natural = (tiles.size() - 1) * GAP;
		for (Tile t : tiles) natural += ScreenParts.tileWidth(font(), t.name(), t.value());
		if (natural <= inner) {
			FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
			row.gap(GAP);
			for (Tile t : tiles) row.child(tile(0, t.name(), t.value(), t.tip()));
			return row;
		}
		int count = tiles.size();
		int perRow = (inner - (count - 1) * GAP) / count >= TILE_MIN ? count : Math.min(count, TILES_NARROW);
		int tileWidth = (inner - (perRow - 1) * GAP) / perRow;
		FlowLayout rows = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		rows.gap(GAP);
		FlowLayout current = null;
		for (int i = 0; i < count; i++) {
			if (i % perRow == 0) {
				current = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
				current.gap(GAP);
				rows.child(current);
			}
			Tile t = tiles.get(i);
			current.child(tile(tileWidth, t.name(), t.value(), t.tip()));
		}
		return rows;
	}

	// 0 = as wide as its text
	private FlowLayout tile(int width, String name, String value, List<String> tip) {
		FlowLayout tile = width == 0 ? ScreenParts.tile(Sizing.content(), name, value)
				: ScreenParts.tile(Sizing.fixed(width), clip(name, width - 10), clip(value, width - 10));
		tip(tile, tip);
		return tile;
	}

	private static boolean anyTyped(YourNumbers yours) {
		// yellow up to lives in settings, reset all keeps it
		return yours.numbers().entrySet().stream().anyMatch(e -> e.getKey().place() != NumberId.Place.SETTINGS && e.getValue().source() == Source.SET)
				|| yours.layouts().values().stream().anyMatch(l -> l.efficiency().source() == Source.SET || l.route().source() == Source.SET);
	}

	// 1st click arms, 2nd wipes every typed number
	private IconButton resetAll() {
		IconButton reset = new IconButton(Component.literal(resetArmed ? "§cReally reset all?" : "§cReset all"), RESET_ALL_ICON, 8, 8, b -> {
			if (!resetArmed) {
				resetArmed = true;
				keepArmed = true;
				screen.rebuild(true);
				return;
			}
			fields.clear();
			Surveyor.SETTINGS.change(s -> s.withCalculator(s.calculator().withoutTyped()));
			screen.rebuild(true);
		});
		reset.verticalSizing(Sizing.fixed(14));
		tip(reset, resetArmed ? List.of("§fReally reset all?", "§7Click again to undo every number you typed.", "§7This can't be undone")
				: List.of("§fReset all", "§7Undo every number you typed", "§8Click a number's " + Mark.SET.colourName() + " mark to undo only that"));
		return reset;
	}

	private FlowLayout segments(YourNumbers yours, int inner) {
		int perRow = (inner - 2 * GAP) / 3 >= SEGMENT_MIN ? 3 : 1;
		FlowLayout segments = perRow == 3 ? UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content())
				: UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		segments.gap(GAP);
		int segmentWidth = perRow == 3 ? (inner - 2 * GAP) / 3 : inner;
		// side by side = all as tall as the longest
		int most = 0;
		for (NumberId.Segment segment : NumberId.Segment.values()) {
			int rows = 0;
			for (NumberId id : NumberId.values()) {
				if (id.segment() == segment && onPage(id, yours)) rows++;
			}
			most = Math.max(most, rows);
		}
		NumberId.Segment lastSegment = NumberId.Segment.values()[NumberId.Segment.values().length - 1];
		for (NumberId.Segment segment : NumberId.Segment.values()) {
			// last takes the leftover px
			int width = perRow == 3 && segment == lastSegment ? inner - 2 * (segmentWidth + GAP) : segmentWidth;
			FlowLayout panel = foldPanel(Sizing.fixed(width), segment.foldId(), segment.displayName(), null);
			if (!open(segment.foldId())) {
				segments.child(panel);
				continue;
			}
			int index = 0;
			for (NumberId id : NumberId.values()) {
				if (id.segment() != segment || !onPage(id, yours)) continue;
				panel.child(numberRow(id, yours, width - 12, index++));
			}
			for (int i = index; perRow == 3 && i < most; i++) panel.child(UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW)));
			segments.child(panel);
		}
		return segments;
	}

	// name + box + icon
	private static final int LAYOUT_MIN = 170;

	// heading tip null = none
	private static FlowLayout panel(Sizing width, String heading, List<String> tip) {
		FlowLayout panel = UIContainers.verticalFlow(width, Sizing.content());
		panel.surface(PANEL);
		panel.padding(Insets.of(5, 5, 6, 6));
		panel.gap(1);
		LabelComponent title = label("§7" + heading);
		title.margins(Insets.bottom(2));
		if (tip != null) tip(title, tip);
		panel.child(title);
		panel.child(JournalScreen.divider());
		return panel;
	}

	// saved in config.json since 0.28.0-alpha.42 (review 2.8), by id since alpha.51
	private static boolean open(String id) {
		return !Surveyor.SETTINGS.get().calculator().isFolded(id);
	}

	// click the heading to fold it to just that
	private FlowLayout foldPanel(Sizing width, String id, String heading, List<String> tip) {
		boolean open = open(id);
		FlowLayout panel = UIContainers.verticalFlow(width, Sizing.content());
		panel.surface(PANEL);
		panel.padding(Insets.of(5, 5, 6, 6));
		panel.gap(1);
		FlowLayout head = new HoverFlow(Sizing.fill(100), Sizing.content(), HoverFlow.ROW);
		head.child(label("§7" + (open ? "▼ " : "▶ ") + heading));
		if (open) head.margins(Insets.bottom(2));
		List<String> lines = new ArrayList<>(tip == null ? List.of("§f" + heading) : tip);
		tip(head, lines);
		head.mouseDown().subscribe((event, doubleClick) -> {
			if (event.button() != 0) return false;
			boolean fold = open;
			Surveyor.SETTINGS.change(s -> s.withCalculator(s.calculator().withFolded(id, fold)));
			screen.rebuild(true);
			return true;
		});
		panel.child(head);
		if (open) panel.child(JournalScreen.divider());
		return panel;
	}

	// filled down then across, a gems layouts stay together. crystals last, 1 row per group
	private FlowLayout layoutPanel(YourNumbers yours, int inner, boolean route) {
		ShaftNames names = ShaftNames.defaults();
		FlowLayout panel = route
				? foldPanel(Sizing.fill(100), "routes", "Route blocks per layout", List.of("§fRoute blocks per layout", "§7Gem blocks you break yourself until a layout's",
						"§7route is done. You leave then, even with cold left", "§80 = no route, you mine until you freeze", "§8Click one to type your own"))
				: foldPanel(Sizing.fill(100), "layouts", "Efficiency per layout", List.of("§fEfficiency per layout", "§7Your Efficiency in each shaft layout: some have",
						"§7their gems closer together than others", "§8Click one to type your own"));
		if (!open(route ? "routes" : "layouts")) return panel;
		List<GameData.Layout> layouts = new ArrayList<>();
		List<GameData.Layout> crystals = new ArrayList<>();
		for (GameData.Layout layout : GameData.defaults().layouts()) {
			if (!yours.layouts().containsKey(layout.id())) continue;
			if (!Layouts.crystalGroup(layout)) layouts.add(layout);
			else if (crystals.stream().noneMatch(c -> route || c.group().equals(layout.group()))) crystals.add(layout);
		}
		int plain = layouts.size();
		layouts.addAll(crystals);
		int space = inner - 12;
		int columns = Math.max(1, Math.min(3, (space + GAP) / (LAYOUT_MIN + GAP)));
		int perColumn = (layouts.size() + columns - 1) / columns;
		int columnWidth = (space - (columns - 1) * GAP) / columns;
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		row.gap(GAP);
		FlowLayout column = null;
		int made = 0;
		int i = 0;
		while (i < layouts.size()) {
			String gem = layouts.get(i).gem();
			int end = i;
			// crystals = 1 block
			while (end < layouts.size() && (i >= plain || end < plain && layouts.get(end).gem().equals(gem))) end++;
			// next column if this gem ends further past the even split than it starts short of it
			if (column == null || made < columns && column.children().size() + (end - i) / 2.0 > perColumn) {
				column = UIContainers.verticalFlow(Sizing.fixed(columnWidth), Sizing.content());
				column.gap(1);
				row.child(column);
				made++;
			}
			for (; i < end; i++) {
				column.child(route ? routeRow(layouts.get(i), yours, names, columnWidth, column.children().size())
						: layoutRow(layouts.get(i), yours, names, columnWidth, column.children().size()));
			}
		}
		panel.child(row);
		return panel;
	}

	private FlowLayout layoutRow(GameData.Layout layout, YourNumbers yours, ShaftNames names, int width, int index) {
		YourNumbers.LayoutNum mine = yours.layouts().get(layout.id());
		String name = Layouts.groupName(names, layout, GameData.defaults());
		return row(name, Layouts.format(mine.efficiency().value()), mine.efficiency(), NumberId.EFFICIENCY, Layouts.typedKey(layout), false, width, index,
				layoutTip(name, mine, layout, yours, names));
	}

	private FlowLayout pastPanel(int inner) {
		PastShafts.Check check = Surveyor.GUIDE.cachedPast();
		ShaftNames names = ShaftNames.defaults();
		FlowLayout panel = foldPanel(Sizing.fill(100), "past", "Past shafts", List.of("§fPast shafts", "§7Your newest " + PastShafts.NEWEST + " mined shafts: what the list",
				"§7says for that layout and corpse count, against", "§7what you made. Gems and other drops at today's", "§7prices, corpse loot left out", "§7Shafts with a campfire are left out too",
				"§8Your numbers come from the newest of these, so on", "§8average they match. Look at how far single shafts are off"));
		if (!open("past")) return panel;
		if (check.lines().isEmpty()) {
			panel.child(label("§8No mined shafts yet"));
			return panel;
		}
		double off = check.medianOff();
		int count = check.lines().size();
		// median, said plainly
		panel.child(label((count == 1 ? "§7Your shaft made §f" : "§7Your middle shaft made §f") + Format.percent(Math.abs(off))
				+ (off >= 0 ? " more" : " less") + " §7than the list said" + (count == 1 ? "" : " §8(" + count + " shafts)")));
		int index = 0;
		for (PastShafts.Line line : check.lines()) {
			FlowLayout row = new HoverFlow(Sizing.fill(100), Sizing.fixed(ROW), HoverFlow.ROW);
			row.verticalAlignment(VerticalAlignment.CENTER);
			row.gap(8);
			row.padding(Insets.horizontal(2));
			if (index % 2 == 1) row.surface(Surface.flat(0x08FFFFFF));
			String name = line.entry().shaftId() == null ? "Mineshaft" : names.shaftName(line.entry().shaftId());
			LabelComponent title = label(names.colorCode(line.entry().shaftType()) + name + " §8" + line.looted() + " looted, "
					+ Format.ago(System.currentTimeMillis() - line.entry().enteredAt()));
			title.horizontalSizing(Sizing.expand());
			row.child(title);
			row.child(label("§7List §f" + Coins.format(line.predicted())));
			row.child(label("§7Made §6" + Coins.format(line.made())));
			LabelComponent diff = label((Math.abs(line.off()) > PAST_OFF ? "§e" : "§7") + (line.off() >= 0 ? "+" : "-") + Format.percent(Math.abs(line.off())));
			diff.horizontalSizing(Sizing.fixed(Math.max(MISS_MIN, font().width("-88%") + 4)));
			row.child(diff);
			panel.child(row);
			index++;
		}
		return panel;
	}

	private FlowLayout routeRow(GameData.Layout layout, YourNumbers yours, ShaftNames names, int width, int index) {
		Num num = yours.layouts().get(layout.id()).route();
		String name = Layouts.routeName(names, layout);
		String value = Layouts.formatRoute(num.value());
		List<String> lines = new ArrayList<>();
		lines.add("§f" + name);
		lines.add("§7Gem blocks you break until the route is done");
		lines.add("");
		String soFar = num.tracked() == null ? null
				: "§8Your " + num.basis() + " " + num.unit() + " left early here: " + Layouts.formatRoute(num.tracked());
		switch (num.source()) {
			case SET -> {
				lines.add(sourced(Source.SET, value));
				if (soFar != null) lines.add(soFar);
				lines.add(UNDO);
			}
			case TRACKED -> {
				lines.add(sourced(Source.TRACKED, value + " §8" + basis(num, false)));
				lines.add("§8The newest " + Layouts.LAST_SHAFTS + " you left early here, whatever the range,");
				lines.add("§8or more if you broke more before the cold");
			}
			case START -> {
				lines.add(sourced(Source.START, value));
				lines.add("§8No limit, you mine until you freeze");
				lines.add("§8Yours after " + Layouts.MIN_ROUTE_SHAFTS + " shafts here you leave with cold left,");
				lines.add("§8each with " + Format.percent(Layouts.ROUTE_FLOOR) + " of this route or more");
				if (soFar != null) lines.add(soFar);
			}
			default -> {
				lines.add(sourced(Source.CALCULATED, value));
				lines.add("§8From the routes players use, simulated,");
				lines.add("§8or more if you broke more here");
				lines.add("§8Yours after " + Layouts.MIN_ROUTE_SHAFTS + " shafts here you leave with cold left,");
				lines.add("§8each with " + Format.percent(Layouts.ROUTE_FLOOR) + " of this route or more");
				if (soFar != null) lines.add(soFar);
			}
		}
		ShaftModel.Guide worth = guide();
		ShaftModel.Row row = worth == null ? null : worth.layouts().get(layout.id());
		// crystals: 1 route, each gem at its own pace
		if (row != null && num.value() > 0 && !Layouts.crystalGroup(layout)) {
			double inside = row.lapis().getFirst().seconds();
			lines.add(inside < worth.freeze() - 1 ? "§7Done after §f" + NumberId.FREEZE.format(inside) + "§7, you freeze at " + NumberId.FREEZE.format(worth.freeze())
					: "§7You freeze before it is done");
		}
		return row(name, value, num, Layouts::parseRoute, "a block count, like 784", Layouts.routeKey(layout), false, false, width, index, lines);
	}

	private static boolean onPage(NumberId id, YourNumbers yours) {
		return id.onPage(yours.num(id).source() == Source.SET);
	}

	// "The route's: 70.9% × your 98%", level not his = just the route
	private static String routeLine(YourNumbers.LayoutNum mine, YourNumbers yours) {
		Num level = yours.level(mine);
		String route = "§8The route players use: " + Layouts.format(mine.preset());
		return level == null || level.source() != Source.TRACKED ? route + " at your ticks" : route + " × your " + Format.percent(level.value());
	}

	private static List<String> layoutTip(String name, YourNumbers.LayoutNum mine, GameData.Layout layout, YourNumbers yours, ShaftNames names) {
		Num num = mine.efficiency();
		NumberId id = NumberId.EFFICIENCY;
		List<String> lines = new ArrayList<>();
		lines.add("§f" + name);
		lines.add("§7Your Efficiency in this layout, as the HUD");
		lines.add("§7shows it in a shaft");
		lines.add("");
		String value = Layouts.format(num.value());
		String soFar = num.tracked() == null ? null
				: "§8Your " + num.basis() + " " + num.unit() + " here: " + Layouts.format(num.tracked());
		switch (num.source()) {
			case SET -> {
				lines.add(sourced(Source.SET, value));
				if (soFar != null) lines.add(soFar);
				lines.add(UNDO);
			}
			case TRACKED -> {
				lines.add(sourced(Source.TRACKED, value + " §8" + basis(num, false)));
				if (mine.preset() != null && num.basis() < Layouts.LAST_SHAFTS) {
					lines.add("§8Your shafts here: " + Layouts.format(num.tracked()) + ", the route's for you: " + Layouts.format(yours.scaled(mine)));
					lines.add("§8Each shaft counts 1 of " + Layouts.LAST_SHAFTS + ", the route's fills the rest");
					lines.add(routeLine(mine, yours));
				} else {
					lines.add("§8Your newest " + Layouts.LAST_SHAFTS + " shafts here, whatever the range");
				}
			}
			default -> {
				lines.add(sourced(Source.CALCULATED, value));
				boolean typed = yours.num(id).source() == Source.SET;
				if (mine.preset() != null) {
					lines.add(routeLine(mine, yours));
					if (typed) lines.add("§8Scaled to the Efficiency you set");
					else if (yours.level(mine) != null && yours.level(mine).source() == Source.TRACKED) lines.add("§8Your " + Format.percent(yours.level(mine).value())
							+ ": how your mined shafts compare with their routes");
				} else {
					lines.add("§8" + (typed ? "The Efficiency you set" : "Your Efficiency over all layouts") + ", at this gem's ticks");
				}
				if (typed) lines.add("§8Undo the Efficiency you set to use tracked ones");
				else lines.add("§8Tracked once you mine a shaft here");
				if (soFar != null) lines.add(soFar);
			}
		}
		if (Layouts.crystalGroup(layout)) {
			List<String> gems = GameData.defaults().layouts().stream().filter(l -> l.group().equals(layout.group())).map(l -> names.name(l.gem())).toList();
			lines.add("§8One map: " + String.join(", ", gems));
			return lines;
		}
		String gem = names.name(layout.gem());
		lines.add(mine.gemShafts() >= Layouts.MIN_GEM_SHAFTS ? "§8" + mine.seen() + " of your " + mine.gemShafts() + " " + gem + " shafts"
				: "§8Counted as " + Format.percent(mine.weight()) + " of " + gem + " shafts until you have " + Layouts.MIN_GEM_SHAFTS);
		return lines;
	}

	private FlowLayout numberRow(NumberId id, YourNumbers yours, int width, int index) {
		Num num = yours.num(id);
		List<String> tip = rowTip(id, num, yours);
		boolean ranged = Learner.followsRange(id, num.source(), minedShafts());
		if (ranged) tip.add("§8Follows the range at the top");
		String name = id.displayName();
		// the spawn gem tile named it, now this does (review 11-27)
		if (id == NumberId.SPAWN_GEM) {
			ShaftNames names = ShaftNames.defaults();
			String gem = yours.spawnGem();
			boolean picked = Surveyor.SETTINGS.get().calculator().spawnGem() != null;
			// after the description
			int at = tip.indexOf("");
			tip.add(at++, gem == null ? "§8No spawn gem mined in this range"
					: "§7" + id.format(num.value()) + " of your shafts are " + names.colorCode(gem) + names.name(gem));
			tip.add(at, picked ? "§eSpawn gem picked by you, pick Tracked to undo" : "§8Click the gem to pick your own");
			ButtonComponent button = gemButton(gem);
			FlowLayout row = row(name, id.format(num.value()), num, id.typeable() ? id : null, Fiesta.typedKey(id, yours.fiesta().now()), false, ranged,
					width - button.horizontalSizing().get().value - 4, index, tip);
			row.child(1, button);
			return row;
		}
		return row(name, id.format(num.value()), num, id.typeable() ? id : null, Fiesta.typedKey(id, yours.fiesta().now()), yours.open(id) != null,
				ranged, width, index, tip);
	}

	// widest gem so it doesnt jump
	private ButtonComponent gemButton(String gem) {
		ShaftNames names = ShaftNames.defaults();
		Font font = Minecraft.getInstance().font;
		List<String> labels = new ArrayList<>(List.of("Tracked"));
		for (GameData.Gem g : GameData.defaults().gems()) labels.add(names.name(g.code()));
		// gem colour like the list (player review 12-04), picked or not is in the tip
		String text = gem == null ? "§fTracked" : names.colorCode(gem) + names.name(gem);
		ButtonComponent button = PackButton.button(Component.literal(text + Dropdown.ARROW), b -> screen.dropdown.toggle(GEMS, b, () -> gemList(b)));
		button.horizontalSizing(Sizing.fixed(Dropdown.buttonWidth(font, labels, 10)));
		button.verticalSizing(Sizing.fixed(ROW - 1));
		return button;
	}

	private UIComponent gemList(UIComponent button) {
		ShaftNames names = ShaftNames.defaults();
		Font font = Minecraft.getInstance().font;
		String picked = Surveyor.SETTINGS.get().calculator().spawnGem();
		List<String[]> items = new ArrayList<>();
		items.add(new String[]{null, Dropdown.itemText("Tracked", picked == null, true)});
		List<GameData.Gem> spawn = GameData.defaults().spawnGems();
		for (GameData.Gem g : GameData.defaults().gems()) {
			// old pick from before the list was cut, stays till changed
			if (!spawn.contains(g) && !g.code().equals(picked)) continue;
			items.add(new String[]{g.code(), Dropdown.itemText(names.name(g.code()), g.code().equals(picked), false, names.colorCode(g.code()))});
		}
		int listWidth = Dropdown.width(button.width(), font, items.stream().map(item -> item[1]).toList());
		FlowLayout list = UIContainers.verticalFlow(Sizing.content(), Sizing.content());
		for (String[] item : items) {
			String code = item[0];
			list.child(Dropdown.item(Sizing.fixed(listWidth), Dropdown.ITEM, item[1], () -> {
				screen.dropdown.close();
				if (!java.util.Objects.equals(code, picked)) Surveyor.SETTINGS.change(s -> s.withCalculator(s.calculator().withSpawnGem(code)));
				screen.rebuild(true);
			}));
		}
		return Dropdown.under(list, items.size(), listWidth, Dropdown.Anchor.of(button), screen.height, JournalScreen.PADDING);
	}

	// parseAs null = not typeable, plain text. doubt = grey ? after the number
	private FlowLayout row(String name, String text, Num num, NumberId parseAs, String key, boolean doubt, int width, int index, List<String> tip) {
		return row(name, text, num, parseAs, key, doubt, false, width, index, tip);
	}

	private FlowLayout row(String name, String text, Num num, NumberId parseAs, String key, boolean doubt, boolean ranged, int width, int index,
			List<String> tip) {
		return row(name, text, num, parseAs == null ? null : (java.util.function.Function<String, Double>) parseAs::parse,
				parseAs == null ? null : parseAs.hint(), key, doubt, ranged, width, index, tip);
	}

	// ranged = the range mark after the name
	private FlowLayout row(String name, String text, Num num, java.util.function.Function<String, Double> parseAs, String hint, String key, boolean doubt,
			boolean ranged, int width, int index, List<String> tip) {
		FlowLayout row = new HoverFlow(Sizing.fill(100), Sizing.fixed(ROW), HoverFlow.ROW);
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.gap(4);
		row.padding(Insets.horizontal(2));
		if (index % 2 == 1) row.surface(Surface.flat(0x08FFFFFF));
		int box = box();
		LabelComponent title = label(clip(name, width - box - ICON_SLOT - 14 - (ranged ? ICON + RANGE_GAP : 0)));
		if (ranged) {
			// name + mark in one child, the spawn gem row adds at index 1
			FlowLayout head = UIContainers.horizontalFlow(Sizing.expand(), Sizing.content());
			head.gap(RANGE_GAP);
			head.verticalAlignment(VerticalAlignment.CENTER);
			head.child(title);
			head.child(rangeMark());
			row.child(head);
		} else {
			title.horizontalSizing(Sizing.expand());
			row.child(title);
		}
		String bad = parseAs == null ? null : unread.get(key);
		// plain text, a box only for the one being typed or one it couldnt read (review 1.1, nick 12-03)
		boolean asBox = parseAs != null && (key.equals(editingKey) || bad != null);
		if (parseAs != null && !asBox) {
			LabelComponent value = label((num.source() == Source.SET ? "§e" : "§f") + text + (doubt ? " §8?" : ""));
			// edit box text starts 4 px in, so it doesnt jump on click
			value.margins(Insets.left(4));
			value.horizontalSizing(Sizing.fixed(box - 4));
			ScreenParts.clickable(value, "guide edit", () -> edit(key));
			row.child(value);
			row.mouseDown().subscribe((event, doubleClick) -> {
				if (event.button() != 1 || num.source() != Source.SET) return false;
				reset(key);
				return true;
			});
		} else if (parseAs != null) {
			TextBoxComponent field = UIComponents.textBox(Sizing.fixed(box));
			field.verticalSizing(Sizing.fixed(ROW - 1));
			field.setMaxLength(12);
			field.text(bad != null ? bad : text);
			// argb in 26.2, w/o alpha its invisible. trust me
			field.setTextColor(bad != null ? 0xFFFF5555 : num.source() == Source.SET ? 0xFFFFFF55 : 0xFFFFFFFF);
			fields.add(new Field(parseAs, key, field, field.getValue()));
			row.child(doubt && bad == null ? doubt(field, text) : field);
			row.mouseDown().subscribe((event, doubleClick) -> {
				if (event.button() != 1 || num.source() != Source.SET && bad == null) return false;
				// unread text goes first, a 2nd right-click undoes the number
				if (bad != null) dropUnread(key);
				else reset(key);
				return true;
			});
		} else {
			LabelComponent value = label("§7" + text);
			value.horizontalSizing(Sizing.fixed(box));
			row.child(value);
		}
		UIComponent mark = iconSlot(num.source());
		row.child(mark);
		if (bad != null) {
			tip = new ArrayList<>(tip);
			tip.add(0, "§cCan't read \"" + bad + "\"");
			tip.add(1, "§7Takes " + hint);
			tip.add(2, "§8Empty it or right-click to put the number back");
			tip.add(3, "");
		}
		tip(row, tip);
		if (parseAs != null && num.source() == Source.SET) {
			ScreenParts.clickable(mark, "guide undo", () -> reset(key));
			ScreenParts.applyTooltip(mark, List.of(Component.literal("§fClick to undo")));
		}
		return row;
	}

	// like the not measured ? on a gem, gone while u type (your-numbers-design.md 4.4)
	private static UIComponent doubt(TextBoxComponent field, String text) {
		FlowLayout wrap = new FlowLayout(Sizing.content(), Sizing.content(), FlowLayout.Algorithm.HORIZONTAL) {
			@Override
			public void draw(OwoUIGraphics graphics, int mouseX, int mouseY, float partialTicks, float delta) {
				super.draw(graphics, mouseX, mouseY, partialTicks, delta);
				if (field.isFocused() || !field.getValue().equals(text)) return;
				// edit box text starts 4 px in
				graphics.text(font(), "?", field.x() + 4 + font().width(text) + 3, field.y() + (field.height() - 8) / 2, 0xFF555555, true);
			}
		};
		wrap.child(field);
		return wrap;
	}

	private static int box() {
		int widest = 0;
		for (String sample : BOX_SAMPLES) widest = Math.max(widest, font().width(sample));
		// edit box keeps 4 px each side
		return Math.max(BOX_MIN, widest + 10);
	}

	// wider than the mark so its easy to click
	private static UIComponent iconSlot(Source source) {
		FlowLayout slot = UIContainers.horizontalFlow(Sizing.fixed(ICON_SLOT), Sizing.fixed(ROW));
		slot.horizontalAlignment(HorizontalAlignment.CENTER);
		slot.verticalAlignment(VerticalAlignment.CENTER);
		slot.child(icon(source));
		return slot;
	}

	// one line if all 3 share the older shafts
	private static List<String> stateLines(NumberId id, YourNumbers.PerState fiesta) {
		List<String> lines = new ArrayList<>();
		Map<Fiesta.State, YourNumbers.StateNum> states = fiesta.of(id);
		if (states.values().stream().allMatch(YourNumbers.StateNum::pool)) {
			Num num = states.get(Fiesta.State.NONE).num();
			lines.add("§fEvery Fiesta state §f" + id.format(num.value()) + " §8tracked " + basis(num, true));
			lines.add("§8Older shafts don't say if the Fiesta was on");
			return lines;
		}
		for (Fiesta.State state : Fiesta.State.values()) {
			YourNumbers.StateNum stateNum = states.get(state);
			Num num = stateNum.num();
			String colour = state == fiesta.now() ? "§f" : "§7";
			String how = switch (num.source()) {
				case SET -> "set by you";
				case TRACKED -> "tracked " + basis(num, stateNum.pool());
				case START -> "starting value";
				case CALCULATED -> "scaled from " + stateNum.from().displayName();
			};
			lines.add(colour + state.displayName() + " " + colour + id.format(num.value()) + " §8" + how);
		}
		return lines;
	}

	// when scaled turns into ur own
	private static String ownOnce(NumberId id, Fiesta.State state) {
		String with = switch (state) {
			case NONE -> "without the Fiesta";
			case COLE -> "with the Fiesta on";
			case FLASK -> "with the Fiesta and a flask";
		};
		return (id == NumberId.COINS_PER_SPAWN ? "Your own after " + Learner.MIN_SPAWNS + " spawns " : "Your own once you mine a shaft ") + with;
	}

	private List<String> rowTip(NumberId id, Num num, YourNumbers yours) {
		YourNumbers.PerState fiesta = yours.fiesta();
		List<String> lines = new ArrayList<>();
		lines.add("§f" + id.displayName());
		lines.addAll(wrap("§7", id.description()));
		// campfire adds was its own row till 0.28.0-alpha.41
		if (id == NumberId.FREEZE) {
			lines.add("§7A campfire adds §f" + NumberId.CAMPFIRE.format(yours.num(NumberId.CAMPFIRE).value()) + "§7, a 2nd less:");
			lines.add("§7your Cold builds faster later on");
		}
		lines.add("");
		String value = id.format(num.value());
		if (fiesta.of(id) != null && fiesta.now() != null) {
			lines.addAll(stateLines(id, fiesta));
			if (num.source() == Source.CALCULATED) lines.add("§8" + ownOnce(id, fiesta.now()));
			if (num.source() == Source.SET) {
				if (num.tracked() != null) lines.add(sourced(Source.TRACKED, id.format(num.tracked()) + " §8" + basis(num, false)));
				lines.add(UNDO);
			}
			return lines;
		}
		if (fiesta.of(id) != null) lines.add("§8Fiesta unknown, all your shafts together");
		if (id == NumberId.EFFICIENCY && num.source() != Source.START) {
			lines.add("§8Over every layout. Each layout has its own,");
			lines.add("§8under Efficiency per layout");
			Num level = yours.level();
			if (level != null && level.source() == Source.TRACKED) {
				lines.add("§8One you mined under " + Layouts.LAST_SHAFTS + " times leans on its route,");
				lines.add("§8scaled to you: " + Format.percent(level.value()) + " of the route's");
			}
		}
		YourNumbers.Mixed mix = num.mixed();
		switch (num.source()) {
			case SET -> {
				lines.add(sourced(Source.SET, value));
				// mixed: what undo gives
				if (num.tracked() != null) lines.add(sourced(Source.TRACKED, id.format(mix != null ? mix.value(num) : num.tracked()) + " §8" + basis(num, false)));
				lines.add(UNDO);
			}
			case TRACKED -> {
				lines.add(sourced(Source.TRACKED, value + " §8" + basis(num, false)));
				if (mix != null && num.tracked() != null) {
					lines.add("§8Yours " + id.format(num.tracked()) + " " + basis(num, false) + ",");
					lines.add("§8the starting value " + id.format(mix.start()) + " fills the rest until " + mix.full());
				}
				if (id.sample() == NumberId.Sample.EVERY_SHAFT) lines.add("§8From every shaft you have, whatever the range");
				FreezeClock.Prior cold = num.cold();
				if (cold != null) {
					lines.add("§8" + (minedShafts() > 0 ? "Your newest" : "Your") + " shafts that got cold enough:");
					lines.add("§8" + cold.mix());
				} else if (id.sample() == NumberId.Sample.MINED && minedShafts() > 0) {
					lines.add("§8Your newest mined shafts, whatever the range");
				}
			}
			case START -> {
				lines.add(sourced(Source.START, value));
				// a known spawn gem starts at the last block rule (your-numbers-design.md 4.5)
				lines.add("§8" + (id == NumberId.SPAWN_GEM && yours.spawnGem() != null ? "The last block you mine makes its gem's shaft this likely"
						: startHint(id)));
			}
			case CALCULATED -> {
				lines.add(sourced(Source.CALCULATED, value));
				YourNumbers.Open open = yours.open(id);
				if (open != null) {
					YourNumbers.Speed speed = yours.speed();
					String low = Format.number(Math.round(speed.low()));
					lines.add("§7" + open.text());
					lines.add("§8Your speed is " + (Double.isInfinite(speed.high()) ? "over " + low : "between " + low + " and "
							+ Format.number(Math.round(speed.high()))));
					lines.add("§8Mine one " + YourNumbers.Open.gems(id) + " shaft to know");
					break;
				}
				KeyLoot keyLoot = Surveyor.SETTINGS.get().calculator().keyLoot();
				lines.add("§8" + switch (id) {
					case CAMPFIRE -> "From your freeze time";
					case KEY_LOOT -> keyLoot == KeyLoot.PRISTINE_ONLY ? "Pristine only (Settings, Journal)"
							: keyLoot == KeyLoot.COMMON ? "The wiki's common drops at your prices" : "The wiki's average at your prices";
					default -> "From your ticks on the gems you mined";
				});
				if (id == NumberId.KEY_LOOT && keyLoot != KeyLoot.PRISTINE_ONLY) {
					lines.addAll(otherKeyLoot(yours, keyLoot == KeyLoot.COMMON));
				}
				if (id == NumberId.KEY_LOOT && num.tracked() != null) {
					lines.add("§aYour own §f" + id.format(num.tracked()) + " §8" + basis(num, false));
				}
			}
		}
		return lines;
	}

	// the other wiki figure, so a high average reads right. none w/o prices
	private static List<String> otherKeyLoot(YourNumbers yours, boolean common) {
		PriceRules rules = Surveyor.MONEY.rules();
		if (rules == null) return List.of();
		String value = NumberId.KEY_LOOT.format(LiveGuide.wiki(rules, yours.get(NumberId.EXTRA_ROLL), !common));
		return common ? List.of("§8With rare drops §f" + value) : List.of("§8Most corpses give about §f" + value, "§8Rare drops lift the average");
	}

	private static String startHint(NumberId id) {
		if (id.sample() == NumberId.Sample.TYPED_ONLY) return "Not tracked, type your own";
		return switch (id) {
			case FREEZE -> "Tracked once you freeze or leave a shaft at " + FreezeClock.MIN_EXIT_COLD + "❄ or more";
			case PRISTINE_PER_CORPSE -> "Tracked once you mine with the Pet widget in /tab";
			default -> "Tracked once you have enough shafts";
		};
	}

	// "§eSet by you §f1:44"
	private static String sourced(Source source, String value) {
		return source.mark().line() + " §f" + value;
	}

	// older = saved before fiesta was
	private static String basis(Num num, boolean older) {
		if (num.basis() == 0) return "";
		return "from " + num.basis() + (older ? " older " : " ") + num.unit();
	}

	// a span, grey like the range word. display choice
	private static final int[] RANGE_MARK = Mark.rects(".....", "#...#", "#####", "#...#", ".....");
	private static final int RANGE_GAP = 3;

	static UIComponent rangeMark() {
		return icon(RANGE_MARK, 0xFFAAAAAA);
	}

	// drawn, pack fonts can lose a glyph
	static UIComponent icon(Source source) {
		return icon(source.mark());
	}

	static UIComponent icon(Mark mark) {
		return icon(mark.rects(), mark.argb());
	}

	// rects = x0, y, x1 per run, from Mark.rects
	private static UIComponent icon(int[] rects, int argb) {
		FlowLayout icon = UIContainers.horizontalFlow(Sizing.fixed(ICON), Sizing.fixed(ICON));
		icon.surface((graphics, c) -> {
			for (int i = 0; i < rects.length; i += 3) graphics.fill(c.x() + rects[i], c.y() + rects[i + 1], c.x() + rects[i + 2], c.y() + rects[i + 1] + 1, argb);
		});
		return icon;
	}

	// that one value becomes a box, focused after the rebuild
	private void edit(String key) {
		editingKey = key;
		refocus = key;
		screen.rebuild(true);
	}

	private void dropUnread(String key) {
		// only its own box, the others still save what was typed
		fields.removeIf(f -> f.key.equals(key));
		unread.remove(key);
		screen.rebuild(true);
	}

	private void reset(String key) {
		// else saveTyped puts unsaved text back. only its own box
		fields.removeIf(f -> f.key.equals(key));
		unread.remove(key);
		Surveyor.SETTINGS.change(s -> s.withCalculator(s.calculator().withTyped(key, null)));
		screen.rebuild(true);
	}

	// boxes on screen, saveTyped lets go of them
	boolean hasFields() {
		return !fields.isEmpty();
	}

	// bad text stays in the box in red, empty puts the number back
	void saveTyped() {
		for (Field field : fields) {
			String text = field.box.getValue();
			if (text.equals(field.shown)) continue;
			if (text.isBlank()) {
				unread.remove(field.key);
				continue;
			}
			Double value = field.parse.apply(text);
			if (value == null) {
				unread.put(field.key, text);
				continue;
			}
			unread.remove(field.key);
			Surveyor.SETTINGS.change(s -> s.withCalculator(s.calculator().withTyped(field.key, value)));
		}
		fields.clear();
	}

	// caxton scrolls 1st letter out at 0 width. once per build, boxes are laid out by then
	void rehome() {
		if (!needsRehome) return;
		needsRehome = false;
		for (Field field : fields) {
			if (!field.box.isFocused()) ScreenParts.rehome(field.box);
		}
	}

	// caxton cancels onValueChange, poll
	void poll() {
		for (Field field : fields) {
			boolean focused = field.box.isFocused();
			if (field.wasFocused && !focused) {
				// clicked from one box to the next: the new one gets focus back after the rebuild
				refocus = fields.stream().filter(f -> f.box.isFocused()).map(f -> f.key).findFirst().orElse(null);
				// clicked away = back to plain text
				editingKey = refocus;
				screen.rebuild(true);
				return;
			}
			field.wasFocused = focused;
		}
	}

	// after the build is on screen, focus needs the root
	void refocus(FocusHandler focus) {
		String key = refocus;
		refocus = null;
		if (key == null || focus == null) return;
		for (Field field : fields) {
			if (!field.key.equals(key)) continue;
			// owo only sets an EditBox focused on keyboard cycle
			focus.focus(field.box, UIComponent.FocusSource.KEYBOARD_CYCLE);
			field.wasFocused = true;
			return;
		}
	}

	// enter + esc save and let go. true = handled
	boolean enter() {
		for (Field field : fields) {
			if (field.box.isFocused()) {
				editingKey = null;
				screen.rebuild(true);
				return true;
			}
		}
		return false;
	}


	private static String clip(String text, int max) {
		return ScreenParts.clip(font(), text, Math.max(10, max));
	}

	private static Font font() {
		return Minecraft.getInstance().font;
	}

	// tooltips dont wrap
	static List<String> wrap(String color, String text) {
		return ScreenParts.wrap(font(), TIP_WIDTH, color, text);
	}
}
