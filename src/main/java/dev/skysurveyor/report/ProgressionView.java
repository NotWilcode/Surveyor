package dev.skysurveyor.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.skysurveyor.money.Coins;
import dev.skysurveyor.progression.Goal;
import dev.skysurveyor.progression.ProgressionList;
import dev.skysurveyor.progression.ProgressionList.Row;
import dev.skysurveyor.progression.Valued;

// the progression tab as text + as data for the reader's diff
public final class ProgressionView {
	private ProgressionView() {
	}

	// what the build read besides the files in the zip. built = the upgrade file's stamp, at = when
	public record Inputs(String built, String ability, Set<String> running, Goal goal, long at) {
	}

	// result null = not worked out. full = every row, else the buy order only (48k cap). gear = the reports switch
	public static List<String> lines(String state, ProgressionList.Result result, Inputs in, boolean full, boolean gear) {
		List<String> lines = new ArrayList<>();
		lines.add("Upgrade data: " + in.built() + ", active: " + (in.running().isEmpty() ? "nothing" : String.join(", ", new TreeSet<>(in.running()))));
		if (result == null) {
			lines.add("Not worked out yet (" + state.toLowerCase(Locale.ROOT) + ")");
			return lines;
		}
		lines.add("You now " + Coins.format(result.now()) + " / h");
		if (in.goal() != null) lines.add("Goal: " + in.goal().id() + " step " + (in.goal().tier() + 1));
		if (!result.plan().isEmpty()) {
			lines.add("Buy next:");
			int n = 1;
			for (ProgressionList.PlanStep step : result.plan()) lines.add("  " + n++ + ". " + row(step.row()) + ", then " + Coins.format(step.then()) + " / h");
		}
		if (!full) return lines;
		rows(lines, "All", result.list());
		rows(lines, "No price", result.noPrice());
		rows(lines, "Not worth it", result.notWorth());
		if (gear && !result.leftOut().isEmpty()) {
			lines.add("Stats not known: " + String.join(", ", result.leftOut().stream().map(b -> b.row().id() + " (" + b.item() + ")").toList()));
		}
		if (!result.notSeen().isEmpty()) lines.add("Not seen yet: " + String.join(", ", result.notSeen().stream().map(ProgressionList.Plain::id).toList()));
		if (gear) lines.add("Owned: " + String.join(", ", result.owned().stream().map(p -> p.id() + " " + (p.tier() + 1) + (p.marked() ? " (marked)" : "")).toList()));
		return lines;
	}

	private static void rows(List<String> lines, String title, List<Row> rows) {
		if (rows.isEmpty()) return;
		lines.add(title + ":");
		for (Row r : rows) lines.add("  " + row(r));
	}

	private static String row(Row r) {
		Valued v = r.valued();
		return (r.name() + " " + r.where()).strip() + " [" + r.id() + "]: " + (v.price() == null ? "no price" : Coins.format(v.price())) + ", adds "
				+ Coins.signed(v.gain()) + " / h" + (v.payback() == null ? "" : ", pays back " + String.format(Locale.ROOT, "%.1f", v.payback()) + " h")
				+ (r.unseen() ? " (not seen)" : "") + (r.why() == null ? "" : " (? " + r.why() + ")");
	}

	// null = not worked out
	public static JsonObject data(ProgressionList.Result result) {
		if (result == null) return null;
		JsonObject json = new JsonObject();
		put(json, "now", result.now());
		JsonArray plan = new JsonArray();
		for (ProgressionList.PlanStep step : result.plan()) plan.add(step.row().id() + ":" + step.row().tier());
		json.add("plan", plan);
		JsonObject rows = new JsonObject();
		for (List<Row> list : List.of(result.list(), result.noPrice(), result.notWorth())) {
			for (Row r : list) {
				JsonObject one = new JsonObject();
				one.addProperty("tier", r.tier());
				if (r.valued().price() != null) put(one, "price", r.valued().price());
				put(one, "gain", r.valued().gain());
				rows.add(r.id(), one);
			}
		}
		json.add("rows", rows);
		JsonArray notSeen = new JsonArray();
		for (ProgressionList.Plain p : result.notSeen()) notSeen.add(p.id());
		json.add("notSeen", notSeen);
		JsonObject owned = new JsonObject();
		for (ProgressionList.Plain p : result.owned()) owned.addProperty(p.id(), p.tier());
		json.add("owned", owned);
		return json;
	}

	// inputs + shown in one part. running + ability only live in the game, so the reader needs them
	public static JsonObject part(ProgressionList.Result result, Inputs in, boolean gear) {
		JsonObject json = new JsonObject();
		json.addProperty("built", in.built());
		json.addProperty("at", in.at());
		if (in.ability() != null) json.addProperty("ability", in.ability());
		JsonArray running = new JsonArray();
		new TreeSet<>(in.running()).forEach(running::add);
		json.add("running", running);
		if (in.goal() != null) json.add("goal", ReportParts.GSON.toJsonTree(in.goal()));
		JsonObject shown = data(result);
		if (shown != null && !gear) shown.remove("owned");
		if (shown != null) json.add("shown", shown);
		return json;
	}

	private static void put(JsonObject json, String key, double value) {
		if (Double.isFinite(value)) json.addProperty(key, value);
	}
}
