package dev.skysurveyor.hud;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.data.FossilSpots;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.CorpseCount;

// a shafts own values for templates + the hud. type null = no id yet. event, fiesta, verdict null = none
public record EntryShaft(String type, String variant, List<Corpse> corpses, Map<String, CorpseCount> counts, List<String> mayhem,
		String event, String fiesta, boolean fossil, String verdict) {

	// live, loots count
	public static EntryShaft live(Shaft shaft, Predicate<String> hasFossil, String event, String fiesta, String verdict) {
		String type = shaft.id() == null ? null : shaft.id().type();
		String variant = shaft.id() == null ? null : shaft.id().variant();
		boolean fossil = shaft.id() != null && hasFossil.test(shaft.id().id());
		return new EntryShaft(type, variant, List.copyOf(shaft.corpses()), CorpseCounts.of(shaft), List.copyOf(shaft.mayhemBuffs()), event,
				fiesta, fossil, verdict);
	}

	// as u walked in: nothing looted, so a loot in the title time changes nothing
	public static EntryShaft atEntry(Shaft shaft, Predicate<String> hasFossil, String event, String fiesta, String verdict) {
		return live(shaft, hasFossil, event, fiesta, verdict).fresh();
	}

	// a saved shaft, fresh() for how it was at entry. no event or verdict saved
	public static EntryShaft of(JournalEntry entry, Predicate<String> hasFossil, String fiesta) {
		String id = entry.shaftId();
		int cut = id == null ? -1 : id.indexOf('_');
		String type = cut < 0 ? null : id.substring(0, cut);
		String variant = cut < 0 ? null : id.substring(cut + 1);
		return new EntryShaft(type, variant, entry.corpses(), CorpseCounts.of(entry), entry.mayhemBuffs(), null, fiesta,
				id != null && hasFossil.test(id), null);
	}

	public EntryShaft fresh() {
		List<Corpse> unlooted = corpses.stream().map(c -> new Corpse(c.type(), false)).toList();
		return new EntryShaft(type, variant, unlooted, CorpseCounts.of(unlooted, List.of()), mayhem, event, fiesta, fossil, verdict);
	}

	public EntryShaft withVerdict(String text) {
		return new EntryShaft(type, variant, corpses, counts, mayhem, event, fiesta, fossil, text);
	}

	// f.e. "Jade 1", null = no id
	public String name(ShaftNames names) {
		return type == null ? null : names.shaftName(type, variant);
	}

	// null = tab list not read yet
	public Long left(String corpseType) {
		if (counts.isEmpty()) return null;
		CorpseCount count = counts.get(corpseType);
		return count == null ? 0L : (long) (count.total() - count.looted());
	}

	public Long count() {
		return corpses.isEmpty() ? null : (long) corpses.size();
	}

	// "3 corpses: 2 Lapis, Umber" in paint codes, the old entry title line. null = none known
	public String corpseList() {
		if (corpses.isEmpty()) return null;
		Map<String, Integer> byType = new LinkedHashMap<>();
		for (String t : CorpseType.ORDER) byType.put(t, 0);
		for (Corpse corpse : corpses) byType.merge(corpse.type(), 1, Integer::sum);
		List<String> parts = new ArrayList<>();
		byType.forEach((t, n) -> {
			if (n == 0) return;
			parts.add(HudData.PAINT + CorpseType.color(t).substring(1) + (n == 1 ? t : n + " " + t));
		});
		String comma = HudData.PAINT + "7, ";
		return corpses.size() + (corpses.size() == 1 ? " corpse: " : " corpses: ") + String.join(comma, parts) + HudData.BACK;
	}

	// never 2 in 302 of nicks shafts, so joined
	public String mayhemText() {
		return mayhem.isEmpty() ? null : String.join(", ", mayhem);
	}

	// made up, for the editor + settings preview. not game data
	public static List<EntryShaft> examples() {
		return List.of(
				made("JADE", "1", List.of("Lapis", "Lapis", "Lapis", "Tungsten"), List.of("Mining Fortune"), "Fortunate Freezing", null,
						"§aMine: +4.1M §7over leaving"),
				made("ONYX", "2", List.of("Umber", "Umber"), List.of(), null, null, "§cSkip: -2.3M §7over leaving"),
				made("FAIR", "1", List.of("Lapis", "Vanguard"), List.of("Cold Resistance"), null, "Fiesta", null));
	}

	private static EntryShaft made(String type, String variant, List<String> corpseTypes, List<String> mayhem, String event, String fiesta,
			String verdict) {
		boolean fossil = FossilSpots.defaults().has(type + "_" + variant);
		List<Corpse> list = corpseTypes.stream().map(t -> new Corpse(t, false)).toList();
		return new EntryShaft(type, variant, list, CorpseCounts.of(list, List.of()), mayhem, event, fiesta, fossil, verdict);
	}
}
