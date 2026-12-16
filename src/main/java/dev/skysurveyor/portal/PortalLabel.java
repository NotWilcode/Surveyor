package dev.skysurveyor.portal;

import dev.skysurveyor.util.Format;

// label template: & codes, {distance} {owner} {age} {despawn} {cooldown}. unknown tags stay as typed
public final class PortalLabel {
	private static final String CODES = "0123456789abcdefklmnor";
	public static final String TAGS = "{distance} {owner} {age} {despawn} {cooldown}";

	private PortalLabel() {
	}

	public static String text(String template, double distance, String owner, long ageMillis, Long despawnMillis) {
		return text(template, distance, owner, ageMillis, despawnMillis, null);
	}

	// despawn null = not urs, cooldown null = none running. both empty then
	public static String text(String template, double distance, String owner, long ageMillis, Long despawnMillis, Long cooldownMillis) {
		StringBuilder out = new StringBuilder();
		int i = 0;
		while (i < template.length()) {
			char c = template.charAt(i);
			if (c == '&' && i + 1 < template.length()) {
				char next = Character.toLowerCase(template.charAt(i + 1));
				if (next == '&') {
					out.append('&');
					i += 2;
					continue;
				}
				if (CODES.indexOf(next) >= 0) {
					out.append('§').append(next);
					i += 2;
					continue;
				}
			}
			if (c == '{') {
				int close = template.indexOf('}', i);
				String value = close < 0 ? null : tag(template.substring(i + 1, close), distance, owner, ageMillis, despawnMillis, cooldownMillis);
				if (value != null) {
					out.append(value);
					i = close + 1;
					continue;
				}
			}
			out.append(c);
			i++;
		}
		return out.toString();
	}

	// null = not ours
	private static String tag(String name, double distance, String owner, long ageMillis, Long despawnMillis, Long cooldownMillis) {
		return switch (name) {
			case "distance" -> Math.round(distance) + "m";
			case "owner" -> owner;
			case "age" -> Format.duration(ageMillis);
			case "despawn" -> despawnMillis == null ? "" : Format.duration(up(despawnMillis));
			case "cooldown" -> cooldownMillis == null ? "" : Format.duration(up(cooldownMillis));
			default -> null;
		};
	}

	// whole s up, so 30s at spawn and 0s only once its due
	static long up(long millis) {
		return (Math.max(0, millis) + 999) / 1000 * 1000;
	}
}
