package dev.skysurveyor.report;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import dev.skysurveyor.calc.Learner;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.CorpseCount;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.mining.Efficiency;
import dev.skysurveyor.money.Coins;
import dev.skysurveyor.money.Excluded;
import dev.skysurveyor.money.MoneyStats;
import dev.skysurveyor.money.RareDrops;
import dev.skysurveyor.money.SessionMoney;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.money.Spend;
import dev.skysurveyor.money.Valuer;
import dev.skysurveyor.money.Worth;
import dev.skysurveyor.util.Format;

// one session as the journal shows it. the mod writes it, the reader works it out again + diffs
public final class SessionView {
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
	// display choice, under this = same number
	private static final double SAME = 0.005;

	private SessionView() {
	}

	// view = the numbers as data, for the diff
	public record Shown(List<String> session, List<String> shafts, JsonObject view) {
	}

	public static Shown of(SessionSummary session, Valuer valuer, ZoneId zone) {
		return of(session, valuer, Excluded.NONE, zone);
	}

	// valuer = a shafts own, SessionMoney takes the excluded ones out of the sums
	public static Shown of(SessionSummary session, Valuer valuer, Excluded excluded, ZoneId zone) {
		return of(session, valuer, excluded, Spend.NONE, zone);
	}

	// spend = own consumables, the card takes them off too
	public static Shown of(SessionSummary session, Valuer valuer, Excluded excluded, Spend spend, ZoneId zone) {
		JsonObject view = new JsonObject();
		JsonObject sums = new JsonObject();
		Worth worth = new SessionMoney(valuer, excluded, spend).of(session);
		Double shaftCoins = worth.shafts();
		Double outsideCoins = worth.outside();
		Double coins = worth.coins();
		Double perHour = worth.perHour();
		int out = worth.excluded();
		long mined = session.entries().stream().filter(Learner::mined).count();
		sums.addProperty("id", session.id());
		sums.addProperty("shafts", session.shafts());
		sums.addProperty("mined", mined);
		sums.addProperty("lengthMillis", session.lengthMillis());
		sums.addProperty("breakMillis", session.breakMillis());
		sums.addProperty("rateMillis", session.rateMillis());
		sums.addProperty("powder", session.powder());
		sums.addProperty("lapisLooted", session.looted(CorpseType.LAPIS.label()));
		sums.addProperty("avgSpawnMillis", session.averageSearchMillis());
		sums.addProperty("shaftsPerHour", session.shaftsPerHour());
		sums.addProperty("shaftCoins", shaftCoins);
		sums.addProperty("outsideCoins", outsideCoins);
		sums.addProperty("coins", coins);
		sums.addProperty("coinsPerHour", perHour);
		// only when some are, older reports diff clean
		if (out > 0) {
			sums.addProperty("excluded", out);
			sums.addProperty("moneyMillis", worth.moneyMillis());
		}
		// only at avg, older reports diff clean + ReportAgain reads those as dropped
		RareDrops rare = worth.rare();
		if (rare != null) {
			sums.addProperty("rareAvg", rare.avg());
			sums.addProperty("rareDropped", rare.dropped());
		}
		view.add("session", sums);

		List<String> lines = new ArrayList<>();
		lines.add("Length: " + Format.duration(session.lengthMillis()) + ", breaks taken off: " + Format.duration(session.breakMillis()));
		lines.add("Shafts: " + session.shafts() + ", mined " + mined + ", skipped " + (session.shafts() - mined));
		lines.add("Coins: " + coins(coins) + " (shafts " + coins(shaftCoins) + ", outside " + coins(outsideCoins) + ")");
		lines.add("Coins / h: " + coins(perHour) + ", shafts / h: " + (session.shaftsPerHour() == null ? "-" : Format.decimal(session.shaftsPerHour())));
		if (rare != null) lines.add("Rare corpse drops at avg: " + coins(rare.avg()) + " (dropped " + coins(rare.dropped()) + ")");
		if (out > 0) {
			lines.add("Excluded from the money: " + out + (out == 1 ? " shaft, " : " shafts, ") + Format.duration(worth.excludedMillis()) + " inside taken off Coins / h");
		}
		lines.add("Average spawn: " + (session.averageSearchMillis() == null ? "-" : Format.duration(session.averageSearchMillis()))
				+ ", powder " + Format.number(session.powder()) + ", Lapis looted " + session.looted(CorpseType.LAPIS.label()));

		JsonArray shafts = new JsonArray();
		List<String> rows = new ArrayList<>();
		for (JournalEntry entry : session.entries()) {
			ShaftValue value = valuer.value(entry);
			Double net = MoneyStats.net(value);
			JsonObject shaft = new JsonObject();
			shaft.addProperty("at", entry.enteredAt());
			shaft.addProperty("id", entry.shaftId());
			shaft.addProperty("coins", net);
			shaft.addProperty("unpriced", value == null ? 0 : value.unpriced().size());
			if (excluded.has(entry)) shaft.addProperty("excluded", true);
			shafts.add(shaft);
			rows.add(row(entry, value, net, zone) + (excluded.has(entry) ? "  excluded" : ""));
		}
		view.add("shafts", shafts);
		if (!session.mining().isEmpty()) rows.add("outside shafts: " + session.mining().size() + " Sacks batches, " + coins(outsideCoins));
		return new Shown(lines, rows, view);
	}

	// "19:06 JADE_1 mined 12:23 eff 61% 3.4M (gems 2.9M, corpses 0.5M) corpses L 2/2 U 0/1 left: cold"
	private static String row(JournalEntry entry, ShaftValue value, Double net, ZoneId zone) {
		StringBuilder out = new StringBuilder(CLOCK.format(Instant.ofEpochMilli(entry.enteredAt()).atZone(zone)));
		out.append("  ").append(entry.shaftId() == null ? "?" : entry.shaftId());
		out.append("  ").append(Learner.mined(entry) ? "mined " : "skipped ").append(Format.duration(entry.durationMillis()));
		if (entry.searchMillis() != null) out.append("  spawn ").append(Format.duration(entry.searchMillis()));
		Double efficiency = Efficiency.shown(entry.mining());
		if (efficiency != null) out.append("  eff ").append(Format.percent(efficiency));
		out.append("  ").append(coins(net));
		if (value != null) {
			List<String> parts = new ArrayList<>();
			for (ShaftValue.Part part : ShaftValue.Part.values()) {
				double total = value.total(part);
				if (Math.round(total) != 0) parts.add(part.displayName().toLowerCase(java.util.Locale.ROOT) + " " + Coins.format(total));
			}
			if (!parts.isEmpty()) out.append(" (").append(String.join(", ", parts)).append(')');
			if (!value.unpriced().isEmpty()) out.append("  no price: ").append(value.unpriced().size());
		}
		List<String> corpses = new ArrayList<>();
		for (Map.Entry<String, CorpseCount> count : CorpseCounts.of(entry).entrySet()) {
			corpses.add(count.getKey() + " " + count.getValue().looted() + "/" + count.getValue().total());
		}
		if (!corpses.isEmpty()) out.append("  corpses ").append(String.join(" ", corpses));
		if (!entry.campfiresAt().isEmpty()) out.append("  campfires ").append(entry.campfiresAt().size());
		return out.append("  left: ").append(entry.exit() == null ? "?" : entry.exit().toLowerCase(java.util.Locale.ROOT)).toString();
	}

	private static String coins(Double coins) {
		return coins == null ? "no prices" : Coins.format(coins);
	}

	// "session.coins: shown 31.2M, again 39.6M". only what differs
	public static List<String> diff(JsonObject shown, JsonObject again) {
		return diff(shown, again, 1);
	}

	// floor = smallest gap that counts: 1 for coins + millis, less for the calculator's shares
	public static List<String> diff(JsonObject shown, JsonObject again, double floor) {
		List<String> out = new ArrayList<>();
		diff("", shown, again, floor, out);
		return out;
	}

	private static void diff(String path, JsonElement shown, JsonElement again, double floor, List<String> out) {
		if (shown == null || shown.isJsonNull() || again == null || again.isJsonNull()) {
			boolean shownNone = shown == null || shown.isJsonNull();
			boolean againNone = again == null || again.isJsonNull();
			if (shownNone != againNone) out.add(path + ": shown " + text(shown) + ", again " + text(again));
			return;
		}
		if (shown.isJsonObject() && again.isJsonObject()) {
			for (String key : shown.getAsJsonObject().keySet()) {
				diff(path.isEmpty() ? key : path + "." + key, shown.getAsJsonObject().get(key), again.getAsJsonObject().get(key), floor, out);
			}
			for (String key : again.getAsJsonObject().keySet()) {
				// gson leaves nulls out of the json
				if (!shown.getAsJsonObject().has(key) && !again.getAsJsonObject().get(key).isJsonNull()) out.add((path.isEmpty() ? key : path + "." + key) + ": not shown, again " + text(again.getAsJsonObject().get(key)));
			}
			return;
		}
		if (shown.isJsonArray() && again.isJsonArray()) {
			JsonArray a = shown.getAsJsonArray();
			JsonArray b = again.getAsJsonArray();
			if (a.size() != b.size()) out.add(path + ": shown " + a.size() + ", again " + b.size());
			for (int i = 0; i < Math.min(a.size(), b.size()); i++) diff(path + "[" + i + "]", a.get(i), b.get(i), floor, out);
			return;
		}
		if (shown.isJsonPrimitive() && again.isJsonPrimitive() && shown.getAsJsonPrimitive().isNumber() && again.getAsJsonPrimitive().isNumber()) {
			double x = shown.getAsDouble();
			double y = again.getAsDouble();
			if (Math.abs(x - y) > Math.max(floor, SAME * Math.max(Math.abs(x), Math.abs(y)))) out.add(path + ": shown " + text(shown) + ", again " + text(again));
			return;
		}
		if (!shown.equals(again)) out.add(path + ": shown " + text(shown) + ", again " + text(again));
	}

	private static String text(JsonElement value) {
		if (value == null || value.isJsonNull()) return "none";
		if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
			double number = value.getAsDouble();
			if (Math.abs(number) >= 10_000) return Coins.format(number);
			if (number == Math.rint(number)) return Long.toString((long) number);
			// shares + ticks, 4 digits
			return Math.abs(number) < 10 ? new java.math.BigDecimal(number).round(new java.math.MathContext(4)).stripTrailingZeros().toPlainString()
					: Format.decimal(number);
		}
		return value.toString();
	}
}
