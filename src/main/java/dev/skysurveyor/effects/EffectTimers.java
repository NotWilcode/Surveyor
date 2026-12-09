package dev.skysurveyor.effects;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

// only counts on skyblock (effects pause offline, nick 11-22). client thread
public final class EffectTimers {
	// footer lags the eat ~2.5s, old time would undo a reset (rec 2026-11-08). display choice
	static final long FOOTER_IGNORE_MILLIS = 5_000;
	// count drop clears timers this close to 0. display choice
	// = our overshoot only (half a footer step + save gap)
	static final long ENDING_MILLIS = 30_000;
	// splash msg comes after the potion left ur hand. display choice, first guess
	static final long BUFF_ITEM_MILLIS = 10_000;
	// splash: BUFF! chat then the count drop, 0.1 s apart (12-08 log). one use. display choice
	static final long SAME_USE_MILLIS = 2_000;
	// smaller fixes ride w/ the next timed save
	static final long SAVE_CHANGE_MILLIS = 2_000;
	// suspend or a hang shouldnt eat the timers
	static final long MAX_STEP_MILLIS = 10_000;

	private final EffectText text;
	private final Map<Consumable, Long> left = new EnumMap<>(Consumable.class);
	private final Map<Consumable, Long> startedAt = new EnumMap<>(Consumable.class);
	private final Map<Consumable, Seen> seen = new EnumMap<>(Consumable.class);
	private Held held;
	private Integer footerCount;
	private Integer widgetCount;
	// hud's note waits, see WidgetNote
	private boolean tabMissing;
	private Long lastTick;
	private int version;
	// ran out since the last take, for the alert. not set by a load or a fix
	private final List<Consumable> ranOut = new ArrayList<>();
	// own uses since the last take, for consumables.jsonl. not the tab or a load
	private final List<Used> used = new ArrayList<>();

	// splash = a splash potion, costs a bit more
	public record Used(Consumable consumable, long at, boolean splash) {
	}

	private record Held(int slot, Consumable consumable, int count, EffectTime duration, boolean splash) {
	}

	// at = last in hand
	private record Seen(EffectTime duration, long at) {
	}

	public EffectTimers(EffectText text) {
		this.text = text;
	}

	// every change but the countdown, for saving
	public int version() {
		return version;
	}

	public Long left(Consumable consumable) {
		return left.get(consumable);
	}

	public boolean isEmpty() {
		return left.isEmpty();
	}

	public Map<Consumable, Long> all() {
		return new EnumMap<>(left);
	}

	public void tick(long now, boolean running) {
		if (running && lastTick != null && !left.isEmpty()) {
			long step = Math.clamp(now - lastTick, 0, MAX_STEP_MILLIS);
			left.replaceAll((c, ms) -> ms - step);
			List<Consumable> done = new ArrayList<>();
			left.forEach((c, ms) -> {
				if (ms <= 0) done.add(c);
			});
			if (!done.isEmpty()) {
				done.forEach(left::remove);
				ranOut.addAll(done);
				version++;
			}
		}
		lastTick = now;
	}

	// every tick. name null = empty. used = use key or right-click just now
	public void onHeld(long now, int slot, String legacyName, int count, Supplier<List<String>> lore, boolean used) {
		Consumable consumable = text.item(legacyName);
		if (held != null && held.consumable() != null && held.slot() == slot && used && held.duration() != null) {
			boolean gone = consumable == held.consumable() && count == held.count() - 1 || legacyName == null && held.count() == 1;
			// eating again resets to full (nick 11-22)
			if (gone) start(held.consumable(), held.duration().millis(), now, held.splash());
		}
		if (held != null && held.consumable() != null && held.duration() != null) {
			seen.put(held.consumable(), new Seen(held.duration(), now));
		}
		if (held != null && held.slot() == slot && held.consumable() == consumable && held.count() == count && consumable != null) return;
		EffectTime duration = consumable == null ? null : text.duration(lore.get());
		if (duration != null) seen.put(consumable, new Seen(duration, now));
		held = new Held(slot, consumable, count, duration, legacyName != null && legacyName.contains("Splash"));
	}

	// splash backup, f.e. count drop missed the use window
	public void onChat(long now, String legacy) {
		Consumable consumable = text.buff(legacy);
		if (consumable == null) return;
		Long started = startedAt.get(consumable);
		if (started != null && now - started < FOOTER_IGNORE_MILLIS) return;
		Seen s = seen.get(consumable);
		// BUFF! is the splash msg
		if (s != null && now - s.at() <= BUFF_ITEM_MILLIS) start(consumable, s.duration().millis(), now, true);
	}

	public void onFooter(long now, EffectText.Footer footer) {
		if (footer == null) return;
		correctAll(footer.shown(), now);
		Integer count = footer.count();
		// widget counts the same end, once is enough
		if (count != null && footerCount != null && count < footerCount && widgetCount == null) ended(footerCount - count, footer.shown().keySet());
		if (count != null) footerCount = count;
	}

	// every 10 ticks. widget null = not in tab
	public void onTab(long now, boolean skyblock, boolean tabHasWidgets, EffectText.Widget widget) {
		if (widget != null) {
			correctAll(widget.shown(), now);
			if (widgetCount != null && widget.count() < widgetCount) ended(widgetCount - widget.count(), widget.shown().keySet());
		}
		// widget is per area, a new one starts its own count
		widgetCount = widget == null ? null : widget.count();
		tabMissing = skyblock && tabHasWidgets && (widget == null || leftOut(now, widget));
	}

	// true = widget off or skips a timer, right now
	public boolean tabMissing() {
		return tabMissing;
	}

	// a running one the widget skips = effect amount too low
	private boolean leftOut(long now, EffectText.Widget widget) {
		for (Map.Entry<Consumable, Long> e : left.entrySet()) {
			if (e.getValue() > 2 * ENDING_MILLIS && !fresh(e.getKey(), now) && !widget.shown().containsKey(e.getKey())) return true;
		}
		return false;
	}

	private void correctAll(Map<Consumable, EffectTime> shown, long now) {
		shown.forEach((consumable, time) -> {
			if (!fresh(consumable, now)) correct(consumable, time);
		});
	}

	// tab lags the eat
	private boolean fresh(Consumable consumable, long now) {
		Long started = startedAt.get(consumable);
		return started != null && now - started < FOOTER_IGNORE_MILLIS;
	}

	// /effects opened by the player
	public void onScreen(Map<Consumable, EffectTime> shown) {
		if (shown == null) return;
		// polled while open, so clamp or it never counts down
		shown.forEach(this::correct);
	}

	// "45m" = 45:00 to 45:59, a count inside that stays
	private void correct(Consumable consumable, EffectTime time) {
		Long ms = left.get(consumable);
		long low = time.millis();
		long high = time.millis() + time.step() - 1;
		long fixed = ms == null ? low + time.step() / 2 : Math.clamp(ms, low, high);
		if (ms == null || fixed != ms) set(consumable, fixed);
	}

	// fewer in the footer = the ones about to end are gone
	private void ended(int howMany, Set<Consumable> stillShown) {
		List<Consumable> ending = new ArrayList<>();
		left.forEach((c, ms) -> {
			if (ms < ENDING_MILLIS && !stillShown.contains(c)) ending.add(c);
		});
		ending.sort(Comparator.comparing(left::get));
		for (int i = 0; i < Math.min(howMany, ending.size()); i++) {
			left.remove(ending.get(i));
			ranOut.add(ending.get(i));
		}
		if (!ending.isEmpty()) version++;
	}

	private void start(Consumable consumable, long millis, long now, boolean splash) {
		Long before = startedAt.put(consumable, now);
		set(consumable, millis);
		if (before == null || now - before >= SAME_USE_MILLIS) used.add(new Used(consumable, now, splash));
	}

	private void set(Consumable consumable, long millis) {
		if (millis <= 0) {
			if (left.remove(consumable) != null) version++;
			return;
		}
		Long was = left.put(consumable, millis);
		if (was == null || Math.abs(was - millis) > SAVE_CHANGE_MILLIS) version++;
	}

	// ended at 0 or by a count drop, since the last call
	public List<Consumable> takeRanOut() {
		if (ranOut.isEmpty()) return List.of();
		List<Consumable> out = List.copyOf(ranOut);
		ranOut.clear();
		return out;
	}

	// held drop or splash, since the last call
	public List<Used> takeUsed() {
		if (used.isEmpty()) return List.of();
		List<Used> out = List.copyOf(used);
		used.clear();
		return out;
	}

	// effects.json
	public Map<String, Long> saved() {
		Map<String, Long> out = new LinkedHashMap<>();
		left.forEach((c, ms) -> out.put(c.id(), ms));
		return out;
	}

	// live ones win, a load can come after an eat
	public void restore(Map<String, Long> saved) {
		saved.forEach((id, ms) -> {
			Consumable c = Consumable.byId(id);
			if (c != null && ms != null && ms > 0 && !left.containsKey(c)) left.put(c, ms);
		});
	}
}
