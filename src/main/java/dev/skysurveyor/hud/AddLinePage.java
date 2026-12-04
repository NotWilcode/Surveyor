package dev.skysurveyor.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import dev.skysurveyor.hud.EditorParts.Chip;
import dev.skysurveyor.hud.EditorParts.HoverRow;
import dev.skysurveyor.hud.HudLayout.Box;
import dev.skysurveyor.hud.HudLayout.Line;

import static dev.skysurveyor.hud.EditorParts.CHOICE;
import static dev.skysurveyor.hud.EditorParts.RANGE_TEXT;
import static dev.skysurveyor.hud.EditorParts.button;
import static dev.skysurveyor.hud.EditorParts.section;
import static dev.skysurveyor.hud.EditorParts.spacer;
import static dev.skysurveyor.screen.ScreenParts.label;
import static dev.skysurveyor.screen.ScreenParts.strip;

final class AddLinePage {
	// display choice
	private static final int PERIOD_INDENT = 8;
	private static final int PERIOD_GAP = 3;

	private static final Identifier SEARCH_ICON = EditorParts.icon("search_icon");

	private final EditHudScreen screen;
	private final List<UIComponent> tipped = new ArrayList<>();
	private String query = "";
	// null = nothing added on this visit
	private Line added;
	private Box box;
	private FlowLayout results;
	private TextBoxComponent search;

	AddLinePage(EditHudScreen screen) {
		this.screen = screen;
	}

	private Font font() {
		return screen.getFont();
	}

	// new picker, not after an add
	void reset() {
		query = "";
		added = null;
	}

	TextBoxComponent search() {
		return search;
	}

	// stays open after an add, more lines in a row (player review 12-04)
	void added(Line line) {
		added = line;
	}

	void build(FlowLayout panel, Box box) {
		Font font = font();
		int inner = screen.inner();
		this.box = box;
		FlowLayout header = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		header.gap(4);
		header.verticalAlignment(VerticalAlignment.CENTER);
		ButtonComponent back = button("‹ Back", b -> screen.backToLines());
		screen.tip(back, added == null ? "Back without adding (Esc)" : "Back to the lines (Esc)");
		header.child(back);
		String note = added == null ? "§7Pick a value or a period" : "§aAdded §f" + strip(HudBoxText.line(box, added, screen.data(), true));
		header.child(label(screen.clip(note, inner - font.width("‹ Back") - 16)));
		panel.child(screen.crumbs(box, "Add a line"));
		panel.child(header);

		search = screen.textField(query, 32, typed -> {
			query = typed;
			fill();
		});
		search.verticalSizing(Sizing.fixed(CHOICE));
		search.setHint(Component.literal("Search"));
		screen.tip(search, "Search values by name or group");
		FlowLayout searchRow = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		searchRow.gap(3);
		searchRow.margins(Insets.vertical(2));
		searchRow.verticalAlignment(VerticalAlignment.CENTER);
		searchRow.child(UIComponents.texture(SEARCH_ICON, 0, 0, 8, 8, 8, 8));
		searchRow.child(search);
		panel.child(searchRow);

		results = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		results.gap(1);
		panel.child(results);
		fill();
	}

	private void fill() {
		if (results == null || box == null) return;
		Font font = font();
		int inner = screen.inner();
		FlowLayout panel = results;
		// removed rows keep their bounds, their tips would still show
		for (UIComponent tipped : tipped) screen.untip(tipped);
		tipped.clear();
		panel.clearChildren();
		boolean full = ValueListing.periodsFit(box, inner - PERIOD_INDENT, PERIOD_GAP, font.width(" ✔"),
				word -> font.width(word) + 2 * Chip.PAD);
		boolean any = false;
		for (HudValue.Group group : HudValue.Group.values()) {
			List<HudValue> shown = ValueListing.addLine(group, query);
			if (shown.isEmpty()) continue;
			any = true;
			panel.child(section(group.displayName()));
			for (HudValue value : shown) {
				List<HudValue.Period> periods = value.periods();
				HoverRow row = new HoverRow();
				boolean have = periods.isEmpty() && ValueListing.has(box, value);
				String now = nowText(value, value.defaultRange());
				int nowWidth = Math.min(font.width(now), inner / 2);
				LabelComponent name = label(screen.clip("§f" + value.displayName(), inner - nowWidth - (have ? 12 : 4)));
				row.child(name);
				row.child(spacer());
				row.child(label(screen.clip(now, nowWidth)));
				if (have) {
					LabelComponent tick = label("§a✔");
					tip(tick, "Already in this box. You can add it again.");
					row.child(tick);
				}
				Line added = new Line(value);
				tip(row, addTip(box, value, value.period(value.defaultRange()), added));
				row.mouseDown().subscribe((click, doubled) -> screen.addLine(box, new Line(value)));
				panel.child(row);
				if (periods.isEmpty()) continue;
				FlowLayout options = periodRow();
				for (HudValue.Period period : periods) {
					boolean in = ValueListing.has(box, period);
					String word = full ? period.name().toLowerCase(Locale.ROOT) : period.shortName();
					Chip chip = new Chip(word + (in ? " §a✔" : ""), RANGE_TEXT, () -> screen.addLine(box, Line.of(period))).outlined();
					tip(chip, addTip(box, value, period, Line.of(period)));
					options.child(chip);
				}
				panel.child(options);
			}
		}
		if (!any) panel.child(label("§7Nothing matches."));
	}

	private void tip(UIComponent c, String text) {
		screen.tip(c, text);
		tipped.add(c);
	}

	private static FlowLayout periodRow() {
		FlowLayout row = UIContainers.ltrTextFlow(Sizing.fill(100), Sizing.content());
		row.margins(Insets.of(1, 2, PERIOD_INDENT, 0));
		row.gap(PERIOD_GAP);
		return row;
	}

	private String nowText(HudValue value, HudValue.Range range) {
		String color = value.defaultColor(value.defaultTarget());
		color = color == null ? "f" : color;
		return "§" + color + HudBoxText.paint(HudBoxText.text(value, range, null, 0, screen.data(), true), color, "");
	}

	private String addTip(Box box, HudValue value, HudValue.Period period, Line line) {
		HudValue shown = period == null ? value : period.value();
		HudValue.Range range = period == null ? value.defaultRange() : period.range();
		StringBuilder tip = new StringBuilder("§f").append(shown.lineName(range, null)).append("\n§7").append(value.description());
		if (period != null) tip.append("\n§7").append(period.description()).append('.');
		switch (value.target()) {
			case SHAFT_TYPE -> tip.append("\n§8Pick the shaft type on its line");
			case CORPSE_TYPE -> tip.append("\n§8Pick the corpse type on its line");
			case PERSONAL_BEST -> tip.append("\n§8Pick which personal best on its line. Make your own on the Stats tab");
			case NONE -> {
			}
		}
		tip.append("\n§7Now ").append(nowText(shown, range));
		return tip.append("\n§eAdds ").append(HudBoxText.line(box, line, screen.data(), true)).toString();
	}
}
