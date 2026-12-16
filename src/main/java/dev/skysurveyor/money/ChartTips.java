package dev.skysurveyor.money;

import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.util.Format;

// "" = small gap
public final class ChartTips {
	private ChartTips() {
	}

	// coins null = no prices, perHour null = under rate min. rateCoins = coins w/ rare drops at avg
	public record SessionCoins(Double coins, Double perHour, Double rateCoins) {
		public SessionCoins(Double coins, Double perHour) {
			this(coins, perHour, coins);
		}
	}

	// avg of every timed shaft, not of session avgs
	public static List<String> spawn(List<SessionSummary> oldestFirst) {
		List<SessionSummary> timed = oldestFirst.stream().filter(s -> s.averageSearchMillis() != null).toList();
		List<Long> shafts = timed.stream().flatMap(s -> s.entries().stream()).map(JournalEntry::searchMillis)
				.filter(m -> m != null).sorted().toList();
		List<String> lines = new ArrayList<>();
		if (shafts.isEmpty()) return lines;
		long average = Math.round(shafts.stream().mapToLong(Long::longValue).average().orElse(0));
		lines.add("§fAvg spawn §e" + Format.duration(average));
		lines.add("");
		lines.add("§7From §f" + shafts.size() + " §7timed shafts in §f" + timed.size() + (timed.size() == 1 ? " §7session" : " §7sessions"));
		lines.add("§7Median shaft §f" + Format.duration(Math.round(median(shafts))));
		if (shafts.size() >= 4) {
			lines.add("§7Middle half §f" + Format.duration(shafts.get(shafts.size() / 4)) + " §7to §f"
					+ Format.duration(shafts.get((shafts.size() * 3 - 1) / 4)));
		}
		lines.add("");
		long fasterSessions = timed.stream().filter(s -> s.averageSearchMillis() < average).count();
		lines.add("§7Sessions faster than avg §f" + fasterSessions + " of " + timed.size() + " §8(" + Format.percent(fasterSessions, timed.size()) + ")");
		long fasterShafts = shafts.stream().filter(m -> m < average).count();
		lines.add("§7Shafts faster than avg §f" + Format.percent(fasterShafts, shafts.size()));
		long fastest = timed.stream().mapToLong(SessionSummary::averageSearchMillis).min().orElse(0);
		long slowest = timed.stream().mapToLong(SessionSummary::averageSearchMillis).max().orElse(0);
		if (timed.size() > 1) {
			lines.add("§7Fastest session §a" + Format.duration(fastest) + "§7, slowest §c" + Format.duration(slowest));
		}
		// else itd show an older one
		if (timed.size() > 1 && average > 0 && timed.getLast() == oldestFirst.getLast()) {
			long latest = timed.getLast().averageSearchMillis();
			double change = (average - latest) / (double) average;
			lines.add("");
			lines.add("§7Latest session §f" + Format.duration(latest) + " §7(" + (Math.round(change * 100) == 0 ? "same as avg"
					: change > 0 ? "§a" + Format.percent(change) + " faster§7" : "§c" + Format.percent(-change) + " slower§7") + ")");
		}
		return lines;
	}

	public static List<String> coins(List<SessionCoins> oldestFirst, long totalMillis) {
		List<String> lines = new ArrayList<>();
		double total = 0;
		double rateTotal = 0;
		boolean priced = false;
		for (SessionCoins session : oldestFirst) {
			if (session.coins() == null) continue;
			total += session.coins();
			rateTotal += session.rateCoins() == null ? session.coins() : session.rateCoins();
			priced = true;
		}
		Double average = priced ? JournalStats.perHour(rateTotal, totalMillis) : null;
		List<SessionCoins> rated = oldestFirst.stream().filter(s -> s.perHour() != null).toList();
		if (average == null || rated.isEmpty()) return lines;
		lines.add("§fAvg coins / h " + CoinBreakdown.coins(average));
		lines.add("");
		lines.add("§7Coins " + CoinBreakdown.coins(total) + " §7in §f" + Format.duration(totalMillis) + " §8(total / time shafting)");
		List<Double> rates = rated.stream().map(SessionCoins::perHour).sorted().toList();
		lines.add("§7Median session " + CoinBreakdown.coins(median(rates)) + " §7/ h");
		if (rates.size() > 1) {
			lines.add("§7Best session " + CoinBreakdown.coins(rates.getLast()) + " §7/ h, worst " + CoinBreakdown.coins(rates.getFirst()) + " §7/ h");
		}
		lines.add("");
		long above = rates.stream().filter(r -> r > average).count();
		lines.add("§7Sessions above avg §f" + above + " of " + rates.size() + " §8(" + Format.percent(above, rates.size()) + ")");
		long earning = oldestFirst.stream().filter(s -> s.coins() != null && Math.round(s.coins()) > 0).count();
		long counted = oldestFirst.stream().filter(s -> s.coins() != null).count();
		lines.add("§7Sessions that made coins §f" + earning + " of " + counted + " §8(" + Format.percent(earning, counted) + ")");
		if (counted > 1 && total > 0) {
			double best = oldestFirst.stream().filter(s -> s.coins() != null).mapToDouble(SessionCoins::coins).max().orElse(0);
			if (best > 0) lines.add("§7Best session made §f" + Format.percent(best / total) + " §7of all coins");
		}
		// else itd show an older one
		if (rates.size() > 1 && average > 0 && rated.getLast() == oldestFirst.getLast()) {
			double latest = rated.getLast().perHour();
			double change = (latest - average) / average;
			lines.add("");
			lines.add("§7Latest session " + CoinBreakdown.coins(latest) + " §7/ h (" + (Math.round(change * 100) == 0 ? "same as avg"
					: change > 0 ? "§a+" + Format.percent(change) + "§7 vs avg" : "§c-" + Format.percent(-change) + "§7 vs avg") + ")");
		}
		return lines;
	}

	// even count = avg of middle 2
	private static double median(List<? extends Number> sorted) {
		int middle = sorted.size() / 2;
		double upper = sorted.get(middle).doubleValue();
		return sorted.size() % 2 == 1 ? upper : (sorted.get(middle - 1).doubleValue() + upper) / 2;
	}
}
