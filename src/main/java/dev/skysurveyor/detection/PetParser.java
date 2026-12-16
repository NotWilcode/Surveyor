package dev.skysurveyor.detection;

import java.util.List;
import java.util.regex.Matcher;

// legacy lines in, colours matter here: the names colour is the rarity
public final class PetParser {
	private final TextPatterns patterns;

	public PetParser(TextPatterns patterns) {
		this.patterns = patterns;
	}

	// the line under "Pet:", null = widget not shown
	public String tabLine(List<String> lines) {
		for (int i = 0; i + 1 < lines.size(); i++) {
			Matcher m = patterns.match("tab.gear_widget", TextPatterns.clean(lines.get(i)).strip());
			if (m != null && m.group("name").equals("Pet")) return lines.get(i + 1);
		}
		return null;
	}

	// null = cant read it
	public Pet tab(String legacy) {
		String text = TextPatterns.clean(legacy);
		if (patterns.matches("pet.tab_none", text)) return Pet.NONE;
		return pet(patterns.match("pet.tab", text), legacy);
	}

	// null = not a pet line
	public Pet chat(String legacy) {
		return pet(patterns.match("pet.chat", TextPatterns.clean(legacy)), legacy);
	}

	private static Pet pet(Matcher m, String legacy) {
		if (m == null) return null;
		return new Pet(m.group("name"), Integer.parseInt(m.group("level")), rarity(legacy));
	}

	// last colour code between "]" and the name, f.e. "§7[Lvl 100] §6Glacite Golem". ' ' = none
	static char rarity(String legacy) {
		int at = legacy.indexOf("[Lvl ");
		at = at < 0 ? -1 : legacy.indexOf(']', at);
		if (at < 0) return ' ';
		char rarity = ' ';
		int i = at + 1;
		while (i < legacy.length()) {
			char c = legacy.charAt(i);
			if (c == ' ') {
				i++;
			} else if (c == '§' && i + 1 < legacy.length()) {
				char code = Character.toLowerCase(legacy.charAt(i + 1));
				if (code == '#') {
					i += 8;
					continue;
				}
				if (Character.digit(code, 16) >= 0) rarity = code;
				i += 2;
			} else {
				break;
			}
		}
		return rarity;
	}
}
