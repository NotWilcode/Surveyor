package dev.skysurveyor.looks;

// one decorated box. x, y, w, h on screen (gui px), bw + bh in its own px (box scale)
public final class El {
	public enum Kind {
		HUD, BOARD
	}

	record Link(int gap, int x0, int x1) {
	}

	final String id;
	final Kind kind;
	final int x;
	final int y;
	final int w;
	final int h;
	final int bw;
	final int bh;
	// village along the bottom, room for it is in the size
	final boolean ground;
	// board: y of the line under the title, 0 = none
	final int header;

	// set by plan
	int seed;
	boolean hero;
	Link below;
	Link above;
	Link belowScreen;
	Link aboveScreen;
	// top of the snow per x, null = not painted yet
	Integer[] surfY;

	public El(String id, Kind kind, int x, int y, int w, int h, int bw, int bh, boolean ground, int header) {
		this.id = id;
		this.kind = kind;
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		this.bw = bw;
		this.bh = bh;
		this.ground = ground;
		this.header = header;
	}

	public String id() {
		return id;
	}

	public Kind kind() {
		return kind;
	}

	public int x() {
		return x;
	}

	public int y() {
		return y;
	}

	public int width() {
		return w;
	}

	public int height() {
		return h;
	}

	public int boxWidth() {
		return bw;
	}

	public int boxHeight() {
		return bh;
	}

	public boolean ground() {
		return ground;
	}

	public int header() {
		return header;
	}

	double scale() {
		return bw == 0 ? 1 : (double) w / bw;
	}

	int surf(int x) {
		if (surfY == null || x < 0 || x >= surfY.length || surfY[x] == null) return 0;
		return surfY[x];
	}
}
