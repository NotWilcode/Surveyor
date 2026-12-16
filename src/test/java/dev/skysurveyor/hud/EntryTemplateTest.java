package dev.skysurveyor.hud;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.data.FossilSpots;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.detection.RecordingReplay;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftTracker;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.CorpseCounts;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalFile;
import dev.skysurveyor.recorder.RecordingFiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class EntryTemplateTest {
	private static final ShaftNames NAMES = ShaftNames.defaults();
	private static final String VERDICT = "§aMine: +1.2M §7over leaving";

	// the entry title till 0.30.0-alpha.7, line for line
	private record Old(String title, List<String> lines) {
		static Old of(String type, String variant, List<Corpse> corpses, boolean fossil, List<String> mayhem, String verdict) {
			List<String> lines = new ArrayList<>();
			String list = corpses(corpses);
			if (list != null) lines.add(list);
			if (fossil) lines.add("§dFossil");
			for (String buff : mayhem) lines.add("§7Mayhem: §f" + buff);
			if (list != null && verdict != null) lines.add(verdict);
			return new Old(NAMES.coloredName(type, variant), lines);
		}

		static String corpses(List<Corpse> corpses) {
			if (corpses.isEmpty()) return null;
			Map<String, Integer> counts = new LinkedHashMap<>();
			for (String type : CorpseType.ORDER) counts.put(type, 0);
			for (Corpse corpse : corpses) counts.merge(corpse.type(), 1, Integer::sum);
			List<String> parts = new ArrayList<>();
			counts.forEach((type, count) -> {
				if (count == 0) return;
				parts.add(CorpseType.color(type) + (count == 1 ? type : count + " " + type));
			});
			return "§f" + corpses.size() + (corpses.size() == 1 ? " corpse: " : " corpses: ") + String.join("§7, ", parts);
		}
	}

	private static EntryShaft shaft(String type, String variant, List<String> corpses, List<String> mayhem, String event, String fiesta,
			String verdict) {
		List<Corpse> list = corpses.stream().map(t -> new Corpse(t, false)).toList();
		return new EntryShaft(type, variant, list, CorpseCounts.of(list, List.of()), mayhem, event, fiesta,
				FossilSpots.defaults().has(type + "_" + variant), verdict);
	}

	private static EntryTemplate.Rendered render(EntryTemplate template, EntryShaft shaft) {
		return template.render(HudData.of(shaft, NAMES));
	}

	private static String line(String text, EntryShaft shaft) {
		return EntryTemplate.line(text, Map.of(), HudData.of(shaft, NAMES));
	}

	// every saved shaft in the old saves, w/ and w/o a verdict, w/ the huds example values under it
	@Test
	void defaultIsTheOldTitleToTheByte() throws Exception {
		int checked = 0;
		for (Path dir : OldSaves.withFile("journal.jsonl")) {
			for (JournalEntry entry : new JournalFile(dir.resolve("journal.jsonl"), Runnable::run).load().get()) {
				if (entry.shaftId() == null) continue;
				for (String verdict : new String[] {null, VERDICT}) {
					EntryShaft shaft = EntryShaft.of(entry, FossilSpots.defaults()::has, null).fresh().withVerdict(verdict);
					Old old = Old.of(shaft.type(), shaft.variant(), entry.corpses(), shaft.fossil(), entry.mayhemBuffs(),
							shaft.corpses().isEmpty() ? null : verdict);
					if (shaft.corpses().isEmpty()) shaft = shaft.withVerdict(null);
					for (HudData base : List.of(HudData.of(shaft, NAMES), HudData.EXAMPLE.withShaft(shaft, NAMES))) {
						EntryTemplate.Rendered now = EntryTemplate.DEFAULT.render(base.withShaft(shaft, NAMES));
						assertEquals(old.title(), now.title(), entry.shaftId());
						assertEquals(old.lines(), now.shown(), entry.shaftId());
					}
					checked++;
				}
			}
		}
		assertTrue(checked > 200, "checked " + checked);
	}

	// whole logs, every step a shaft is known: 2 recordings + the newest 3 game logs (surveyorGameLogs)
	@Test
	void defaultIsTheOldTitleThroughWholeLogs() throws Exception {
		List<Path> logs = new ArrayList<>(List.of(RecordingReplay.RECORDINGS.resolve("2026-11-15_16-10-29.jsonl"),
				RecordingReplay.RECORDINGS.resolve("2026-11-21_19-12-23.jsonl.gz")));
		String gameLogs = System.getProperty("skysurveyor.gameLogs");
		if (gameLogs != null && Files.isDirectory(Path.of(gameLogs))) {
			try (var list = Files.list(Path.of(gameLogs))) {
				List<Path> all = list.filter(RecordingFiles::isRecording).sorted().toList();
				logs.addAll(all.subList(Math.max(0, all.size() - 3), all.size()));
			}
		}
		int[] steps = {0};
		java.util.Set<String> shafts = new java.util.HashSet<>();
		for (Path log : logs) {
			if (!Files.exists(log)) continue;
			Shaft[] in = {null};
			ShaftTracker tracker = new ShaftTracker(TextPatterns.defaults(), event -> {
				if (event instanceof ShaftEvent.ShaftEntered e) in[0] = e.shaft();
				if (event instanceof ShaftEvent.ShaftLeft) in[0] = null;
			});
			RecordingReplay.replay(log, tracker, t -> {
				Shaft shaft = in[0];
				if (shaft == null || shaft.id() == null) return;
				EntryShaft facts = EntryShaft.atEntry(shaft, FossilSpots.defaults()::has, null, null, null);
				Old old = Old.of(facts.type(), facts.variant(), shaft.corpses(), facts.fossil(), shaft.mayhemBuffs(), null);
				EntryTemplate.Rendered now = EntryTemplate.DEFAULT.render(HudData.EXAMPLE.withShaft(facts, NAMES));
				assertEquals(old.title(), now.title(), log + " " + t);
				assertEquals(old.lines(), now.shown(), log + " " + t);
				steps[0]++;
				shafts.add(shaft.id().id() + "@" + shaft.enteredAt());
			}, t -> {
			});
		}
		assumeTrue(steps[0] > 0, "no logs here");
		System.out.println("entry title: " + shafts.size() + " shafts, " + steps[0] + " steps the same");
	}

	@Test
	void unknownTypeAndNoColourStillTheSame() {
		EntryShaft shaft = shaft("ZZZZ", "1", List.of("Lapis", "Glacite", "Lapis"), List.of(), null, null, null);
		Old old = Old.of("ZZZZ", "1", shaft.corpses(), false, List.of(), null);
		EntryTemplate.Rendered now = render(EntryTemplate.DEFAULT, shaft);
		assertEquals(old.title(), now.title());
		assertEquals(old.lines(), now.shown());
	}

	@Test
	void emptyValuesHideTheLine() {
		EntryShaft onyx = shaft("ONYX", "2", List.of("Umber", "Umber"), List.of(), null, null, null);
		assertNull(line("&7Mayhem: &f{mayhem}", onyx), "no buff");
		assertNull(line("&dFossil {fossil}", onyx), "no fossil");
		assertNull(line("{event} {fiesta}", onyx), "all empty");
		assertEquals("§fJust text", line("Just text", onyx), "no values, always there");
		assertEquals("§7Corpses: §f2 -", line("&7Corpses: &f{corpse_count} {mayhem}", onyx), "one value keeps the part, empty shows as on the hud");
		assertEquals("§7Corpses: §f2", line("&7Corpses: &f{corpse_count} &f{mayhem}", onyx), "a colour starts a new part");
		assertEquals("§7{nope}", line("&7{nope}", onyx), "a typo shows as typed");
	}

	@Test
	void aCountOfZeroIsEmpty() {
		EntryShaft onyx = shaft("ONYX", "2", List.of("Umber", "Umber"), List.of(), null, null, null);
		assertNull(line("&9Lapis: &f{corpses:lapis}", onyx));
		assertEquals("§6Umber: §f2", line("&6Umber: &f{corpses:umber}", onyx));
		// a colour starts a part, a part w/ only empty values goes
		assertEquals("§62 U", line("&9{corpses:lapis} L &6{corpses:umber} U &7{corpses:tungsten} T", onyx));
		// before the tab list: not known, so empty too
		EntryShaft early = shaft("ONYX", "2", List.of(), List.of(), null, null, null);
		assertNull(line("&6Umber: &f{corpses:umber}", early));
		assertNull(line("{corpse_count}", early));
		// 0 in maths is a real number
		assertEquals("§f0", line("{corpses:lapis - corpses:lapis}", onyx));
	}

	@Test
	void eachNewValue() {
		EntryShaft fair = shaft("FAIR", "1", List.of("Lapis", "Vanguard", "Lapis"), List.of("Cold Resistance"), "Fortunate Freezing",
				"Fiesta + flask", VERDICT);
		assertEquals("§f2", line("{corpses:lapis}", fair));
		assertEquals("§f1", line("{corpses:vanguard}", fair));
		assertNull(line("{corpses:tungsten}", fair));
		assertEquals("§f3", line("{corpse_count}", fair));
		assertEquals("§f3 corpses: §92 Lapis§7, §bVanguard", line("{corpse_list}", fair));
		assertEquals("§fCold Resistance", line("{mayhem}", fair));
		assertEquals("§fFortunate Freezing", line("{event}", fair));
		assertEquals("§fFiesta + flask", line("{fiesta}", fair));
		assertEquals("§aMine: +1.2M §7over leaving", line("{verdict}", fair));
		// value colour comes back after a coloured value
		assertEquals("§aMine: +1.2M §7over leaving§e!", line("&e{verdict}!", fair));
		EntryShaft jade = shaft("JADE", "1", List.of(), List.of(), null, null, null);
		assertEquals("§dFossil", line("&d{fossil}", jade), "jade 1 has one (fossil_spots.txt)");
		assertEquals("§aJade 1", line("{shaft_name}", jade));
		// live: loots count, so not looted goes down
		List<Corpse> corpses = List.of(new Corpse("Lapis", true), new Corpse("Lapis", false));
		EntryShaft live = new EntryShaft("JADE", "1", corpses, CorpseCounts.of(corpses, List.of()), List.of(), null, null, true, null);
		assertEquals("§f1", line("{corpses:lapis}", live));
		assertEquals("§f2", line("{corpses:lapis}", live.fresh()), "at entry nothing's looted");
	}

	@Test
	void corpsesStillMeansTheOldText() {
		HudExpr.Parsed old = HudExpr.parse("corpses");
		assertEquals(HudValue.SHAFT_CORPSES, ((HudExpr.Val) old.node()).value());
		HudExpr.Parsed left = HudExpr.parse("corpses:umber");
		assertEquals(HudValue.CORPSES_LEFT, ((HudExpr.Val) left.node()).value());
		assertEquals("umber", ((HudExpr.Val) left.node()).target());
		assertEquals("corpses:umber", HudExpr.plain(left.node()));
		assertEquals("corpses:lapis", HudExpr.plain(HudExpr.parse("corpses:lapis").node()), "lapis is pinned, else it reads as {corpses}");
		assertEquals("{corpses:lapis}", HudBoxText.tag(HudValue.CORPSES_LEFT, null, "lapis", 0));
		assertEquals(HudValue.CORPSES_LEFT, ((HudExpr.Val) HudExpr.parse("corpses_left:tungsten").node()).value(), "its id works too");
	}

	@Test
	void presets() {
		EntryShaft jade = shaft("JADE", "1", List.of("Lapis", "Lapis", "Lapis", "Tungsten"), List.of("Mining Fortune"), null, null, null);
		EntryTemplate.Rendered compact = render(EntryTemplate.Preset.COMPACT.template, jade);
		assertEquals("§aJade 1", compact.title());
		assertEquals(List.of("§93 L §71 T §dFossil"), compact.shown());
		EntryTemplate.Rendered types = render(EntryTemplate.Preset.ONE_PER_TYPE.template, jade);
		assertEquals(List.of("§9Lapis: §f3", "§7Tungsten: §f1", "§dFossil", "§7Mayhem: §fMining Fortune"), types.shown());
		assertNull(types.lines().get(1), "no umber");
		assertEquals(EntryTemplate.Preset.DEFAULT, EntryTemplate.DEFAULT.preset());
		assertNull(EntryTemplate.DEFAULT.withTitle("{shaft_type}").preset(), "a change = own");
		assertEquals(EntryTemplate.Preset.COMPACT, new EntryTemplate("{shaft_name}", EntryTemplate.Preset.COMPACT.template.lines(), "").preset());
	}

	@Test
	void rulesColourValues() {
		EntryShaft jade = shaft("JADE", "1", List.of("Lapis", "Lapis", "Lapis"), List.of(), null, null, null);
		EntryTemplate template = new EntryTemplate("{shaft_name}", List.of("Lapis {corpses:lapis}"), "{corpses:lapis} >= 3 &a");
		assertEquals(List.of("§fLapis §a3"), render(template, jade).shown());
		assertEquals(List.of("§fLapis 3"), render(template.withRules("{corpses:lapis} >= 4 &a"), jade).shown());
		assertTrue(template.withLines(List.of("{nope}")).hints(HudData.of(jade, NAMES)).getFirst().startsWith("§cLine 1: {nope}: not a value"));
	}

	@Test
	void hudValuesWork() {
		EntryShaft jade = shaft("JADE", "1", List.of("Lapis"), List.of(), null, null, null);
		HudData data = HudData.EXAMPLE.withShaft(jade, NAMES);
		assertEquals("§7Coins: §f14.8M", EntryTemplate.line("&7Coins: &f{coins}", Map.of(), data));
		assertEquals("§aJade 1§f 1", EntryTemplate.line("{shaft_name} {corpses:lapis}", Map.of(), data), "the shafts own beat the huds");
	}

	@Test
	void tidyKeepsTheLook() {
		assertEquals("§aJade 1", EntryTemplate.tidy("§f§aJade 1§f"));
		assertEquals("§a§lBold", EntryTemplate.tidy("§l§a§lBold"));
		assertEquals("§fA §7B", EntryTemplate.tidy("§fA §7B  §f"));
		assertEquals("", EntryTemplate.tidy("§f"));
	}

	@Test
	void parts() {
		assertEquals(List.of("&9{corpses:lapis} L ", "&6{corpses:umber} U"), EntryTemplate.parts("&9{corpses:lapis} L &6{corpses:umber} U"));
		assertEquals(List.of("A &&9 b"), EntryTemplate.parts("A &&9 b"), "escaped");
		assertEquals(List.of("x &lbold"), EntryTemplate.parts("x &lbold"), "a style isnt a new part");
		assertEquals(List.of("{a &9 b}"), EntryTemplate.parts("{a &9 b}"), "not inside braces");
	}
}
