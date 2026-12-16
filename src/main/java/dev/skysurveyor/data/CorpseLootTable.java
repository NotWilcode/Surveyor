package dev.skysurveyor.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import dev.skysurveyor.util.Resources;

// corpse_loot.txt, avg drops (research/16)
public final class CorpseLootTable {
	// display choice: under 0.35% a roll = rare (design 0.32 s4 lists, flawless at 25 of 6,640 = 0.38% stays common)
	static final double RARE_SHARE = 0.0035;

	// weight -1 = the wiki doesnt know (?)
	public record Row(String id, int amount, int weight, String name) {
	}

	// totalWeight = rows w/o a weight left out
	public record Table(int leastRolls, int mostRolls, List<Row> rows, int totalWeight, List<Row> rareRows) {
		static Table of(int leastRolls, int mostRolls, List<Row> rows) {
			int total = rows.stream().mapToInt(Row::weight).filter(w -> w > 0).sum();
			return new Table(leastRolls, mostRolls, List.copyOf(rows), total, rows.stream().filter(row -> rare(row, total)).toList());
		}

		public double averageRolls() {
			return (leastRolls + mostRolls) / 2.0;
		}

		public boolean rare(Row row) {
			return rare(row, totalWeight);
		}

		// no weight = rare, 0 at avg
		private static boolean rare(Row row, int total) {
			return row.weight() < 0 || row.weight() < RARE_SHARE * total;
		}

		// chat merges an item over rolls. every row of it rare = rare, mixed (lapis handles) = at least the smallest rare amount
		public boolean rareDrop(String id, long count) {
			boolean any = false;
			boolean common = false;
			int least = Integer.MAX_VALUE;
			for (Row row : rows) {
				if (!row.id().equals(id)) continue;
				if (rare(row)) {
					any = true;
					least = Math.min(least, row.amount());
				} else {
					common = true;
				}
			}
			return any && (!common || count >= least);
		}
	}

	// unpriced rows count as 0
	public record Value(double worth, double perRoll, double rolls, List<String> unpriced) {
	}

	private static CorpseLootTable defaults;

	private final Map<String, Table> tables;

	private CorpseLootTable(Map<String, Table> tables) {
		this.tables = Map.copyOf(tables);
	}

	public static synchronized CorpseLootTable defaults() {
		if (defaults == null) {
			List<String> lines = Resources.lines("/skysurveyor/corpse_loot.txt");
			defaults = parse(lines == null ? List.of() : lines);
		}
		return defaults;
	}

	public static CorpseLootTable parse(List<String> lines) {
		Map<String, int[]> rolls = new HashMap<>();
		Map<String, List<Row>> rows = new HashMap<>();
		for (String line : lines) {
			int hash = line.indexOf('#');
			String text = (hash >= 0 ? line.substring(0, hash) : line).strip();
			if (text.isEmpty()) continue;
			int eq = text.indexOf('=');
			if (eq < 0) throw new IllegalArgumentException("Bad corpse loot line: " + line);
			String[] key = text.substring(0, eq).strip().split("\\s+");
			String value = text.substring(eq + 1).strip();
			if (key[0].equals("rolls")) {
				String[] parts = value.split("\\s+");
				rolls.put(key[1], new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])});
			} else if (key[0].equals("loot")) {
				String[] parts = value.split(",", 4);
				String weight = parts[2].strip();
				rows.computeIfAbsent(key[1], k -> new ArrayList<>()).add(new Row(parts[0].strip(), Integer.parseInt(parts[1].strip()),
						weight.equals("?") ? -1 : Integer.parseInt(weight), parts[3].strip()));
			}
		}
		Map<String, Table> tables = new HashMap<>();
		rows.forEach((name, list) -> {
			int[] r = rolls.get(name);
			if (r == null) throw new IllegalArgumentException("No rolls for " + name);
			tables.put(name, Table.of(r[0], r[1], list));
		});
		return new CorpseLootTable(tables);
	}

	// null = no table
	public Table of(String corpseType) {
		return switch (corpseType) {
			case "Umber", "Tungsten" -> tables.get("umber_tungsten");
			case "Lapis" -> tables.get("lapis");
			case "Vanguard" -> tables.get("vanguard");
			default -> null;
		};
	}

	// price null = none. extraRoll = chance of 1 more roll
	public static Value value(Table table, Function<Row, Double> price, double extraRoll) {
		double sum = 0;
		List<String> unpriced = new ArrayList<>();
		for (Row row : table.rows()) {
			if (row.weight() <= 0) continue;
			Double each = price.apply(row);
			if (each == null) {
				if (!unpriced.contains(row.name())) unpriced.add(row.name());
				continue;
			}
			sum += row.weight() * row.amount() * each;
		}
		double perRoll = sum / table.totalWeight();
		double rolls = table.averageRolls() + extraRoll;
		return new Value(perRoll * rolls, perRoll, rolls, List.copyOf(unpriced));
	}
}
