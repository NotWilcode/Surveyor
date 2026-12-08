package dev.skysurveyor.ability;

import java.util.List;
import java.util.regex.Matcher;

import dev.skysurveyor.detection.TextPatterns;

public final class AbilityText {
	// seconds -1 = Available
	public record Widget(String ability, int seconds) {
		public static final Widget NONE = new Widget(null, -1);

		public boolean ready() {
			return seconds < 0;
		}
	}

	private final TextPatterns patterns;

	public AbilityText(TextPatterns patterns) {
		this.patterns = patterns;
	}

	public boolean isHeader(String legacyLine) {
		return patterns.matches("tab.ability_header", TextPatterns.clean(legacyLine));
	}

	// index of the line after the header, -1 = no widget
	public int widgetLine(List<String> tabLines) {
		for (int i = 0; i + 1 < tabLines.size(); i++) {
			if (isHeader(tabLines.get(i))) return i + 1;
		}
		return -1;
	}

	// null = not the widget line, NONE = no ability picked
	public Widget widget(String legacyLine) {
		String line = TextPatterns.clean(legacyLine);
		if (patterns.matches("tab.ability_none", line)) return Widget.NONE;
		Matcher m = patterns.match("tab.ability", line);
		if (m == null) return null;
		return new Widget(m.group("ability"), m.group("ready") != null ? -1 : Integer.parseInt(m.group("seconds")));
	}

	// null = no widget in these lines
	public Widget widget(List<String> tabLines) {
		int at = widgetLine(tabLines);
		return at < 0 ? null : widget(tabLines.get(at));
	}

	public sealed interface Chat {
	}

	public record Used(String ability) implements Chat {
	}

	public record Expired(String ability) implements Chat {
	}

	public record Available(String ability) implements Chat {
	}

	public record OnCooldown(int seconds) implements Chat {
	}

	// null = not about the ability
	public Chat chat(String legacy) {
		String text = TextPatterns.clean(legacy);
		Matcher m;
		if ((m = patterns.match("ability.used", text)) != null) return new Used(m.group("ability"));
		if ((m = patterns.match("ability.expired", text)) != null) return new Expired(m.group("ability"));
		if ((m = patterns.match("ability.on_cooldown", text)) != null) return new OnCooldown(Integer.parseInt(m.group("seconds")));
		if ((m = patterns.match("ability.available", text)) != null) return new Available(m.group("ability"));
		return null;
	}
}
