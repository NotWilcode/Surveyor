package dev.skysurveyor.money;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Matcher;

import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalEntry;

// vanguard sales from trades (design 0.32 s5). u cant trade in a shaft, buyers pay after u left
// window = up to minutes after leaving a shaft w/ a vanguard corpse. coins in count, coins out take off
// not a ShaftEvent: recordings w/ live lines never had it. client thread
public final class VanguardSales {
	// display choice, coin lines come 1 to 40 ms after the done line (recs 11-21, 12-10)
	static final long LINES_MILLIS = 2_000;

	// a coins head in the trade menu, side by column
	public record Item(int slot, String name, List<String> lore) {
	}

	// coins put up in the last trade menu, null = none
	record Menu(String name, Double yours, Double theirs) {
	}

	private record Window(long shaft, long session, long left) {
	}

	private record Trade(long at, String name, Menu menu) {
	}

	private final TextPatterns patterns;
	// last vanguard shaft left, null = none
	private Window window;
	private Menu menu;
	private Trade trade;

	public VanguardSales(TextPatterns patterns) {
		this.patterns = patterns;
	}

	// tab list corpse counts, saved w/ the entry
	public static boolean hasVanguard(JournalEntry entry) {
		if (entry.corpses() == null) return false;
		for (Corpse corpse : entry.corpses()) if (CorpseType.VANGUARD.label().equals(corpse.type())) return true;
		return false;
	}

	public void onShaftLeft(JournalEntry entry) {
		if (hasVanguard(entry)) window = new Window(entry.enteredAt(), entry.sessionId(), entry.endedAt());
	}

	public boolean isMenu(String title) {
		return patterns.matches("trade.menu", TextPatterns.clean(title));
	}

	// open menu, read every few ticks. false = not a trade menu
	public boolean onMenu(String title, List<Item> items) {
		Matcher m = patterns.match("trade.menu", TextPatterns.clean(title));
		if (m == null) return false;
		Double yours = null;
		Double theirs = null;
		for (Item item : items) {
			Double coins = coins(item);
			if (coins == null) continue;
			int column = item.slot() % 9;
			if (column < 4) yours = coins;
			else if (column > 4) theirs = coins;
		}
		menu = new Menu(m.group("name"), yours, theirs);
		return true;
	}

	// exact from "(10,000,000)", else the name ("67 coins")
	private Double coins(Item item) {
		Matcher name = patterns.match("trade.menu_coins", TextPatterns.clean(item.name()));
		if (name == null) return null;
		for (String line : item.lore()) {
			Matcher exact = patterns.match("trade.menu_exact", TextPatterns.clean(line));
			if (exact != null) return (double) TextPatterns.number(exact.group("coins"));
		}
		return amount(name.group("amount"));
	}

	// minutes = the setting, 0 = off. a sale to save, null = none
	public Sale onChat(String legacy, long at, int minutes) {
		String text = TextPatterns.clean(legacy);
		Matcher done = patterns.match("trade.done", text);
		if (done != null) {
			String name = done.group("name");
			trade = new Trade(at, name, menu != null && menu.name().equalsIgnoreCase(name) ? menu : null);
			menu = null;
			return null;
		}
		if (trade == null || at - trade.at() > LINES_MILLIS) return null;
		Matcher in = patterns.match("trade.coins_in", text);
		Matcher out = in == null ? patterns.match("trade.coins_out", text) : null;
		if (in == null && out == null) return null;
		Window open = window;
		if (minutes <= 0 || open == null || trade.at() < open.left() || trade.at() - open.left() > minutes * 60_000L) return null;
		String shown = (in != null ? in : out).group("amount");
		Double chat = amount(shown);
		if (chat == null) return null;
		Double side = trade.menu() == null ? null : in != null ? trade.menu().theirs() : trade.menu().yours();
		double coins = side != null && Math.abs(side - chat) <= step(shown) ? side : chat;
		return new Sale(at, open.shaft(), in != null ? coins : -coins, open.session());
	}

	// "67", "10M", "2.5M", "250k", "1.2B". null = not a number
	static Double amount(String shown) {
		String digits = shown.replace(",", "");
		double times = times(digits);
		if (times != 1) digits = digits.substring(0, digits.length() - 1);
		try {
			return new BigDecimal(digits).doubleValue() * times;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	// one in the last shown digit, chat rounds to it: "10M" 1M, "2.5M" 100k, "67" 1
	static double step(String shown) {
		String digits = shown.replace(",", "");
		double times = times(digits);
		if (times != 1) digits = digits.substring(0, digits.length() - 1);
		int dot = digits.indexOf('.');
		int decimals = dot < 0 ? 0 : digits.length() - dot - 1;
		return times / Math.pow(10, decimals);
	}

	private static double times(String digits) {
		return switch (Character.toLowerCase(digits.charAt(digits.length() - 1))) {
			case 'k' -> 1e3;
			case 'm' -> 1e6;
			case 'b' -> 1e9;
			default -> 1;
		};
	}
}
