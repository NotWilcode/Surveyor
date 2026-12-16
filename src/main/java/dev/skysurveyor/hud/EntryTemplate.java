package dev.skysurveyor.hud;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.skysurveyor.hud.HudExpr.Node;
import dev.skysurveyor.hud.HudExpr.Val;
import dev.skysurveyor.hud.HudLayout.Box;
import dev.skysurveyor.hud.HudLayout.Line;

// entry title as hud custom text: a title + up to 8 lines, one rules box. a line w/ only empty values hides
public record EntryTemplate(String title, List<String> lines, String rules) {
	public static final int MAX_LINES = 8;
	public static final int TEXT_LIMIT = AdvancedText.TEXT_LIMIT;
	public static final int RULES_LIMIT = AdvancedText.RULES_LIMIT;
	private static final Pattern TAG = Pattern.compile("\\{([^{}]*)}");
	// white like the old title, no bold
	private static final Box BOX = box();
	private static final Line LINE = new Line();

	public enum Preset {
		// the old title line for line (0.23 to 0.30.0-alpha.7)
		DEFAULT("Default", new EntryTemplate("{shaft_name}", List.of("{corpse_list}", "&d{fossil}", "&7Mayhem: &f{mayhem}", "{verdict}"), "")),
		COMPACT("Compact", new EntryTemplate("{shaft_name}",
				List.of("&9{corpses:lapis} L &6{corpses:umber} U &7{corpses:tungsten} T &b{corpses:vanguard} V &d{fossil}", "{verdict}"), "")),
		ONE_PER_TYPE("One per type", new EntryTemplate("{shaft_name}", List.of("&9Lapis: &f{corpses:lapis}", "&6Umber: &f{corpses:umber}",
				"&7Tungsten: &f{corpses:tungsten}", "&bVanguard: &f{corpses:vanguard}", "&d{fossil}", "&7Mayhem: &f{mayhem}", "&eEvent: &f{event}",
				"{verdict}"), ""));

		public final String label;
		public final EntryTemplate template;

		Preset(String label, EntryTemplate template) {
			this.label = label;
			this.template = template;
		}
	}

	public static final EntryTemplate DEFAULT = Preset.DEFAULT.template;

	public EntryTemplate {
		title = title == null ? "" : title;
		// a hand edit can hold nulls
		lines = lines == null ? List.of() : lines.stream().map(l -> l == null ? "" : l).toList();
		rules = rules == null ? "" : rules;
	}

	// null = own
	public Preset preset() {
		for (Preset preset : Preset.values()) {
			if (preset.template.equals(this)) return preset;
		}
		return null;
	}

	public EntryTemplate withTitle(String text) {
		return new EntryTemplate(text, lines, rules);
	}

	public EntryTemplate withLines(List<String> list) {
		return new EntryTemplate(title, list, rules);
	}

	public EntryTemplate withRules(String text) {
		return new EntryTemplate(title, lines, text);
	}

	// title null = hidden. lines = every template line, null = hidden
	public record Rendered(String title, List<String> lines) {
		public List<String> shown() {
			return lines.stream().filter(l -> l != null).toList();
		}

		// what changed, hidden ones too
		public List<String> key() {
			List<String> key = new ArrayList<>();
			key.add(title);
			key.addAll(lines);
			return Collections.unmodifiableList(key);
		}

		public boolean empty() {
			return (title == null || HudBoxText.visible(title).isEmpty()) && shown().isEmpty();
		}
	}

	public Rendered render(HudData data) {
		HudExpr.Values values = HudBoxText.values(data, false);
		Map<String, String> colors = HudRules.colors(HudRules.parse(AdvancedText.ruleLines(rules)), values);
		List<String> out = new ArrayList<>();
		for (String line : lines) out.add(line(line, colors, data));
		return new Rendered(line(title, colors, data), Collections.unmodifiableList(out));
	}

	// § coded: the 1st mistake in the title or a line, then the rules' hints (mistakes, what colours now)
	public List<String> hints(HudData data) {
		List<String> out = new ArrayList<>();
		List<String> texts = new ArrayList<>();
		texts.add(title);
		texts.addAll(lines);
		for (int i = 0; i < texts.size() && out.isEmpty(); i++) {
			List<String> problems = HudBoxText.problems(texts.get(i));
			if (!problems.isEmpty()) out.add("§c" + (i == 0 ? "Title" : "Line " + i) + ": " + problems.getFirst().replace("§", "")
					+ ". It shows as typed.");
		}
		List<String> ruleLines = AdvancedText.ruleLines(rules);
		if (!ruleLines.isEmpty()) out.addAll(HudRules.hints(ruleLines, String.join(" ", texts), HudBoxText.values(data, false)));
		return out;
	}

	// null = hidden: values there, all empty. a part from a colour on w/ only empty values goes too
	static String line(String text, Map<String, String> colors, HudData data) {
		boolean tagged = false;
		boolean allEmpty = true;
		StringBuilder kept = new StringBuilder();
		for (String part : parts(text)) {
			List<Node> nodes = HudBoxText.nodes(part);
			boolean empty = !nodes.isEmpty() && nodes.stream().allMatch(n -> empty(n, data));
			if (!nodes.isEmpty()) {
				tagged = true;
				if (!empty) allEmpty = false;
			}
			if (!empty) kept.append(part);
		}
		if (tagged && allEmpty) return null;
		return tidy(HudBoxText.visible(HudBoxText.free(BOX, LINE, kept.toString(), colors, data, false)));
	}

	// missing, -, blank or a count of 0
	static boolean empty(Node node, HudData data) {
		if (node instanceof Val v && data.get(v.value(), v.range(), v.target()) == null) return true;
		String shown = HudBoxText.tagText(node, data, false);
		// cant show = stays as typed
		if (shown == null) return false;
		String plain = plain(HudBoxText.visible(shown)).strip();
		if (plain.isEmpty() || plain.equals(HudFormat.MISSING)) return true;
		try {
			HudExpr.Result r = HudExpr.eval(node, HudBoxText.values(data, false));
			return r.type() == HudExpr.Type.INTEGER && r.value() != null && r.value() == 0;
		} catch (HudExpr.Error e) {
			return false;
		}
	}

	private static String plain(String text) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if ((c == '§' || c == HudData.PAINT) && i + 1 < text.length()) i++;
			else if (c != HudData.BACK) out.append(c);
		}
		return out.toString();
	}

	// split before each colour code, not inside { } or after &&
	static List<String> parts(String text) {
		List<String> parts = new ArrayList<>();
		Matcher tags = TAG.matcher(text);
		int start = 0;
		int i = 0;
		while (i < text.length()) {
			char c = text.charAt(i);
			if (c == '&' && i + 1 < text.length()) {
				char next = Character.toLowerCase(text.charAt(i + 1));
				if (next == '&' || next == '{') {
					i += 2;
					continue;
				}
				if (HudLayout.COLOR_CODES.indexOf(next) >= 0 || next == 'r' || next == 'v') {
					if (i > start) parts.add(text.substring(start, i));
					start = i;
					i += 2;
					continue;
				}
			}
			if (c == '{' && tags.region(i, text.length()).lookingAt()) {
				i = tags.end();
				continue;
			}
			i++;
		}
		if (start < text.length()) parts.add(text.substring(start));
		return parts;
	}

	// same look, fewer codes: one overridden by the next colour or at the end goes, so the default is the old title to the byte
	static String tidy(String text) {
		return codes(codes(text).stripTrailing()).stripTrailing();
	}

	private static String codes(String text) {
		StringBuilder out = new StringBuilder();
		int i = 0;
		while (i < text.length()) {
			if (text.charAt(i) != '§' || i + 1 >= text.length()) {
				out.append(text.charAt(i++));
				continue;
			}
			int keep = i;
			while (i + 1 < text.length() && text.charAt(i) == '§') {
				char code = Character.toLowerCase(text.charAt(i + 1));
				if (HudLayout.COLOR_CODES.indexOf(code) >= 0 || code == 'r') keep = i;
				i += 2;
			}
			// nothing after it
			if (i >= text.length()) break;
			out.append(text, keep, i);
		}
		return out.toString();
	}

	private static Box box() {
		Box box = new Box();
		box.labelColor = "f";
		box.valueColor = "f";
		return box;
	}
}
