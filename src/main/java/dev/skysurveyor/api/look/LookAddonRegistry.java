package dev.skysurveyor.api.look;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class LookAddonRegistry {
	private static final Map<String, LookAddon> ADDONS = new LinkedHashMap<>();
	private static int version;

	private LookAddonRegistry() {
	}

	public static synchronized void register(LookAddon addon) {
		Objects.requireNonNull(addon);
		String id = Objects.requireNonNull(addon.id()).strip();
		if (!id.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Invalid look addon id: " + id);
		if (addon.label() == null || addon.label().isBlank()) throw new IllegalArgumentException("Look addon needs a label: " + id);
		if (ADDONS.putIfAbsent(id, addon) != null) throw new IllegalStateException("Look addon already registered: " + id);
		version++;
	}

	public static synchronized LookAddon find(String id) {
		return ADDONS.get(id);
	}

	public static synchronized List<LookAddon> all() {
		return List.copyOf(ADDONS.values());
	}

	public static synchronized int version() {
		return version;
	}
}
