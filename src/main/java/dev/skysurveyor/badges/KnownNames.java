package dev.skysurveyor.badges;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

// holders' current names, seen on player entities. chat + tab follow a rename this way
public final class KnownNames {
	private final Map<UUID, String> byUuid = new ConcurrentHashMap<>();
	// lowercase
	private final Map<String, UUID> byName = new ConcurrentHashMap<>();
	// bumps on a change, badge memo clears on it
	private final AtomicInteger version = new AtomicInteger();

	// only call for holders, the map never grows past the list
	public void learn(UUID uuid, String name) {
		// every frame per holder, skip the regex when nothing changed
		if (uuid == null || name == null || name.equals(byUuid.get(uuid)) || !BadgeList.NAME.matcher(name).matches()) return;
		String old = byUuid.put(uuid, name);
		if (old != null && !old.equalsIgnoreCase(name)) byName.remove(old.toLowerCase(Locale.ROOT), uuid);
		byName.put(name.toLowerCase(Locale.ROOT), uuid);
		version.incrementAndGet();
	}

	public int version() {
		return version.get();
	}

	// null = no badge
	public BadgeList.Holder holder(BadgeList list, String name) {
		if (name == null) return null;
		UUID seen = byName.get(name.toLowerCase(Locale.ROOT));
		if (seen != null) {
			BadgeList.Holder holder = list.byUuid(seen);
			if (holder != null) return holder;
		}
		BadgeList.Holder listed = list.byName(name);
		if (listed == null) return null;
		String current = byUuid.get(listed.uuid());
		// renamed since the list was made, the old name may be someone elses now
		return current == null || current.equalsIgnoreCase(name) ? listed : null;
	}
}
