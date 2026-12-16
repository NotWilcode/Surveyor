package dev.skysurveyor.ability;

import java.util.HashMap;
import java.util.Map;

import dev.skysurveyor.ability.AbilityText.Widget;
import dev.skysurveyor.mining.MiningMeter;

// one cooldown for every pickaxe ability (patch 0.20.6, research/15). design in docs/pickaxe-cooldown-design.md
// client thread, or replay
public final class AbilityTimer {
	// widget shows N while N to N+1 s are left
	static final long SECOND = 1_000;
	// hypixel redoes the widget every 3 s (9,692 of 10,038 steps, recs 11-08 to 12-04)
	static final long UPDATE_MILLIS = 3_000;
	// widget still shows the last state till its next update
	static final long STALE_MILLIS = UPDATE_MILLIS + 500;
	// a hit this recent = mining. display choice
	public static final long MINING_MILLIS = 5_000;
	// last cycles msg can come after the next use, up to 1.2 s (recs 11-21 to 12-03), 1.6 s after ready (design doc).
	// display choice, no cooldown is near this short. a shaft reset comes after a world change
	static final long LATE_CHAT_MILLIS = 10_000;
	// no expired msg came, stop saying active. display choice
	static final long ACTIVE_MAX_MILLIS = 60_000;
	// shaft reset msg comes 0.6 to 2.2 s before the mod sees the shaft (138 entries, 57 logs). display choice
	static final long ENTRY_HOLD_MILLIS = 4_000;
	// reset msg can come up to 38 ms before the world change is seen (16 of 118 entries). display choice
	static final long WARP_SETTLE_MILLIS = 250;
	// available comes 0 to 1.6 s after ready (design doc)
	static final long CHAT_LATE_MILLIS = 2_000;
	// reset msg was up to 382 ms before the world change (player logs 12-10 to 12-15), so wait before learning. display choice
	static final long LEARN_SETTLE_MILLIS = 1_000;

	public enum Phase {
		ACTIVE,
		COOLDOWN,
		READY,
		// ready but a boost now isnt back before the freeze, view(now, holding)
		HOLD
	}

	// millis: ACTIVE left, COOLDOWN left, READY sat unused while mining. null = not known / not mining
	public record View(String ability, Phase phase, Long millis) {
	}

	private final Map<String, Long> lengths = new HashMap<>();
	private final Map<String, Long> activeLengths = new HashMap<>();

	// from the widget, or the last use
	private String ability;
	private boolean running;
	private boolean seenCooldown;
	// -1 = no use seen this cycle (joined mid cooldown)
	private long usedAt = -1;
	private String usedAbility;
	private boolean usedInShaft;
	// -1 = not known yet
	private long readyAt = -1;
	private long readySince = -1;
	// where ready can be, from the widget + cooldown msgs
	private boolean window;
	private long lo;
	private long hi;
	// false once a chat or Available ended it early, no length to learn then
	private boolean learnable;
	private long activeUntil = -1;
	private boolean activeOpen;
	private Widget lastWidget;
	private long lastHit = Long.MIN_VALUE / 2;
	private long miningSince = -1;
	private boolean alerted;
	// world change since the last use: an available msg then is the shaft reset, not a late one
	private boolean warpedSinceUse;
	private long worldAt = Long.MIN_VALUE / 2;
	// last available msg that counted
	private long availableAt = Long.MIN_VALUE / 2;
	// it ended the cooldown way early (a reset), so a warp may still come. normal readys dont wait
	private boolean availableEarly;
	// a reset doesnt cancel hypixels old available msg, it still comes at the old ready (log 12-10 20:00, 1:44:09)
	private long cutReadyAt = -1;
	// reset w/ no known ready: that old msg can come anytime, learn nothing from the next one
	private boolean cutUnknown;
	// once per use
	private boolean chatDone;
	// length from use to available msg, when no widget or cooldown msg gave one
	private String chatKey;
	private long chatLength;
	private long chatAt;

	public void onUse(long now, String used, boolean inShaft) {
		learnFromChat();
		chatDone = cutUnknown;
		cutUnknown = false;
		ability = used;
		usedAbility = used;
		usedAt = now;
		usedInShaft = inShaft;
		running = true;
		seenCooldown = true;
		window = false;
		learnable = true;
		alerted = false;
		warpedSinceUse = false;
		Long length = lengths.get(key(used, inShaft));
		readyAt = length == null ? -1 : now + length;
		Long active = activeLengths.get(used);
		activeUntil = active == null ? -1 : now + active;
		// boost is the only one w/ an expired msg
		activeOpen = active == null && MiningMeter.BOOST.equals(used);
		// using it is mining
		onHit(now);
	}

	public void onExpired(long now, String expired) {
		if (!expired.equals(usedAbility) || usedAt < 0) return;
		long took = now - usedAt;
		if (took > 0 && took < ACTIVE_MAX_MILLIS) activeLengths.put(expired, took);
		activeUntil = -1;
		activeOpen = false;
	}

	// also the shaft reset
	public void onAvailable(long now, String available) {
		// pattern matches any "X is now available!", only a name the widget or a use gave
		if (ability == null || !ability.equals(available)) return;
		if (running && usedAt >= 0 && !warpedSinceUse && now - usedAt < LATE_CHAT_MILLIS) return;
		if (fromBeforeTheReset(now)) return;
		if (usedAt >= 0 && available.equals(usedAbility) && !window && !warpedSinceUse && !chatDone) {
			chatDone = true;
			chatKey = key(usedAbility, usedInShaft);
			chatLength = now - usedAt;
			chatAt = now;
		}
		availableAt = now;
		// inside the timers own 1 s window = a normal ready, no wait
		availableEarly = !running || readyAt < 0 || readyAt - now > SECOND;
		ability = available;
		endActive();
		endNow(now);
	}

	// no expired msg comes after a warp (MiningMeter, 3/3 recs)
	public void onWorldChange(long now) {
		worldAt = now;
		warpedSinceUse = true;
		// that msg was the shaft reset
		if (chatKey != null) cutUnknown = true;
		chatKey = null;
		endActive();
	}

	// the reset's ready alert is dropped, the entry title shows instead. true = dropped one
	public boolean onShaftEntered(long now) {
		if (!heldBack(now)) return false;
		boolean dropped = !alerted;
		alerted = true;
		availableAt = Long.MIN_VALUE / 2;
		return dropped;
	}

	// rounded up: N-1 to N s left
	public void onCooldown(long now, int seconds) {
		startIfIdle(now);
		narrow(now + (seconds - 1) * SECOND, now + seconds * SECOND);
	}

	// every read, null = no widget in tab. same widget twice = nothing new
	public void onWidget(long now, Widget widget) {
		Widget before = lastWidget;
		lastWidget = widget;
		if (widget == null || widget.equals(before)) return;
		if (widget == Widget.NONE) {
			ability = null;
			return;
		}
		ability = widget.ability();
		// a switch renames it, no new number
		if (before != null && before.seconds() == widget.seconds()) return;
		if (widget.ready()) {
			// the update before the use
			if (running && usedAt >= 0 && now - usedAt < STALE_MILLIS) return;
			endNow(now);
			return;
		}
		startIfIdle(now);
		long from = now + widget.seconds() * SECOND;
		// 1st look, it may have shown this for a whole update already
		boolean changedNow = before != null && before.ability() != null;
		narrow(changedNow ? from : from - UPDATE_MILLIS, from + SECOND);
	}

	public void onHit(long now) {
		if (now - lastHit > MINING_MILLIS) miningSince = now;
		lastHit = now;
	}

	public boolean mining(long now) {
		return now - lastHit <= MINING_MILLIS;
	}

	// every tick. learns the length when it runs out
	public void tick(long now) {
		if (chatKey != null && now - chatAt >= LEARN_SETTLE_MILLIS) learnFromChat();
		if (!running || readyAt < 0 || now < readyAt) return;
		running = false;
		readySince = readyAt;
		if (learnable && window && usedAt >= 0) lengths.put(key(usedAbility, usedInShaft), readyAt - usedAt);
	}

	// true once per cooldown, at ready. inMines = mines or a shaft, elsewhere it waits for a hit there
	public boolean alert(long now, boolean inMines) {
		if (alerted || !seenCooldown || running || ability == null || !inMines && !mining(now) || heldBack(now)) return false;
		alerted = true;
		return true;
	}

	// null = nothing to show
	public View view(long now) {
		if (usedAbility != null && usedAt >= 0 && now - usedAt < ACTIVE_MAX_MILLIS && (activeOpen || activeUntil > now)) {
			return new View(usedAbility, Phase.ACTIVE, activeOpen ? null : activeUntil - now);
		}
		if (ability == null) return null;
		if (running && (readyAt < 0 || now < readyAt)) return new View(ability, Phase.COOLDOWN, readyAt < 0 ? null : readyAt - now);
		if (!seenCooldown || !mining(now)) return new View(ability, Phase.READY, null);
		long since = Math.max(readySince < 0 ? now : Math.min(readySince, now), miningSince);
		return new View(ability, Phase.READY, now - since);
	}

	// holding = BoostHold's, ready turns into hold
	public View view(long now, boolean holding) {
		View view = view(now);
		if (holding && view != null && view.phase() == Phase.READY) return new View(view.ability(), Phase.HOLD, null);
		return view;
	}

	public boolean running() {
		return running;
	}

	// last full cooldown in a shaft this game, null = none yet. never a typed number, so sky mall + mayhem count
	public Long shaftLength(String ability) {
		return ability == null ? null : lengths.get(key(ability, true));
	}

	// -1 = not known
	public long readyAt() {
		return running ? readyAt : -1;
	}

	// an available msg near a warp waits for a shaft entry, up to ENTRY_HOLD_MILLIS late
	private boolean heldBack(long now) {
		long since = now - availableAt;
		if (since < 0 || since >= ENTRY_HOLD_MILLIS) return false;
		long afterWarp = availableAt - worldAt;
		return availableEarly && since < WARP_SETTLE_MILLIS || afterWarp >= -WARP_SETTLE_MILLIS && afterWarp <= ENTRY_HOLD_MILLIS;
	}

	private void startIfIdle(long now) {
		if (running) return;
		// a cycle w/o a use we saw, its ready gets a sound too. not a stale reading right after ready
		if (readySince < 0 || now - readySince > STALE_MILLIS) alerted = false;
		running = true;
		seenCooldown = true;
		usedAt = -1;
		learnable = false;
		window = false;
		readyAt = -1;
	}

	private void endActive() {
		activeUntil = -1;
		activeOpen = false;
	}

	private void endNow(long now) {
		if (!running) return;
		if (readyAt < 0 || readyAt > now) {
			if (readyAt > now + CHAT_LATE_MILLIS) cutReadyAt = readyAt;
			else if (readyAt < 0 && warpedSinceUse) cutUnknown = true;
			readyAt = now;
			learnable = false;
		}
		tick(now);
	}

	// the last cycles msg, after a reset and a new use
	private boolean fromBeforeTheReset(long now) {
		if (cutReadyAt < 0 || now < cutReadyAt - SECOND) return false;
		boolean late = now <= cutReadyAt + CHAT_LATE_MILLIS;
		cutReadyAt = -1;
		return late && running && usedAt >= 0 && (readyAt < 0 || readyAt - now > CHAT_LATE_MILLIS);
	}

	// the msg is a bit late, so a length the widget gave stays unless its really another one (sky mall)
	private void learnFromChat() {
		if (chatKey == null) return;
		Long known = lengths.get(chatKey);
		if (known == null || Math.abs(known - chatLength) > CHAT_LATE_MILLIS) lengths.put(chatKey, chatLength);
		chatKey = null;
	}

	// keeps what fits both, a reading that fits none (sky mall, reset) starts over
	private void narrow(long from, long to) {
		if (window && from < hi && to > lo) {
			lo = Math.max(lo, from);
			hi = Math.min(hi, to);
		} else {
			lo = from;
			hi = to;
			window = true;
		}
		readyAt = (lo + hi) / 2;
	}

	// mayhem only works in shafts
	private static String key(String ability, boolean inShaft) {
		return inShaft ? ability + " in shaft" : ability;
	}
}
