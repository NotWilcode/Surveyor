package dev.skysurveyor.portal;

import dev.skysurveyor.util.Format;

// label template: & codes, {distance} {owner} {age}. unknown tags stay as typed
public final class PortalLabel {
	private static final String CODES = "0123456789abcdefklmnor";

	private PortalLabel() {
	}

	public static String text(String template, double distance, String owner, long ageMillis) {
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
				String value = close < 0 ? null : tag(template.substring(i + 1, close), distance, owner, ageMillis);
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
	private static String tag(String name, double distance, String owner, long ageMillis) {
		return switch (name) {
			case "distance" -> Math.round(distance) + "m";
			case "owner" -> owner;
			case "age" -> Format.duration(ageMillis);
			default -> null;
		};
	}
}
