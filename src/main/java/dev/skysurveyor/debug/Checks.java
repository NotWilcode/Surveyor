package dev.skysurveyor.debug;

import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.util.Format;

// the mod checks itself (reports-design 6). one entry per check, thresholds are display choices
public final class Checks {
	// display choices
	static final int UNMATCHED_WARN = 10;
	static final int BLOCKS_FOR_SACKS = 100;
	static final long SACKS_WAIT = 2 * 60_000L;
	static final long PRICES_OLD = 2 * 60 * 60_000L;
	static final long PRICES_WAIT = 60_000L;

	private Checks() {
	}

	public enum Status {
		// bad = something on ur side keeps the mod from working, warn = numbers less right, wait = cant tell yet
		BAD("!!", "§c", 0xFFFF5555),
		WARN("! ", "§6", 0xFFFFAA00),
		WAIT("--", "§7", 0xFF777777),
		OK("ok", "§7", 0xFF55FF55);

		private final String mark;
		private final String text;
		private final int dot;

		Status(String mark, String text, int dot) {
			this.mark = mark;
			this.text = text;
			this.dot = dot;
		}

		public String mark() {
			return mark;
		}

		// colour of its line in the report preview
		public String text() {
			return text;
		}

		public int dot() {
			return dot;
		}
	}

	// fix null = nothing to do
	public record Check(String id, Status status, String name, String line, String fix, String help) {
	}

	// all since this game start unless said. ages -1 = never
	public record Input(long sinceStart, boolean skyblockSeen, boolean areaSeen, int shaftsEntered, int shaftsWithCorpses,
			int blocksBroken, long sinceFirstBlock, int sacksMessages, int unmatched, int overrides, long bazaarAge, long binsAge,
			String lastPriceFailure, int unpriced, int skippedLines, String saveError, long errors, int errorKinds, boolean autoRecord,
			String calculatorMissing, boolean calculatorBuilt) {
	}

	public static List<Check> run(Input in) {
		List<Check> checks = new ArrayList<>();
		checks.add(prices(in));
		checks.add(calculator(in));
		Of skyblock = new Of("skyblock", "SkyBlock seen", null);
		checks.add(in.skyblockSeen() ? skyblock.is(Status.OK, "The scoreboard says SKYBLOCK", null)
				: skyblock.is(Status.WAIT, "Not on SkyBlock since the game started", "Join SkyBlock, then look again."));
		checks.add(corpses(in));
		checks.add(area(in));
		checks.add(sacks(in));
		checks.add(gameText(in));
		checks.add(files(in));
		checks.add(errors(in));
		Of recording = new Of("recording", "Recording", null);
		checks.add(in.autoRecord() ? recording.is(Status.OK, "Auto-record is on", null)
				: recording.is(Status.WARN, "Auto-record is off",
						"A report about something that wasn't noticed needs a recording. Turn Auto-record on below."));
		return checks;
	}

	// only when the game crashed last time
	public static Check lastGame(CrashPickup.Crash crash) {
		return new Check("crash", Status.WARN, "Last game", crash.line(), "Make a report, its zip gets the crash report.",
				"Minecraft writes a crash report when the game crashes. Surveyor picks up the newest one from since the last start.");
	}

	// bad 1st, then warn, wait, ok. same order within
	public static List<Check> sorted(List<Check> checks) {
		List<Check> out = new ArrayList<>();
		for (Status status : Status.values()) {
			for (Check check : checks) {
				if (check.status() == status) out.add(check);
			}
		}
		return out;
	}

	// report lines: "!! Prices: ...", "ok SkyBlock seen, ..."
	public static List<String> lines(List<Check> checks) {
		List<String> lines = new ArrayList<>();
		List<String> fine = new ArrayList<>();
		for (Check check : sorted(checks)) {
			if (check.status() == Status.OK) fine.add(check.name());
			else lines.add(check.status().mark() + " " + check.name() + ": " + check.line());
		}
		if (!fine.isEmpty()) lines.add("ok " + String.join(", ", fine));
		return lines;
	}

	// worst one, for the sidebar dot. null = all ok or waiting
	public static Status worst(List<Check> checks) {
		Status worst = null;
		for (Check check : checks) {
			if (check.status() == Status.BAD) return Status.BAD;
			if (check.status() == Status.WARN) worst = Status.WARN;
		}
		return worst;
	}

	private static Check prices(Input in) {
		String help = "Coins are priced from the Bazaar and lowest BINs. When a fetch fails, the mod keeps the last prices it got, so coins "
				+ "can be off until it works again.";
		Of c = new Of("prices", "Prices", help);
		if (in.bazaarAge() < 0) {
			if (in.sinceStart() < PRICES_WAIT) return c.is(Status.WAIT, "Fetching", null);
			return c.is(Status.BAD, "No Bazaar prices yet" + failure(in), "Coins show once a fetch works. It tries again by itself.");
		}
		if (in.bazaarAge() > PRICES_OLD) {
			return c.is(Status.BAD, "Bazaar not fetched for " + Format.duration(in.bazaarAge()) + failure(in),
					"Coins use the last prices it got. It tries again by itself.");
		}
		if (in.unpriced() > 0) {
			return c.is(Status.WARN, in.unpriced() + (in.unpriced() == 1 ? " item" : " items") + " in your newest session have no price",
					"They count as 0 coins. A report says which.");
		}
		return c.is(Status.OK, "Bazaar " + Format.duration(in.bazaarAge()) + " old", null);
	}

	private static String failure(Input in) {
		return in.lastPriceFailure() == null ? "" : ", " + in.lastPriceFailure();
	}

	private static Check calculator(Input in) {
		String help = "The Calculator tracks your own numbers as you mine. Until it has enough, it uses starting values, shown with their own "
				+ "mark on the Calculator tab.";
		Of c = new Of("calculator", "Calculator", help);
		if (!in.calculatorBuilt()) return c.is(Status.WAIT, "Not worked out yet", null);
		if (in.calculatorMissing() != null) {
			return c.is(Status.WARN, in.calculatorMissing(), "The list is a rough guess until those are yours.");
		}
		return c.is(Status.OK, "Runs on your own numbers", null);
	}

	private static Check corpses(Input in) {
		String help = "Corpses are read from the Frozen Corpses lines in the tab list. Without them the mod sees no corpses, so corpse loot "
				+ "and keys aren't counted.";
		Of c = new Of("corpses", "Corpse list in the tab list", help);
		if (in.shaftsEntered() == 0) return c.is(Status.WAIT, "No shaft since the game started", null);
		if (in.shaftsWithCorpses() == 0) {
			return c.is(Status.BAD,
					"No Frozen Corpses lines in " + in.shaftsEntered() + (in.shaftsEntered() == 1 ? " shaft" : " shafts"),
					"Make sure Hypixel's tab list shows the Frozen Corpses lines in a shaft.");
		}
		return c.is(Status.OK, "Seen in " + in.shaftsWithCorpses() + " of " + in.shaftsEntered() + " shafts",
				null);
	}

	private static Check area(Input in) {
		String help = "The Area line in the tab list tells the mod you're in the Dwarven Mines or a shaft.";
		Of c = new Of("area", "Area in the tab list", help);
		if (!in.skyblockSeen()) return c.is(Status.WAIT, "Not on SkyBlock yet", null);
		if (!in.areaSeen()) {
			return c.is(Status.BAD, "No Area line in the tab list",
					"Make sure Hypixel's tab list shows the Area line.");
		}
		return c.is(Status.OK, "Seen", null);
	}

	private static Check sacks(Input in) {
		String help = "What you mine comes from the Sacks messages in chat. Without them, gems and coins stay empty.";
		Of c = new Of("sacks", "Sacks messages", help);
		if (in.blocksBroken() < BLOCKS_FOR_SACKS || in.sinceFirstBlock() < SACKS_WAIT) {
			return c.is(in.sacksMessages() > 0 ? Status.OK : Status.WAIT,
					in.sacksMessages() > 0 ? in.sacksMessages() + " since the game started" : "Not enough mined yet to tell", null);
		}
		if (in.sacksMessages() == 0) {
			return c.is(Status.BAD, "None after " + in.blocksBroken() + " blocks",
					"Turn the Sacks messages in chat back on in SkyBlock's settings.");
		}
		return c.is(Status.OK, in.sacksMessages() + " since the game started", null);
	}

	private static Check gameText(Input in) {
		String help = "Chat lines with words like corpse or shaft that no pattern matched. Many of them means the game text changed or isn't in "
				+ "English.";
		Of c = new Of("text", "Game text", help);
		if (in.unmatched() >= UNMATCHED_WARN) {
			return c.is(Status.WARN, in.unmatched() + " lines not understood" + overrides(in),
					"Surveyor reads SkyBlock in English. A report shows which lines.");
		}
		if (in.overrides() > 0) {
			return c.is(Status.WARN, in.overrides() + " pattern overrides in use",
					"From skysurveyor/patterns.txt. Delete it once Surveyor has the fix.");
		}
		return c.is(Status.OK, in.unmatched() + " lines not understood, no overrides", null);
	}

	private static String overrides(Input in) {
		return in.overrides() == 0 ? "" : ", " + in.overrides() + " overrides";
	}

	private static Check files(Input in) {
		String help = "Journal, HUD and settings files. A file that couldn't be read is backed up, never overwritten.";
		Of c = new Of("files", "Data files", help);
		if (in.saveError() != null) {
			return c.is(Status.BAD, "Settings couldn't be saved: " + in.saveError(),
					"Check skysurveyor/config.json, a hand edit may have broken it.");
		}
		if (in.skippedLines() > 0) {
			return c.is(Status.WARN, in.skippedLines() + (in.skippedLines() == 1 ? " line" : " lines") + " couldn't be read",
					"They stay in the file. A report helps find out why.");
		}
		return c.is(Status.OK, "All read", null);
	}

	private static Check errors(Input in) {
		String help = "Errors the mod caught and carried on from. Your journal is safe, but something didn't work.";
		Of c = new Of("errors", "Errors", help);
		if (in.errors() > 0) {
			return c.is(Status.WARN, in.errors() + (in.errors() == 1 ? " error" : " errors") + " of " + in.errorKinds()
					+ (in.errorKinds() == 1 ? " kind" : " kinds") + " this game", "Make a report and send it.");
		}
		return c.is(Status.OK, "None this game", null);
	}

	// one check's fixed parts
	private record Of(String id, String name, String help) {
		Check is(Status status, String line, String fix) {
			return new Check(id, status, name, line, fix, help);
		}
	}
}
