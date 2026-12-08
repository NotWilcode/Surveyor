package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.List;

import io.wispforest.owo.ui.component.BoxComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.mining.Efficiency;
import dev.skysurveyor.screen.TableColumns.Column;
import dev.skysurveyor.settings.SettingsList;

import static dev.skysurveyor.screen.ScreenParts.label;

final class JournalTable {
	// display choices
	static final int ROW_HEIGHT = 12;
	static final int COLUMN_GAP = 6;
	static final int SPAWN_BAR = 26;
	// gap + the glyph
	static final int PLUS_ROOM = 9;
	private static final Color GREEN = Color.ofArgb(0xCC55FF55);
	private static final Color GREY = Color.ofArgb(0xCC777777);
	// null = played order, not saved
	private static String shaftSort;
	private static boolean shaftSortFlipped;

	private final Font font;
	private final Runnable rebuild;
	// of the table built last, for the title drag
	private final List<Title> titles = new ArrayList<>();

	record Title(String key, FlowLayout view) {
	}

	JournalTable(Font font, Runnable rebuild) {
		this.font = font;
		this.rebuild = rebuild;
	}

	// the + only where its room is spare, never costs a column
	static TableColumns.Fit fit(List<Column> columns, List<String> defaults, int available) {
		TableColumns.Fit fit = TableColumns.fitAll(columns, defaults, available, COLUMN_GAP);
		if (!hasPlusRoom(fit)) return fit;
		TableColumns.Fit narrower = TableColumns.fitAll(columns, defaults, available - PLUS_ROOM, COLUMN_GAP);
		return new TableColumns.Fit(narrower.columns(), fit.dropped(), fit.need(), fit.available());
	}

	static boolean hasPlusRoom(TableColumns.Fit fit) {
		return fit.available() - TableColumns.needed(fit.columns(), COLUMN_GAP) >= PLUS_ROOM;
	}

	// pack fonts are wider, measure
	List<Column> measured(List<Column> columns, String key, List<String> texts) {
		return measured(columns, key, widest(texts));
	}

	Column measure(Column column, int widest) {
		return TableColumns.measure(column, Math.max(widest, font.width(column.title())));
	}

	List<Column> measured(List<Column> columns, String key, int widest) {
		return columns.stream().map(c -> c.key().equals(key) ? TableColumns.measure(c, Math.max(widest, font.width(c.title()))) : c).toList();
	}

	int barCellWidth(List<String> texts) {
		return widest(texts) + 3 + SPAWN_BAR;
	}

	int widest(List<String> texts) {
		return texts.stream().mapToInt(font::width).max().orElse(0);
	}

	// display row -> entry index
	static int[] shaftOrder(List<JournalEntry> shafts, List<Double> coins, List<Column> columns) {
		return TableColumns.shaftOrder(shafts, coins, TableColumns.shownSort(shaftSort, columns), shaftSortFlipped,
				Surveyor.MONEY.settings().metalTierUsed().tier());
	}

	// caller owns rows scroll, so it can keep it. edit null = no way in from here (its open)
	FlowLayout panel(List<Column> columns, KeptScroll rows, boolean sortable, Runnable edit, boolean plus) {
		FlowLayout table = UIContainers.verticalFlow(Sizing.expand(), Sizing.fill(100));
		table.surface(ScreenParts.PANEL);
		table.padding(Insets.of(5));
		FlowLayout header = tableRow();
		titles.clear();
		for (Column column : columns) {
			List<Component> tips = headerTips(column, sortable);
			FlowLayout cell = sortable ? sortHeader(column) : plainHeader(column);
			// both, so whole cell shows it
			if (tips != null) ScreenParts.applyTooltip(cell, tips);
			cell.mouseDown().subscribe((event, doubleClick) -> {
				if (event.button() == 1 && edit != null) edit.run();
				else if (event.button() == 0 && sortable) sortShafts(column.key());
				else return false;
				return true;
			});
			titles.add(new Title(column.key(), cell));
			header.child(cell);
		}
		if (plus && edit != null) header.child(plusButton(edit));
		table.child(header);
		table.child(JournalScreen.divider());
		rows.margins(Insets.top(2));
		rows.tag("table");
		table.child(rows);
		return table;
	}

	private static FlowLayout plusButton(Runnable edit) {
		FlowLayout plus = new HoverFlow(Sizing.fixed(PLUS_ROOM - 3), Sizing.fixed(ROW_HEIGHT), HoverFlow.SMALL);
		plus.margins(Insets.left(3 - COLUMN_GAP));
		plus.verticalAlignment(VerticalAlignment.CENTER);
		plus.horizontalAlignment(HorizontalAlignment.CENTER);
		plus.child(label("§7+"));
		ScreenParts.applyTooltip(plus, List.of(Component.literal("§fChange columns")));
		ScreenParts.clickable(plus, "change columns", edit);
		return plus;
	}

	private static FlowLayout plainHeader(Column column) {
		FlowLayout cell = UIContainers.horizontalFlow(Sizing.fixed(column.total()), Sizing.fixed(ROW_HEIGHT));
		cell.verticalAlignment(VerticalAlignment.CENTER);
		cell.child(cell(column, "§7" + column.title()));
		return cell;
	}

	// every column, the footer says hover one
	private static List<Component> headerTips(Column column, boolean shafts) {
		String underRate = "- under " + JournalStats.MIN_RATE_MILLIS / 60_000 + " minutes";
		List<String> lines = switch (column.key()) {
			case "date", "start" -> List.of("When the session started");
			case "length" -> List.of("From its start to your last shaft or mining", "Breaks included");
			case "shafts" -> List.of("Shafts you finished");
			case "spawn" -> shafts ? List.of("Mining time until the shaft spawned", "Bar: against the slowest in this session",
					"Green when faster than your all-time avg") : List.of("Mining time per shaft you spawned", "Only mining in the Dwarven Mines counts",
							"Bar: against the slowest listed", "Green when faster than your all-time avg");
			case "rate" -> List.of("Shafts per hour, breaks left out", underRate);
			case "powder" -> List.of("Glacite Powder from shafts", "Corpse loot plus the bonus for leaving");
			case "lapis" -> List.of("Lapis corpses looted");
			case "coins" -> shafts ? List.of("Net coins from this shaft", "Keys and campfires taken off")
					: List.of("Net coins from shafts and from mining outside them", "Keys and campfires taken off");
			case "coinRate" -> List.of("Coins per hour, breaks left out", underRate);
			case "number" -> List.of("The order you entered them in");
			case "shaft" -> List.of("Type, then its layout: 1, 2 or crystal", "The details show the scoreboard's id");
			case "time" -> List.of("When you entered");
			case "inside" -> List.of("Time from entering to leaving");
			case "corpses" -> List.of("Looted / in the shaft", "L Lapis, U Umber, T Tungsten, V Vanguard");
			case "mined" -> shafts ? List.of("Gems in Fine, metal as " + SettingsList.label(Surveyor.MONEY.settings().metalTierUsed()))
					: List.of("Shafts you mined", "A whole shaft of mining on its own gem");
			case "perShaft" -> List.of("Coins per shaft, from shafts only");
			case "eff" -> List.of("Blocks you broke against nonstop mining", "From your first gem block, no Gemstone Spread",
					"Under " + Efficiency.MIN_BLOCKS + " blocks shows -");
			case "campfire" -> List.of("Campfires you placed, with your Cold at each");
			case "exit" -> List.of("How you left: by the exit, warped out or frozen");
			case "mayhem" -> List.of("Your Mineshaft Mayhem buff in this shaft");
			case "cold" -> List.of("Your Cold when you left");
			case "pristine" -> List.of("Pristine procs while you mined here");
			case "scrap" -> List.of("Suspicious Scrap you found");
			case "blocks" -> List.of("Gem blocks you broke, as Efficiency counts them", "- before 0.26.0 or without mining");
			case "boost" -> List.of("Share of those blocks you broke in boost", "- before 0.27.0");
			default -> null;
		};
		if (lines == null) return null;
		List<Component> tips = new ArrayList<>();
		tips.add(Component.literal("§f" + column.title()));
		lines.forEach(line -> tips.add(Component.literal("§7" + line)));
		return tips;
	}

	private FlowLayout sortHeader(Column column) {
		FlowLayout cell = new HoverFlow(Sizing.fixed(column.total()), Sizing.fixed(ROW_HEIGHT), HoverFlow.ROW);
		cell.verticalAlignment(VerticalAlignment.CENTER);
		String text = "§7" + column.title();
		if (column.key().equals(shaftSort)) {
			String arrow = TableColumns.ascending(column.key(), shaftSortFlipped) ? "▲" : "▼";
			text = "§f" + column.title();
			for (String gap : List.of(" ", "")) {
				String withArrow = column.right() ? "§f" + arrow + gap + column.title() : "§f" + column.title() + gap + arrow;
				if (font.width(withArrow) <= column.total()) {
					text = withArrow;
					break;
				}
			}
		}
		cell.child(cell(column, text));
		return cell;
	}

	List<Title> titles() {
		return titles;
	}

	// 3rd click = played order
	void sortShafts(String key) {
		if (!key.equals(shaftSort)) {
			shaftSort = key;
			shaftSortFlipped = false;
		} else if (!shaftSortFlipped) {
			shaftSortFlipped = true;
		} else {
			shaftSort = null;
		}
		rebuild.run();
	}

	static LabelComponent cell(Column column, String text) {
		LabelComponent label = label(text);
		label.horizontalSizing(Sizing.fixed(column.total()));
		if (column.right()) label.horizontalTextAlignment(HorizontalAlignment.RIGHT);
		return label;
	}

	// slowest = full bar. green = faster than ur all-time avg, grey slower (nick 12-03)
	static FlowLayout barCell(Column column, Long millis, long slowest, Long average) {
		FlowLayout cell = UIContainers.horizontalFlow(Sizing.fixed(column.total()), Sizing.content());
		cell.verticalAlignment(VerticalAlignment.CENTER);
		cell.gap(3);
		if (millis == null) {
			cell.child(label("§8-"));
			return cell;
		}
		LabelComponent text = label(JournalScreen.spawnCell(millis));
		text.horizontalSizing(Sizing.fixed(column.width() - SPAWN_BAR - 3));
		cell.child(text);
		int barMax = SPAWN_BAR + column.extra();
		BoxComponent bar = UIComponents.box(Sizing.fixed(Math.max(1, (int) (barMax * millis / Math.max(1, slowest)))), Sizing.fixed(3));
		bar.fill(true);
		bar.color(average == null || millis < average ? GREEN : GREY);
		cell.child(bar);
		return cell;
	}

	static FlowLayout tableRow() {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW_HEIGHT));
		row.padding(Insets.horizontal(2));
		row.gap(COLUMN_GAP);
		row.verticalAlignment(VerticalAlignment.CENTER);
		return row;
	}
}
