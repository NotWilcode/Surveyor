package dev.skysurveyor.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftEvent.ShaftEntered;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;

// mayhem can come before the scoreboard id
public final class EntryTitle {
	// display choices, not game numbers
	static final long FADE_IN_MILLIS = 250;
	static final long FADE_OUT_MILLIS = 500;
	// same lines this long, then the chat line goes out
	static final long CHAT_SETTLE_MILLIS = 1_000;
	public static final String CHAT_PREFIX = "§b[Surveyor] ";

	// alpha 0 to 1. title "" = hidden
	public record Text(String title, List<String> lines, float alpha) {
	}

	// key = what counts as news: the shafts own values, verdict only there or not, so a price refresh or a hud value isnt
	public record Look(Text text, List<String> key) {
	}

	private final Function<Shaft, Look> look;
	private Shaft shaft;
	private long shownAt;
	private long changedAt;
	private List<String> lastKey;
	private Shaft chatShaft;
	private long chatChangedAt;
	private List<String> chatKey;

	// default template, no hud values. tests
	public EntryTitle(ShaftNames names, Predicate<String> hasFossil) {
		this(names, hasFossil, shaft -> null);
	}

	public EntryTitle(ShaftNames names, Predicate<String> hasFossil, Function<Shaft, String> verdict) {
		this(shaft -> look(EntryTemplate.DEFAULT, HudData.of(EntryShaft.atEntry(shaft, hasFossil, null, null, null), names),
				EntryShaft.atEntry(shaft, hasFossil, null, null, shaft.corpses().isEmpty() ? null : verdict.apply(shaft)), names));
	}

	public EntryTitle(Function<Shaft, Look> look) {
		this.look = look;
	}

	public Shaft currentShaft() {
		return shaft;
	}

	// base = the huds values, the shafts own go on top
	public static Look look(EntryTemplate template, HudData base, EntryShaft shaft, ShaftNames names) {
		EntryTemplate.Rendered shown = template.render(base.withShaft(shaft, names));
		// a verdict showing up is news, its text changing isnt (from PR 3)
		EntryTemplate.Rendered news = template.render(HudData.of(shaft.withVerdict(shaft.verdict() == null ? null : "v"), names));
		return new Look(new Text(shown.title() == null ? "" : shown.title(), shown.shown(), 1), news.key());
	}

	public void onEvent(ShaftEvent event, long now) {
		switch (event) {
			case ShaftEntered entered -> {
				shaft = entered.shaft();
				shownAt = now;
				changedAt = now;
				lastKey = null;
				chatShaft = entered.shaft();
				chatKey = null;
			}
			case ShaftLeft left -> {
				shaft = null;
				chatShaft = null;
			}
			default -> {
			}
		}
	}

	// null = nothing to show
	public Text text(long now, double seconds) {
		return text(now, seconds, FADE_IN_MILLIS, FADE_OUT_MILLIS);
	}

	public Text text(long now, double seconds, long fadeInMillis, long fadeOutMillis) {
		if (shaft == null || shaft.id() == null) return null;
		Look shown = look.apply(shaft);
		if (!shown.key().equals(lastKey)) {
			if (lastKey != null) changedAt = now;
			lastKey = shown.key();
		}
		long left = Math.round(seconds * 1000) - (now - changedAt);
		if (left <= 0) {
			shaft = null;
			return null;
		}
		Text text = shown.text();
		if (text.title().isEmpty() && text.lines().isEmpty()) return null;
		float in = Math.min(1, (now - shownAt) / (float) Math.max(1, fadeInMillis));
		float out = Math.min(1, left / (float) Math.max(1, fadeOutMillis));
		return new Text(text.title(), text.lines(), Math.max(0, Math.min(in, out)));
	}

	// once per shaft, when the lines settled. a client side line, never sent
	public String chat(long now) {
		if (chatShaft == null || chatShaft.id() == null) return null;
		Look shown = look.apply(chatShaft);
		if (!shown.key().equals(chatKey)) {
			chatKey = shown.key();
			chatChangedAt = now;
			return null;
		}
		if (now - chatChangedAt < CHAT_SETTLE_MILLIS) return null;
		chatShaft = null;
		return chatLine(shown.text());
	}

	// null = nothing in it
	public static String chatLine(Text text) {
		List<String> parts = new ArrayList<>();
		if (!text.title().isEmpty()) parts.add(text.title());
		parts.addAll(text.lines());
		if (parts.isEmpty()) return null;
		return CHAT_PREFIX + String.join("§8, ", parts.stream().map(p -> p.startsWith("§") ? p : "§f" + p).toList());
	}
}
