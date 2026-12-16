package dev.skysurveyor.util;

import java.util.Locale;
import java.util.regex.Pattern;

public final class Format {
	private static final Pattern HEX = Pattern.compile("#[0-9A-Fa-f]{6}");
	private static final Pattern HEX_ALPHA = Pattern.compile("#[0-9A-Fa-f]{8}");

	private Format() {
	}

	// "#RRGGBB"
	public static String hex(int rgb) {
		return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
	}

	// null = not #RRGGBB
	public static Integer rgb(String hex) {
		if (hex == null || !HEX.matcher(hex).matches()) return null;
		return Integer.parseInt(hex.substring(1), 16);
	}

	// "#AARRGGBB"
	public static String hexArgb(int argb) {
		return String.format(Locale.ROOT, "#%08X", argb);
	}

	// null = not #AARRGGBB
	public static Integer argb(String hex) {
		if (hex == null || !HEX_ALPHA.matcher(hex).matches()) return null;
		return (int) Long.parseLong(hex.substring(1), 16);
	}

	// hud time differs on purpose
	public static String duration(long millis) {
		long seconds = Math.max(0, millis) / 1000;
		if (seconds < 60) return seconds + "s";
		if (seconds < 3600) return seconds / 60 + "m " + seconds % 60 + "s";
		return String.format(Locale.ROOT, "%dh %02dm", seconds / 3600, seconds % 3600 / 60);
	}

	public static String number(long value) {
		return String.format(Locale.ROOT, "%,d", value);
	}

	public static String decimal(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}

	// "just now", "5m ago", "3h ago", "2d ago"
	public static String ago(long millis) {
		long minutes = Math.max(0, millis) / 60_000;
		return minutes < 1 ? "just now" : minutes < 60 ? minutes + "m ago" : minutes < 24 * 60 ? minutes / 60 + "h ago" : minutes / (24 * 60) + "d ago";
	}

	// 0.69 = "69%"
	public static String percent(double fraction) {
		return Math.round(fraction * 100) + "%";
	}

	public static String percent(long part, long of) {
		return percent(of == 0 ? 0 : part / (double) of);
	}
}
