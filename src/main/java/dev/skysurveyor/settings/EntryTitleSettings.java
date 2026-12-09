package dev.skysurveyor.settings;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.annotations.SerializedName;

import dev.skysurveyor.hud.EntryTemplate;

// "entryTitle" in config.json, names never rename. showIn, title, lines, rules since 0.30.0-alpha.8:
// title + lines + rules null = the Default preset, so old configs show what they did
public record EntryTitleSettings(Boolean show, Double seconds, Boolean verdict, ShowIn showIn, String title, List<String> lines,
		String rules) {
	public static final double MIN_SECONDS = 1;
	public static final double MAX_SECONDS = 30;
	// display choice, toast default
	// verdict on, nicks pick (calculator-design)
	public static final EntryTitleSettings DEFAULTS = new EntryTitleSettings(true, 5.0, true, ShowIn.TITLE, null, null, null);

	public enum ShowIn {
		@SerializedName("title")
		TITLE("Title", "On screen when you enter."),
		@SerializedName("chat")
		CHAT("Chat", "A chat line only you see."),
		@SerializedName("both")
		BOTH("Both", "On screen and a chat line only you see.");

		public final String label;
		public final String tip;

		ShowIn(String label, String tip) {
			this.label = label;
			this.tip = tip;
		}

		public boolean title() {
			return this != CHAT;
		}

		public boolean chat() {
			return this != TITLE;
		}
	}

	public EntryTitleSettings(Boolean show, Double seconds, Boolean verdict) {
		this(show, seconds, verdict, ShowIn.TITLE, null, null, null);
	}

	// missing or weird = default
	public EntryTitleSettings repaired() {
		double time = seconds == null || !(seconds >= MIN_SECONDS && seconds <= MAX_SECONDS) ? DEFAULTS.seconds : seconds;
		return new EntryTitleSettings(show == null ? DEFAULTS.show : show, time, verdict == null ? DEFAULTS.verdict : verdict,
				showIn == null ? DEFAULTS.showIn : showIn, null, null, null).withTemplate(template());
	}

	public boolean isShow() {
		return show;
	}

	public boolean isVerdict() {
		return verdict;
	}

	// a missing part = the defaults
	public EntryTemplate template() {
		EntryTemplate fallback = EntryTemplate.DEFAULT;
		return new EntryTemplate(title == null ? fallback.title() : title, lines == null ? fallback.lines() : lines,
				rules == null ? fallback.rules() : rules);
	}

	public EntryTitleSettings withShow(boolean value) {
		return new EntryTitleSettings(value, seconds, verdict, showIn, title, lines, rules);
	}

	public EntryTitleSettings withSeconds(double value) {
		return new EntryTitleSettings(show, value, verdict, showIn, title, lines, rules);
	}

	public EntryTitleSettings withVerdict(boolean value) {
		return new EntryTitleSettings(show, seconds, value, showIn, title, lines, rules);
	}

	public EntryTitleSettings withShowIn(ShowIn value) {
		return new EntryTitleSettings(show, seconds, verdict, value, title, lines, rules);
	}

	// cut to the limits. the default = nulls, so better defaults reach every1
	public EntryTitleSettings withTemplate(EntryTemplate template) {
		if (template.equals(EntryTemplate.DEFAULT)) return new EntryTitleSettings(show, seconds, verdict, showIn, null, null, null);
		List<String> cut = new ArrayList<>();
		for (String line : template.lines()) {
			if (cut.size() == EntryTemplate.MAX_LINES) break;
			cut.add(cut(line == null ? "" : line, EntryTemplate.TEXT_LIMIT));
		}
		return new EntryTitleSettings(show, seconds, verdict, showIn, cut(template.title(), EntryTemplate.TEXT_LIMIT), List.copyOf(cut),
				cut(template.rules(), EntryTemplate.RULES_LIMIT));
	}

	private static String cut(String text, int limit) {
		return text.length() > limit ? text.substring(0, limit) : text;
	}
}
