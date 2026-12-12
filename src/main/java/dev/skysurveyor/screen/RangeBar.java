package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderPipelines;

import dev.skysurveyor.journal.StatsRange;

import static dev.skysurveyor.screen.ScreenParts.PANEL;
import static dev.skysurveyor.screen.ScreenParts.label;
import static dev.skysurveyor.screen.ScreenParts.tip;

// the range chips of stats + calculator, one look (review 11-27)
final class RangeBar {
	// display choices, not game numbers
	static final String WORD = "Range";
	static final int GAP = 3;
	// = the math button beside them
	static final int CHIP_HEIGHT = 14;
	// left + right of the bar
	static final int PADDING = 6;
	private static final int CHIP_PAD = 6;
	private static final int WORD_MARGIN = 2;
	private static final int MARK_GAP = 3;

	private RangeBar() {
	}

	// width = the bar's own. extra = sits right of the chips, null = none
	static FlowLayout build(Font font, int width, StatsRange picked, List<String> wordTip, Consumer<StatsRange> pick, UIComponent extra,
			int extraWidth) {
		return build(font, width, picked, wordTip, null, pick, extra, extraWidth);
	}

	// wordMark = fixed width, after the word. null = none
	static FlowLayout build(Font font, int width, StatsRange picked, List<String> wordTip, UIComponent wordMark, Consumer<StatsRange> pick,
			UIComponent extra, int extraWidth) {
		int markWidth = wordMark == null ? 0 : MARK_GAP + wordMark.horizontalSizing().get().value;
		StatsRange[] ranges = StatsRange.values();
		List<Integer> widths = new ArrayList<>();
		for (StatsRange range : ranges) widths.add(chipWidth(font, range.displayName()));
		// spacer sits between 2 gaps
		RangeFit.Fit fit = RangeFit.fit(width - 2 * PADDING, font.width(WORD) + markWidth + WORD_MARGIN + GAP, widths, GAP,
				extra == null ? 0 : extraWidth + 2 * GAP);
		FlowLayout bar = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		bar.surface(PANEL);
		bar.padding(Insets.of(2, 2, PADDING, PADDING));
		bar.gap(2);
		int next = 0;
		FlowLayout row = null;
		for (int count : fit.rows()) {
			row = row();
			if (next == 0 && fit.word()) {
				LabelComponent word = label("§7" + WORD);
				FlowLayout head = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
				head.gap(MARK_GAP);
				head.verticalAlignment(VerticalAlignment.CENTER);
				head.margins(Insets.right(WORD_MARGIN));
				head.child(word);
				if (wordMark != null) head.child(wordMark);
				tip(head, wordTip);
				row.child(head);
			}
			for (int i = 0; i < count; i++) {
				StatsRange range = ranges[next++];
				boolean on = range == picked;
				row.child(chip(range.displayName(), on,
						List.of("§f" + range.displayName(), "§7" + range.description()), () -> {
							if (!on) pick.accept(range);
						}));
			}
			bar.child(row);
		}
		if (extra != null) {
			if (fit.extraBelow()) {
				row = row();
				bar.child(row);
			}
			row.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
			row.child(extra);
		}
		return bar;
	}

	private static FlowLayout row() {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(CHIP_HEIGHT));
		row.gap(GAP);
		row.verticalAlignment(VerticalAlignment.CENTER);
		return row;
	}

	static int chipWidth(Font font, String text) {
		return font.width(text) + 2 * CHIP_PAD;
	}

	// vanilla button, yellow text = picked or open, like the tabs
	static FlowLayout chip(String text, boolean on, List<String> tip, Runnable click) {
		FlowLayout chip = new Chip();
		chip.verticalAlignment(VerticalAlignment.CENTER);
		chip.horizontalAlignment(HorizontalAlignment.CENTER);
		chip.padding(Insets.horizontal(CHIP_PAD));
		chip.child(label((on ? "§e" : "§f") + text));
		tip(chip, tip);
		chip.mouseDown().subscribe((event, doubleClick) -> {
			if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
			click.run();
			return true;
		});
		return chip;
	}

	// a flow, not a ButtonComponent, so callers keep the label + tooltip
	private static final class Chip extends FlowLayout {
		Chip() {
			super(Sizing.content(), Sizing.fixed(CHIP_HEIGHT), Algorithm.HORIZONTAL);
			cursorStyle(CursorStyle.HAND);
		}

		@Override
		public void draw(OwoUIGraphics graphics, int mouseX, int mouseY, float partialTicks, float delta) {
			// pack sprites, same as PackButton
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PackButton.SPRITES.get(true, isInBoundingBox(mouseX, mouseY)), x, y, width, height);
			super.draw(graphics, mouseX, mouseY, partialTicks, delta);
		}
	}
}
