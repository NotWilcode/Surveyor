package dev.skysurveyor.sound;

import java.util.Locale;

// one saved pick: "none", a built-in id or "file:<name>.ogg"
public sealed interface SoundPick {
	String NONE = "none";
	String FILE = "file:";

	record Silent() implements SoundPick {
	}

	record BuiltIn(BuiltInSound sound) implements SoundPick {
	}

	record OwnFile(String name) implements SoundPick {
	}

	// null = unknown, plays the alert's default. kept in the file as is
	static SoundPick parse(String saved) {
		if (saved == null) return null;
		if (saved.equals(NONE)) return new Silent();
		if (saved.startsWith(FILE)) {
			String name = saved.substring(FILE.length());
			return fileName(name) ? new OwnFile(name) : null;
		}
		BuiltInSound sound = BuiltInSound.of(saved);
		return sound == null ? null : new BuiltIn(sound);
	}

	static String save(SoundPick pick) {
		return switch (pick) {
			case Silent s -> NONE;
			case BuiltIn b -> b.sound().id();
			case OwnFile f -> FILE + f.name();
		};
	}

	static String label(SoundPick pick) {
		return switch (pick) {
			case Silent s -> "None";
			case BuiltIn b -> b.sound().label();
			case OwnFile f -> f.name();
		};
	}

	// one file right in the folder: no folders, no .., no hidden files
	static boolean fileName(String name) {
		if (name == null || name.isEmpty() || name.length() > 100 || name.startsWith(".")) return false;
		if (!name.toLowerCase(Locale.ROOT).endsWith(".ogg") || name.length() == 4) return false;
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (c < 32 || c == '/' || c == '\\' || c == ':' || c == 127) return false;
		}
		return true;
	}
}
