package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.List;

// list moves of the layout panel, no minecraft in here
final class LayoutEdit {
	private LayoutEdit() {
	}

	// ids of this jar in saved order. none left = defaults
	static List<String> shown(List<String> saved, List<String> catalogue, List<String> defaults) {
		List<String> shown = new ArrayList<>();
		for (String id : saved) {
			if (catalogue.contains(id) && !shown.contains(id)) shown.add(id);
		}
		return shown.isEmpty() ? defaults : shown;
	}

	// catalogue order
	static List<String> hidden(List<String> shown, List<String> catalogue) {
		return catalogue.stream().filter(id -> !shown.contains(id)).toList();
	}

	// to = place among the shown ones as drawn, before the move. past the end = last
	static List<String> show(List<String> shown, String id, int to) {
		List<String> list = new ArrayList<>(shown);
		int from = list.indexOf(id);
		if (from >= 0) {
			list.remove(from);
			if (from < to) to--;
		}
		list.add(Math.clamp(to, 0, list.size()), id);
		return list;
	}

	static List<String> show(List<String> shown, String id) {
		return show(shown, id, shown.size());
	}

	// the last one stays
	static List<String> hide(List<String> shown, String id) {
		if (shown.size() <= 1 || !shown.contains(id)) return shown;
		return shown.stream().filter(other -> !other.equals(id)).toList();
	}

	// what goes in the file: a newer jars ids keep, at the end
	static List<String> saved(List<String> shown, List<String> before, List<String> catalogue) {
		List<String> saved = new ArrayList<>(shown);
		for (String id : before) {
			if (!catalogue.contains(id) && !saved.contains(id)) saved.add(id);
		}
		return saved;
	}

	// rows above the mouse by their middle = where it lands. titles on x work the same
	static int gap(double mouseY, List<int[]> topAndHeight) {
		int gap = 0;
		for (int[] row : topAndHeight) {
			if (mouseY >= row[0] + row[1] / 2.0) gap++;
		}
		return gap;
	}
}
