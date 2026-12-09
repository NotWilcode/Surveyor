package dev.skysurveyor.deployable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.skysurveyor.deployable.DeployableText.Chat;
import dev.skysurveyor.deployable.DeployableText.Despawned;
import dev.skysurveyor.deployable.DeployableText.Removed;
import dev.skysurveyor.deployable.Deployables.Kind;

// time left per name stand, 0.28.4 design slice 3. client thread. the name has no owner, so own = placed right next to u
// or right after the removed line
public final class DeployableTimers {
	// own stand spawns 1 to 2 blocks off (design), scans + ping add some. display choice
	static final double NEAR = 8;
	// removed line came 0.7 and 0.9 s before the new stand (12-06, 11-27). display choice
	static final long REMOVED_MILLIS = 3_000;
	// out of view this long and done = forgotten
	private static final long FORGET_MILLIS = 30_000;
	// use key held w/ one in hand this recently. display choice
	static final long USE_MILLIS = 2_000;
	// tunnel servers remembered for a pick up. display choice
	private static final int SERVERS = 8;

	// a named armor stand seen this scan
	public record Seen(int id, String name, double x, double y, double z) {
	}

	public enum End {
		COUNTDOWN, DESPAWNED, REPLACED, LEFT
	}

	public record Shown(Kind kind, long millis, boolean own) {
	}

	public sealed interface Change {
		Kind kind();
	}

	// picked = own one on this tunnel server again
	public record Started(Kind kind, int id, int seconds, boolean own, boolean picked) implements Change {
	}

	// back in view after counting w/o it
	public record SetAgain(Kind kind, int id, int seconds, long counted, boolean own) implements Change {
	}

	public record Ended(Kind kind, int id, End why, boolean own) implements Change {
	}

	// the shown one ended by its countdown or despawn line, none took over
	public record RanOut(Kind kind) implements Change {
	}

	private static final class Stand {
		final int id;
		final Kind kind;
		final long firstSeen;
		final boolean freshAtFirst;
		int seconds;
		// when this count showed up, or 1st seen
		long valueAt;
		long lastSeen;
		double x;
		double y;
		double z;
		boolean own;
		boolean inView;
		End ended;
		// removed line came, ends once the new one shows or REMOVED_MILLIS on. -1 = no
		long replacedAt = -1;

		Stand(int id, Kind kind, int seconds, long now, boolean fresh) {
			this.id = id;
			this.kind = kind;
			this.seconds = seconds;
			this.firstSeen = now;
			this.valueAt = now;
			this.freshAtFirst = fresh;
		}

		long left(long now) {
			return seconds * 1000L - (now - valueAt);
		}
	}

	private final DeployableText text;
	private final Deployables deployables;
	private final Map<Integer, Stand> stands = new LinkedHashMap<>();
	private final Map<Kind, Long> removedAt = new HashMap<>();
	private final Map<Kind, Long> usedAt = new HashMap<>();
	// server -> own stand ids left alive there
	private final Map<String, Set<Integer>> left = new LinkedHashMap<>();
	private final List<Change> changes = new ArrayList<>();
	private String server;
	private double px;
	private double py;
	private double pz;
	private boolean hasPlayer;
	private Integer shownId;

	public DeployableTimers(DeployableText text) {
		this.text = text;
		this.deployables = text.deployables();
	}

	// every scan, the stands in view now + where u stand
	public void onScan(long now, List<Seen> seen, double x, double y, double z) {
		px = x;
		py = y;
		pz = z;
		hasPlayer = true;
		Set<Integer> ids = new HashSet<>();
		for (Seen s : seen) {
			DeployableText.Stand read = text.stand(s.name());
			if (read == null) continue;
			ids.add(s.id());
			Stand stand = stands.get(s.id());
			// ids dont come back soon, but a higher count = a new one
			if (stand != null && (stand.kind != read.kind() || stand.ended != null && read.seconds() > stand.seconds)) {
				stands.remove(s.id());
				stand = null;
			}
			if (stand == null) {
				stand = start(now, s, read);
			} else {
				see(now, stand, s, read.seconds());
			}
			stand.x = s.x();
			stand.y = s.y();
			stand.z = s.z();
			stand.lastSeen = now;
			stand.inView = true;
		}
		for (Stand stand : stands.values()) {
			if (!ids.contains(stand.id)) stand.inView = false;
		}
	}

	private Stand start(long now, Seen s, DeployableText.Stand read) {
		boolean fresh = deployables.fresh(read.seconds());
		Stand stand = new Stand(s.id(), read.kind(), read.seconds(), now, fresh);
		Long removed = removedAt.get(read.kind());
		Long used = usedAt.get(read.kind());
		boolean near = dist(s.x(), s.y(), s.z()) <= NEAR || used != null && now - used <= USE_MILLIS;
		Set<Integer> mine = server == null ? null : left.get(server);
		boolean picked = mine != null && mine.contains(s.id());
		stand.own = fresh && (near || removed != null && now - removed <= REMOVED_MILLIS) || picked;
		if (stand.own && removed != null && fresh) removedAt.remove(read.kind());
		if (stand.own && !picked) replaceOlder(stand);
		stands.put(s.id(), stand);
		changes.add(new Started(stand.kind, stand.id, stand.seconds, stand.own, picked));
		return stand;
	}

	private void see(long now, Stand stand, Seen s, int seconds) {
		if (stand.ended != null) return;
		if (!stand.inView) {
			long counted = stand.left(now);
			stand.seconds = seconds;
			stand.valueAt = now;
			changes.add(new SetAgain(stand.kind, stand.id, seconds, counted, stand.own));
			return;
		}
		if (seconds != stand.seconds) {
			stand.seconds = seconds;
			stand.valueAt = now;
		}
	}

	// u only have one of a kind out per server
	private void replaceOlder(Stand fresh) {
		for (Stand stand : stands.values()) {
			if (stand != fresh && stand.own && stand.ended == null && stand.kind == fresh.kind && stand.firstSeen <= fresh.firstSeen) {
				end(stand, End.REPLACED);
			}
		}
	}

	public void onChat(long now, String legacy) {
		Chat chat = text.chat(legacy);
		switch (chat) {
			case null -> {
			}
			case Removed removed -> {
				// stand can come a scan before the line
				Stand newest = null;
				for (Stand stand : stands.values()) {
					if (stand.kind != removed.kind() || stand.ended != null || !stand.freshAtFirst || now - stand.firstSeen > REMOVED_MILLIS) continue;
					if (newest == null || stand.firstSeen > newest.firstSeen) newest = stand;
				}
				if (newest == null) {
					removedAt.put(removed.kind(), now);
					// keep it till the new stand shows, ending now gave a "none" title in the gap (12-02 JADE_1)
					for (Stand stand : stands.values()) {
						if (stand.own && stand.ended == null && stand.kind == removed.kind()) stand.replacedAt = now;
					}
				} else {
					newest.own = true;
					replaceOlder(newest);
				}
			}
			case Despawned despawned -> {
				Stand last = null;
				for (Stand stand : stands.values()) {
					if (!stand.own || stand.ended != null || stand.kind != despawned.kind()) continue;
					if (last == null || stand.left(now) < last.left(now)) last = stand;
				}
				if (last != null) end(last, End.DESPAWNED);
			}
		}
	}

	// use key down w/ this one in hand, an aotv hop right after can take u past NEAR
	public void onUse(long now, Kind kind) {
		usedAt.put(kind, now);
	}

	// scoreboard look, null = none or a shaft
	public void onServer(String server) {
		if (server == null) return;
		boolean first = this.server == null;
		this.server = server;
		// stands can load b4 the scoreboard, pick them up now
		Set<Integer> mine = first ? left.get(server) : null;
		if (mine == null) return;
		for (Stand stand : stands.values()) {
			if (stand.ended == null && mine.contains(stand.id)) stand.own = true;
		}
	}

	// wasInShaft = before the change. own ones stay on a tunnel server, picked up if u come back
	public void onWorldChange(long now, boolean wasInShaft) {
		if (server != null && !wasInShaft) {
			Set<Integer> mine = new HashSet<>();
			for (Stand stand : stands.values()) {
				if (stand.own && stand.ended == null && stand.left(now) > 0) mine.add(stand.id);
			}
			left.remove(server);
			if (!mine.isEmpty()) left.put(server, mine);
			while (left.size() > SERVERS) left.remove(left.keySet().iterator().next());
		}
		for (Stand stand : stands.values()) {
			if (stand.ended == null && stand.left(now) > 0) end(stand, End.LEFT);
		}
		stands.clear();
		removedAt.clear();
		usedAt.clear();
		server = null;
		hasPlayer = false;
		shownId = null;
	}

	// every tick. what happened since the last one
	public List<Change> tick(long now, boolean inShaft) {
		for (Stand stand : stands.values()) {
			if (stand.ended == null && stand.replacedAt >= 0 && now - stand.replacedAt > REMOVED_MILLIS) end(stand, End.REPLACED);
			if (stand.ended == null && stand.left(now) <= 0) end(stand, End.COUNTDOWN);
		}
		Stand before = shownId == null ? null : stands.get(shownId);
		Stand shown = shownStand(now, inShaft);
		if (before != null && shown == null && (before.ended == End.COUNTDOWN || before.ended == End.DESPAWNED)) {
			changes.add(new RanOut(before.kind));
		}
		shownId = shown == null ? null : shown.id;
		for (Iterator<Stand> it = stands.values().iterator(); it.hasNext();) {
			Stand stand = it.next();
			if ((stand.ended != null || stand.left(now) <= 0) && !stand.inView && now - stand.lastSeen > FORGET_MILLIS) it.remove();
		}
		List<Change> out = List.copyOf(changes);
		changes.clear();
		return out;
	}

	// null = none counts for u now
	public Shown shown(long now, boolean inShaft) {
		Stand best = shownStand(now, inShaft);
		return best == null ? null : new Shown(best.kind, best.left(now), best.own);
	}

	// own one 1st (doubles in a shaft, unknown which buff wins), else most time left
	private Stand shownStand(long now, boolean inShaft) {
		Stand best = null;
		for (Stand stand : stands.values()) {
			if (!counts(stand, now, inShaft)) continue;
			if (best == null || stand.own && !best.own || stand.own == best.own && stand.left(now) > best.left(now)) best = stand;
		}
		return best;
	}

	// shaft: anyones, lower lanterns only in range. tunnels: own only
	private boolean counts(Stand stand, long now, boolean inShaft) {
		if (stand.ended != null || stand.left(now) <= 0) return false;
		if (!inShaft) return stand.own;
		return stand.kind.wholeShaft() || hasPlayer && dist(stand.x, stand.y, stand.z) <= deployables.range();
	}

	private void end(Stand stand, End why) {
		stand.ended = why;
		changes.add(new Ended(stand.kind, stand.id, why, stand.own));
	}

	private double dist(double x, double y, double z) {
		double dx = x - px;
		double dy = y - py;
		double dz = z - pz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}
}
