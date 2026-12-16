package dev.skysurveyor.looks;

// rgba in floats, ox/oy = where the box's 0,0 sits
public final class Buf {
	final int w;
	final int h;
	final int ox;
	final int oy;
	private final float[] d;

	public Buf(int w, int h, int ox, int oy) {
		this.w = w;
		this.h = h;
		this.ox = ox;
		this.oy = oy;
		d = new float[w * h * 4];
	}

	public int width() {
		return w;
	}

	public int height() {
		return h;
	}

	// left + top margin past the box
	public int left() {
		return ox;
	}

	public int top() {
		return oy;
	}

	public void putArgb(int x, int y, int argb, double opacity) {
		double alpha = (argb >>> 24) / 255.0 * opacity;
		put(x, y, new double[] { argb >> 16 & 255, argb >> 8 & 255, argb & 255 }, alpha);
	}

	public void setArgb(int x, int y, int argb, double opacity) {
		double alpha = (argb >>> 24) / 255.0 * opacity;
		set(x, y, new double[] { argb >> 16 & 255, argb >> 8 & 255, argb & 255 }, alpha);
	}

	// RGB channels are 0-255 and alpha is 0-1.
	public void putColor(int x, int y, double[] rgb, double alpha) {
		put(x, y, rgb, alpha);
	}

	public void setColor(int x, int y, double[] rgb, double alpha) {
		set(x, y, rgb, alpha);
	}

	// over what's there
	void put(int x, int y, double[] c, double a) {
		x += ox;
		y += oy;
		if (x < 0 || y < 0 || x >= w || y >= h || a <= 0) return;
		a = Math.min(1, a);
		int i = (y * w + x) * 4;
		double da = d[i + 3];
		double oa = a + da * (1 - a);
		d[i] = (float) ((c[0] * a + d[i] * da * (1 - a)) / oa);
		d[i + 1] = (float) ((c[1] * a + d[i + 1] * da * (1 - a)) / oa);
		d[i + 2] = (float) ((c[2] * a + d[i + 2] * da * (1 - a)) / oa);
		d[i + 3] = (float) oa;
	}

	void set(int x, int y, double[] c, double a) {
		x += ox;
		y += oy;
		if (x < 0 || y < 0 || x >= w || y >= h) return;
		int i = (y * w + x) * 4;
		d[i] = (float) c[0];
		d[i + 1] = (float) c[1];
		d[i + 2] = (float) c[2];
		d[i + 3] = (float) a;
	}

	// buffer coords, not box coords
	public int argb(int x, int y) {
		int i = (y * w + x) * 4;
		int a = Math.round(Math.clamp(d[i + 3], 0f, 1f) * 255);
		if (a == 0) return 0;
		return a << 24 | channel(d[i]) << 16 | channel(d[i + 1]) << 8 | channel(d[i + 2]);
	}

	private static int channel(float v) {
		return Math.clamp(Math.round(v), 0, 255);
	}
}
