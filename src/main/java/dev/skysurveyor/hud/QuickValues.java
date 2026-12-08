package dev.skysurveyor.hud;

import java.util.ArrayList;
import java.util.List;

import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.gui.Font;

import dev.skysurveyor.screen.ScreenParts;

// the editors values list for the quick calculator, live numbers. rows + tips shared w/ the editor
public final class QuickValues {
	public record Row(HudValue value, String tag, boolean text) {
	}

	public record Group(String name, List<Row> rows) {
	}

	private QuickValues() {
	}

	public static List<Group> list(String search) {
		List<Group> out = new ArrayList<>();
		for (HudValue.Group group : HudValue.Group.values()) {
			List<HudValue> shown = ValueListing.tags(group, search);
			if (shown.isEmpty()) continue;
			out.add(new Group(group.displayName(), shown.stream().map(v -> new Row(v, v.tag(), v.kind() == HudValue.Kind.TEXT)).toList()));
		}
		return out;
	}

	public static String now(HudValue value, HudData data) {
		return now(value, value.defaultRange(), null, data, false);
	}

	// example = the editors mockup numbers where none yet
	public static String now(HudValue value, HudValue.Range range, String target, HudData data, boolean example) {
		return ScreenParts.strip(HudBoxText.paint(HudBoxText.text(value, range, target, 0, data, example), "7", ""));
	}

	// a values list row: tag left, clipped, now on the right at a third. returns the now label
	public static LabelComponent row(FlowLayout row, Font font, String tag, String now, int inner) {
		String shown = clipNow(font, now, inner);
		row.child(ScreenParts.label(ScreenParts.clip(font, tag, inner - font.width(shown) - 4)));
		row.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		LabelComponent nowLabel = ScreenParts.label(shown);
		row.child(nowLabel);
		return nowLabel;
	}

	public static String clipNow(Font font, String now, int inner) {
		return ScreenParts.clip(font, now, inner / 3);
	}

	// typed = what a click types
	public static String tip(HudValue value, String typed, boolean text) {
		return "§f" + value.displayName() + "\n§7" + value.description() + (text ? "\n§8Text, not a number" : "\n§eClick to type " + typed);
	}

	public static HudExpr.Values values(HudData data) {
		return HudBoxText.values(data, false);
	}
}
