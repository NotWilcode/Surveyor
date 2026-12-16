package dev.skysurveyor.deployable;

import java.util.List;
import java.util.regex.Matcher;

import dev.skysurveyor.deployable.Deployables.Kind;
import dev.skysurveyor.detection.TextPatterns;

public final class DeployableText {
	public record Stand(Kind kind, int seconds) {
	}

	public sealed interface Chat {
		Kind kind();
	}

	// a new one placed w/ this one still out on the server
	public record Removed(Kind kind) implements Chat {
	}

	public record Despawned(Kind kind) implements Chat {
	}

	private final TextPatterns patterns;
	private final Deployables deployables;

	public DeployableText(TextPatterns patterns, Deployables deployables) {
		this.patterns = patterns;
		this.deployables = deployables;
	}

	// cheap look at a plain name before toLegacy + stand(), never false for a stand. § in it = cant tell
	public boolean maybeStand(String plain) {
		if (plain.indexOf('§') >= 0) return true;
		if (!plain.stripTrailing().endsWith("s")) return false;
		for (Kind kind : deployables.kinds()) {
			if (plain.contains(kind.name())) return true;
		}
		return false;
	}

	// null = not one of the five
	public Stand stand(String legacyName) {
		Matcher m = patterns.match("deployable.stand", TextPatterns.clean(legacyName));
		if (m == null) return null;
		Kind kind = deployables.byName(m.group("name"));
		if (kind == null) return null;
		try {
			return new Stand(kind, Integer.parseInt(m.group("seconds")));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	// null = not about one of the five
	public Chat chat(String legacy) {
		String text = TextPatterns.clean(legacy);
		Matcher m;
		if ((m = patterns.match("deployable.removed", text)) != null) {
			Kind kind = deployables.byName(m.group("name"));
			return kind == null ? null : new Removed(kind);
		}
		if ((m = patterns.match("deployable.despawned", text)) != null) {
			Kind kind = deployables.byName(m.group("name"));
			return kind == null ? null : new Despawned(kind);
		}
		return null;
	}

	// null = not a mining deployable, UNKNOWN = one not in the file
	public Kind item(String legacyName, List<String> lore) {
		if (lore.isEmpty() || !patterns.matches("deployable.item", TextPatterns.clean(lore.getFirst()))) return null;
		Kind kind = deployables.byName(TextPatterns.clean(legacyName).strip());
		return kind == null ? Deployables.UNKNOWN : kind;
	}

	public Deployables deployables() {
		return deployables;
	}
}
