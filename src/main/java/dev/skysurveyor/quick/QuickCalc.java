package dev.skysurveyor.quick;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.skysurveyor.hud.HudExpr;
import dev.skysurveyor.hud.HudExpr.Result;
import dev.skysurveyor.hud.HudExpr.Type;
import dev.skysurveyor.hud.HudFormat;
import dev.skysurveyor.hud.HudValue;
import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.money.PriceBook;

// the hud's { } maths w/o the braces, + "item" prices. no tax
public final class QuickCalc {
	// what = tag or item, now = its text right now
	public record Used(String what, String now) {
	}

	// error != null = no answer. exact = coins in full, for the hover
	public record Answer(String text, Type type, String exact, List<Used> used, String note, String error) {
		public boolean ok() {
			return error == null;
		}
	}

	// display choice
	private static final int SHOWN_MATCHES = 3;

	private final Map<String, String> ids;
	private final Map<String, String> lower = new LinkedHashMap<>();
	private final PriceBook book;

	// ids = item name to id
	public QuickCalc(Map<String, String> ids, PriceBook book) {
		this.ids = ids;
		this.book = book;
		ids.keySet().forEach(name -> lower.put(name.toLowerCase(Locale.ROOT), name));
	}

	public Answer run(String typed, HudExpr.Values values) {
		String src = typed.replace("{", "").replace("}", "").strip();
		if (src.isEmpty()) return new Answer("", Type.NUMBER, null, List.of(), null, null);
		List<Used> used = new ArrayList<>();
		List<String> notes = new ArrayList<>();
		HudExpr.Parsed parsed = HudExpr.parse(src, (name, side) -> price(name, side, used, notes));
		if (parsed.error() != null) return error(parsed.error(), used);
		try {
			for (HudExpr.Val v : HudExpr.values(parsed.node())) {
				if (v.value().kind() == HudValue.Kind.TEXT) return error(v.value().tag() + " is text, not a number", used);
				String label = HudExpr.plain(v);
				if (used.stream().anyMatch(u -> u.what().equals(label))) continue;
				Result r = HudExpr.eval(v, values);
				String now = HudExpr.text(r);
				used.add(new Used(label, now));
				if (r.value() == null) notes.add(label + (r.waiting() ? " isn't ready yet" : " has no number right now"));
			}
			Result r = HudExpr.eval(parsed.node(), values);
			String text = HudExpr.text(r);
			String exact = r.type() == Type.COINS && r.value() != null && Double.isFinite(r.value())
					? HudFormat.format(HudValue.Kind.COINS, 1, r.value())
					: null;
			return new Answer(text, r.type(), exact, List.copyOf(used), notes.isEmpty() ? null : String.join(", ", notes), null);
		} catch (HudExpr.Error e) {
			return error(e.getMessage(), used);
		}
	}

	private static Answer error(String why, List<Used> used) {
		return new Answer(HudFormat.MISSING, Type.NUMBER, null, List.copyOf(used), null, why);
	}

	private double price(String typed, String side, List<Used> used, List<String> notes) {
		String name = item(typed);
		String id = ids.get(name);
		String label = name + switch (side) {
			case "buy" -> " (insta-buy)";
			case "npc" -> " (NPC)";
			case "bin" -> " (lowest BIN)";
			default -> " (insta-sell)";
		};
		if (book.isEmpty()) {
			used.add(new Used(label, HudFormat.MISSING));
			notes.add("No prices yet");
			return Double.NaN;
		}
		ItemPrice p = book.get(id);
		Double v = p == null ? null : switch (side) {
			case "buy" -> p.sellOffer();
			case "npc" -> p.npcSell();
			case "bin" -> p.lowestBin();
			default -> p.onBazaar() ? p.buyOrder() : p.lowestBin();
		};
		if (side.isEmpty() && p != null && !p.onBazaar() && v != null) {
			label = name + " (lowest BIN)";
			notes.add(name + " is not on the Bazaar, lowest BIN");
		}
		if (v == null) notes.add("no price for " + label);
		used.add(new Used(label, v == null ? HudFormat.MISSING : HudFormat.format(HudValue.Kind.COINS, 0, v)));
		return v == null ? Double.NaN : v;
	}

	// exact name, else the one item whose name has it
	String item(String typed) {
		String key = typed.toLowerCase(Locale.ROOT);
		String exact = lower.get(key);
		if (exact != null) return exact;
		List<String> fits = new ArrayList<>();
		for (Map.Entry<String, String> e : lower.entrySet()) {
			if (e.getKey().contains(key)) fits.add(e.getValue());
		}
		if (fits.size() == 1) return fits.getFirst();
		if (fits.isEmpty()) throw new HudExpr.Error("no item called \"" + typed + "\"");
		fits.sort(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()));
		String shown = String.join(", ", fits.subList(0, Math.min(SHOWN_MATCHES, fits.size())));
		int more = fits.size() - SHOWN_MATCHES;
		throw new HudExpr.Error("\"" + typed + "\" fits " + fits.size() + " items: " + shown + (more > 0 ? " and " + more + " more" : ""));
	}
}
