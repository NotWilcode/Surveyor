package dev.skysurveyor.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.skysurveyor.calc.GuideRun;
import dev.skysurveyor.progression.Goal;
import dev.skysurveyor.progression.ProgressionList;
import dev.skysurveyor.progression.Upgrades;
import dev.skysurveyor.report.ProgressionView;
import dev.skysurveyor.report.ReportAgain;
import dev.skysurveyor.report.ReportReference;
import dev.skysurveyor.report.ReportText;
import dev.skysurveyor.report.ReportZip;
import dev.skysurveyor.report.SessionView;
import dev.skysurveyor.settings.LiveSettings;

// dev tool, not in the jar. ./gradlew report --args="<report zip, message.txt or any file w/ the pasted report> [--unpack <dir>]"
public final class Report {
	private Report() {
	}

	public static void main(String[] args) throws IOException {
		if (args.length == 0) {
			System.err.println("Give the file w/ the report: ./gradlew report --args=\"message.txt\"");
			System.exit(1);
		}
		Path file = find(args[0]);
		if (file == null) {
			System.err.println("No such file: " + args[0]);
			System.exit(1);
		}
		Map<String, byte[]> zip = file.toString().endsWith(".zip") ? readZip(file) : null;
		String text = zip == null ? Files.readString(file, StandardCharsets.UTF_8)
				: zip.containsKey("report.txt") ? new String(zip.get("report.txt"), StandardCharsets.UTF_8) : "";
		ReportText.Parsed report = ReportText.parse(text);
		if (report == null) {
			System.err.println("No Surveyor report in " + file);
			System.exit(1);
		}
		print(report, zip);
		int unpack = List.of(args).indexOf("--unpack");
		if (unpack >= 0) {
			if (unpack + 1 >= args.length) {
				System.err.println("--unpack needs a folder");
				System.exit(1);
			}
			Path dir = Path.of(args[unpack + 1]).toAbsolutePath();
			List<String> wrote = Unpack.unpack(report, zip, dir);
			System.out.println();
			System.out.println("== Unpacked to " + dir + " ==");
			System.out.println(String.join(", ", wrote));
			System.out.println("Screens: ./gradlew runClientGameTest -Preport=" + dir + " (on the hidden display at their window size)");
			// logs/ since 0.28.1, recordings/ before
			for (String logs : List.of("logs", "recordings")) {
				if (zip != null && wrote.stream().anyMatch(w -> w.startsWith(logs + "/"))) {
					System.out.println("Game logs: ./gradlew replay --args=\"" + dir.resolve(logs) + "/<file> --marks\"");
				}
			}
		}
	}

	// whole zip in memory, its 8 MB at most
	private static Map<String, byte[]> readZip(Path file) throws IOException {
		Map<String, byte[]> files = new LinkedHashMap<>();
		try (ZipInputStream in = new ZipInputStream(Files.newInputStream(file))) {
			ZipEntry entry;
			while ((entry = in.getNextEntry()) != null) {
				if (!entry.isDirectory()) files.put(entry.getName(), in.readAllBytes());
			}
		}
		return files;
	}

	private static String string(Map<String, byte[]> zip, String name) {
		return zip == null || !zip.containsKey(name) ? null : new String(zip.get(name), StandardCharsets.UTF_8);
	}

	// gradle runs in Surveyor/, a path from the project folder works too
	private static Path find(String name) {
		for (Path path : List.of(Path.of(name), Path.of("..").resolve(name))) {
			if (Files.isRegularFile(path)) return path;
		}
		return null;
	}

	// the tab from their files w/ our code. needs the zip, the text has no gear
	private static void progression(ReportText.Parsed report, Map<String, byte[]> zip) {
		String json = report.parts().get("progression");
		if (json == null) return;
		System.out.println();
		System.out.println("== Progression again w/ our code ==");
		ReportText.Section section = report.section("Progression, as shown");
		if (section != null) section.lines().forEach(line -> System.out.println("  " + line));
		JsonObject part = JsonParser.parseString(json).getAsJsonObject();
		if (zip == null || !zip.containsKey(ReportZip.GEAR)) {
			System.out.println("Can't: " + ReportZip.GEAR + " is only in the zip");
			return;
		}
		if (!part.has("shown")) {
			System.out.println("Can't compare: the tab wasn't worked out yet");
			return;
		}
		String ours = Upgrades.current().built();
		if (!ours.equals(part.get("built").getAsString())) System.out.println("Their upgrade data is " + part.get("built").getAsString() + ", ours " + ours);
		Path dir = null;
		try {
			dir = Files.createTempDirectory("surveyor-report");
			Unpack.unpack(report, zip, dir);
			Set<String> running = new HashSet<>();
			part.getAsJsonArray("running").forEach(e -> running.add(e.getAsString()));
			Goal goal = part.has("goal") ? new Gson().fromJson(part.get("goal"), Goal.class) : null;
			ProgressionList.Result again = ProgressionDump.result(dir, new ProgressionDump.Live(part.has("ability") ? part.get("ability").getAsString() : null,
					running, goal, part.has("at") ? (Long) part.get("at").getAsLong() : null));
			List<String> diff = SessionView.diff(part.getAsJsonObject("shown"), ProgressionView.data(again));
			System.out.println(diff.isEmpty() ? "  same as shown: a wrong row is in the data or the model" : "  differs from what the player saw:");
			diff.forEach(line -> System.out.println("    " + line));
		} catch (IOException e) {
			System.out.println("Can't: " + e.getMessage());
		} finally {
			if (dir != null) delete(dir);
		}
	}

	private static void delete(Path dir) {
		try (Stream<Path> files = Files.walk(dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
		} catch (IOException e) {
			// temp, the os clears it
		}
	}

	static void print(ReportText.Parsed report, Map<String, byte[]> zip) {
		System.out.println("Report " + report.id() + ", schema " + report.schema() + (report.schema() > ReportText.SCHEMA
				? " (newer than this reader, " + ReportText.SCHEMA + ")" : ""));
		report.head().forEach((key, value) -> System.out.println(key + ": " + value));
		System.out.println("Whole: " + (report.whole() ? "yes" : "no, the paste was cut off") + ", " + report.parts().size() + " parts ("
				+ String.join(", ", report.parts().keySet()) + ")");
		if (!report.broken().isEmpty()) System.out.println("Parts that didn't decode: " + String.join(", ", report.broken()));
		if (!report.dropped().isEmpty()) System.out.println("Left out for size: " + String.join(", ", report.dropped()));
		System.out.println("Sections: " + String.join(", ", report.sections().stream().map(s -> s.title().endsWith(")") ? s.title() : s.title() + " (" + s.lines().size() + ")").toList()));

		ReportText.Section checks = report.section("Checks");
		if (checks != null) {
			System.out.println();
			System.out.println("== Checks ==");
			checks.lines().forEach(System.out::println);
		}

		System.out.println();
		System.out.println("== Again w/ our code ==");
		ReportAgain.Result again = ReportAgain.of(report);
		if (!again.missing().isEmpty()) {
			System.out.println("Can't, parts missing: " + String.join(", ", again.missing()));
		} else if (again.session() == null) {
			again.diff().forEach(line -> System.out.println("  " + line));
		} else {
			// config.json's own names, not the enums
			com.google.gson.JsonObject money = LiveSettings.toJson(again.settings()).getAsJsonObject("money");
			System.out.println("Session " + again.session().id() + ", " + again.session().shafts() + " shafts. Sell " + money.get("sellPrice")
					+ ", gem tier " + money.get("gemTier") + ", tax " + money.get("bazaarTax") + "%, old shafts " + money.get("oldShafts")
					+ (again.settings().money().isIronman() ? ", Ironman" : ""));
			if (again.diff().isEmpty()) {
				System.out.println("  same as shown: the screens show what the data says. A wrong number is in the data (detection) or the model");
			} else {
				String made = report.head("Made");
				System.out.println("  differs from what the player saw" + (made == null ? "" : " (made w/ " + made + ")") + ":");
				again.diff().forEach(line -> System.out.println("    " + line));
				System.out.println("  same version as ours = live state (cache, threading, HUD). older = changed or fixed since");
			}
			if (!again.unpriced().isEmpty()) {
				System.out.println("  no price:");
				again.unpriced().forEach(line -> System.out.println("    " + line));
			}
		}

		System.out.println();
		System.out.println("== Calculator again w/ our code ==");
		ReportAgain.Calc calc = ReportAgain.calc(report, zip == null ? ReportAgain.Files.NONE
				: new ReportAgain.Files(string(zip, "journal.jsonl"), string(zip, "mining.jsonl"), string(zip, "breaks.jsonl")));
		if (!calc.missing().isEmpty()) {
			System.out.println("Can't: " + String.join("; ", calc.missing()));
		} else {
			GuideRun.Setup setup = calc.setup();
			System.out.println("From " + calc.from() + ". Range " + setup.range().displayName() + ", mined shafts " + setup.minedShafts() + ", key loot "
					+ setup.keyLoot().name().toLowerCase(java.util.Locale.ROOT) + ", Mining Fiesta " + (setup.fiesta() == null ? "unknown"
							: setup.fiesta().name().toLowerCase(java.util.Locale.ROOT)) + ", typed " + setup.typed().keySet());
			if (calc.diff().isEmpty()) {
				System.out.println("  same as shown: the calculator page shows what the data says. A wrong number is in the data or the model");
			} else {
				System.out.println("  differs from what the player saw:");
				calc.diff().forEach(line -> System.out.println("    " + line));
				System.out.println("  same version as ours = live state (a build from before a journal or price change). older = changed since");
			}
		}
		if (calc.setup() != null) {
			System.out.println();
			System.out.println("== Against the starting values (calculator.txt) ==");
			ReportReference.lines(calc.shown(), calc.setup()).forEach(System.out::println);
		}

		progression(report, zip);

		for (String title : List.of("Gear", "Settings not at default", "Errors", "Crash last time", "Game", "Versions")) {
			ReportText.Section section = report.section(title);
			if (section == null) continue;
			System.out.println();
			System.out.println("== " + title + " ==");
			section.lines().forEach(System.out::println);
		}
		for (Map.Entry<String, String> part : report.parts().entrySet()) {
			if (part.getKey().equals("patterns")) {
				System.out.println();
				System.out.println("== Pattern overrides (the numbers above used ours) ==");
				System.out.println(part.getValue());
			}
		}
	}
}
