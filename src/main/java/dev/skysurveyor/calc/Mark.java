package dev.skysurveyor.calc;

import java.util.ArrayList;
import java.util.List;

// how a number's source looks everywhere: guide, hovers, math screen. display choices
public enum Mark {
	TRACKED("Tracked", "§a", 0xFF55FF55, "green", "§f", true, ".###.", "#####", "#####", "#####", ".###."),
	SET("Set by you", "§e", 0xFFFFFF55, "yellow", "§e", true, "..#..", ".###.", "#####", ".###.", "..#.."),
	START("Starting value", "§7", 0xFFAAAAAA, "grey", "§f", true, ".###.", "#...#", "#...#", "#...#", ".###."),
	CALCULATED("Calculated", "§9", 0xFF5599FF, "blue", "§f", true, "#####", ".....", "#####", ".....", "#####"),
	// calculator.txt + bazaar. no icon in sums, only in the legend (review 12-03)
	GAME("Game data", "§b", 0xFF55FFFF, "aqua", "§b", false, "#####", "#...#", "#.#.#", "#...#", "#####");

	private final String label;
	private final String colour;
	private final int argb;
	private final String colourName;
	private final String numberColour;
	private final boolean inSums;
	private final int[] rects;

	Mark(String label, String colour, int argb, String colourName, String numberColour, boolean inSums, String... shape) {
		this.label = label;
		this.colour = colour;
		this.argb = argb;
		this.colourName = colourName;
		this.numberColour = numberColour;
		this.inSums = inSums;
		this.rects = rects(shape);
	}

	public String label() {
		return label;
	}

	public String colour() {
		return colour;
	}

	public int argb() {
		return argb;
	}

	// "yellow", for help text
	public String colourName() {
		return colourName;
	}

	// a marked number's own colour on the math screen
	public String numberColour() {
		return numberColour;
	}

	// icon after the number in a sum
	public boolean inSums() {
		return inSums;
	}

	// "§aTracked", the hover line
	public String line() {
		return colour + label;
	}

	// legend text: grey for ur numbers, game data in its own colour
	public String legend() {
		return this == GAME ? line() : "§7" + label;
	}

	// x0, y, x1 per run of #
	public int[] rects() {
		return rects;
	}

	// a fill per run of #, not per pixel. worked out once per shape
	public static int[] rects(String... shape) {
		List<Integer> out = new ArrayList<>();
		for (int y = 0; y < shape.length; y++) {
			int x = 0;
			while (x < shape[y].length()) {
				if (shape[y].charAt(x) != '#') {
					x++;
					continue;
				}
				int end = x;
				while (end < shape[y].length() && shape[y].charAt(end) == '#') end++;
				out.add(x);
				out.add(y);
				out.add(end);
				x = end;
			}
		}
		return out.stream().mapToInt(Integer::intValue).toArray();
	}
}
