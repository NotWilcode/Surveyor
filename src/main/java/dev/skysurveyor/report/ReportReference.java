package dev.skysurveyor.report;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonObject;

import dev.skysurveyor.calc.GuideRun;
import dev.skysurveyor.calc.NumberId;
import dev.skysurveyor.calc.YourNumbers;

// the reader: a players own numbers beside the starting values, furthest off 1st (reports-design 8)
public final class ReportReference {
	// display choice
	static final double FAR = 0.25;

	private ReportReference() {
	}

	// shown = CalcView.data. fiesta from the setup, the starts scale w/ it
	public static List<String> lines(JsonObject shown, GuideRun.Setup setup) {
		if (shown == null || !shown.has("numbers")) return List.of("not shown: the calculator wasn't worked out yet");
		GuideRun.Setup fresh = new GuideRun.Setup(Map.of(), setup.keyLoot(), setup.range(), setup.minedShafts(), null, setup.fiesta(), setup.millis(),
				setup.patchStart());
		YourNumbers starts = GuideRun.run(List.of(), List.of(), List.of(), fresh, entry -> null, entry -> null, null).numbers();
		JsonObject numbers = shown.getAsJsonObject("numbers");
		List<Row> rows = new ArrayList<>();
		for (NumberId id : NumberId.values()) {
			if (!numbers.has(id.name()) || !starts.numbers().containsKey(id)) continue;
			JsonObject num = numbers.getAsJsonObject(id.name());
			String source = num.get("source").getAsString();
			// starting values + calculated ones say nothing about the player
			if (!source.equals(YourNumbers.Source.TRACKED.name()) && !source.equals(YourNumbers.Source.SET.name())) continue;
			if (!num.has("value")) continue;
			double value = num.get("value").getAsDouble();
			double start = starts.get(id);
			Double off = start == 0 ? null : value / start - 1;
			int basis = num.has("basis") ? num.get("basis").getAsInt() : 0;
			String from = YourNumbers.Source.valueOf(source).mark().label() + (basis > 0 && source.equals(YourNumbers.Source.TRACKED.name()) ? ", " + basis + " " + num.get("unit").getAsString() : "");
			rows.add(new Row(id, value, start, off, from));
		}
		rows.sort(Comparator.comparingDouble((Row r) -> r.off() == null ? -1 : Math.abs(Math.log1p(r.off()))).reversed());
		List<String> lines = new ArrayList<>();
		if (rows.isEmpty()) lines.add("none tracked yet");
		int width = rows.stream().mapToInt(r -> r.id().displayName().length()).max().orElse(0);
		for (Row row : rows) {
			String off = row.off() == null ? "" : String.format(Locale.ROOT, "%+.0f%%", row.off() * 100);
			String line = String.format(Locale.ROOT, "%-" + width + "s  %-10s start %-10s %6s  %s", row.id().displayName(), row.id().format(row.value()),
					row.id().format(row.start()), off, row.from());
			String hint = hint(row);
			lines.add(hint == null ? line : line + "  " + hint);
		}
		return lines;
	}

	private record Row(NumberId id, double value, double start, Double off, String from) {
	}

	// null = close to the start
	static String hint(Row row) {
		if (row.off() == null || Math.abs(row.off()) < FAR) return null;
		NumberId id = row.id();
		if (id.kind() == NumberId.Kind.TICKS || id.segment() == NumberId.Segment.GEAR) return "far off, see Gear";
		return switch (id) {
			case EFFICIENCY, SETUP, BOOST -> "far off, how they mine";
			case SPAWN, NOT_MINING, BACK_MINED, COINS_PER_SPAWN -> "far off, spawn method";
			default -> "far off";
		};
	}
}
