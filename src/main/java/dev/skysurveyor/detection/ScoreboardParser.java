package dev.skysurveyor.detection;

import java.util.List;
import java.util.regex.Matcher;

public final class ScoreboardParser {
	private final TextPatterns patterns;

	public ScoreboardParser(TextPatterns patterns) {
		this.patterns = patterns;
	}

	public ShaftId shaftId(List<String> lines) {
		for (String line : lines) {
			Matcher m = patterns.match("scoreboard.shaft_id", TextPatterns.clean(line));
			if (m != null) return new ShaftId(m.group("id"), m.group("type"), m.group("variant"));
		}
		return null;
	}

	// null = no server line, or a shafts
	public String server(List<String> lines) {
		for (String line : lines) {
			Matcher m = patterns.match("scoreboard.server", TextPatterns.clean(line));
			if (m != null) return m.group("server");
		}
		return null;
	}

	public Integer cold(List<String> lines) {
		for (String line : lines) {
			Matcher m = patterns.match("scoreboard.cold", TextPatterns.clean(line));
			if (m != null) return Integer.parseInt(m.group("cold"));
		}
		return null;
	}
}
