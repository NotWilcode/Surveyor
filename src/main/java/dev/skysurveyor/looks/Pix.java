package dev.skysurveyor.looks;

// pixel helpers, same maths as looks-christmas-v2-template.html
final class Pix {
	private static final int[] BAYER = { 0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5 };

	private Pix() {
	}

	static double bayer(int x, int y) {
		return (BAYER[Math.floorMod(y, 4) * 4 + Math.floorMod(x, 4)] + 0.5) / 16;
	}

	static double hash(int n) {
		n = (n ^ 61) ^ (n >>> 16);
		n = n + (n << 3);
		n = n ^ (n >>> 4);
		n = n * 0x27d4eb2d;
		n = n ^ (n >>> 15);
		return (n & 0xFFFFFFFFL) / 4294967296.0;
	}

	static double h2(int x, int y, int s) {
		return hash((x * 73856093) ^ (y * 19349663) ^ (s * 83492791));
	}

	// dithered steps
	static double q(double v, int levels, int x, int y) {
		return Math.max(0, Math.floor(v * levels + bayer(x, y) * 0.999)) / levels;
	}

	static int strHash(String s) {
		int h = 7;
		for (int i = 0; i < s.length(); i++) h = (h ^ s.charAt(i)) * 16777619;
		return (int) ((h & 0xFFFFFFFFL) % 100000);
	}

	static double[] rgb(int r, int g, int b) {
		return new double[] { r, g, b };
	}

	static double[] rgb(int rgb) {
		return new double[] { rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255 };
	}

	static double[] mix(double[] a, double[] b, double t) {
		return new double[] { a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t };
	}

	static double[] mul(double[] a, double f) {
		return new double[] { Math.min(255, a[0] * f), Math.min(255, a[1] * f), Math.min(255, a[2] * f) };
	}

	static double breath(double t, double ph, double len) {
		return 0.5 + 0.5 * Math.sin(t / len * Math.PI * 2 + ph * 6.283);
	}

	static double ease(double s) {
		s = Math.clamp(s, 0, 1);
		return s * s * (3 - 2 * s);
	}

	static double lerp(double a, double b, double s) {
		return a + (b - a) * s;
	}

	static int argb(double[] c, double a) {
		int al = (int) Math.round(Math.clamp(a, 0, 1) * 255);
		return al << 24 | clamp(c[0]) << 16 | clamp(c[1]) << 8 | clamp(c[2]);
	}

	private static int clamp(double v) {
		return (int) Math.clamp(Math.round(v), 0, 255);
	}
}
