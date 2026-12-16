package dev.skysurveyor.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.money.PriceBook;
import dev.skysurveyor.report.ReportText;
import dev.skysurveyor.report.ReportText.Part;
import dev.skysurveyor.report.ReportText.Report;
import dev.skysurveyor.report.ReportText.Section;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnpackTest {
	private static final Path SAVES = Path.of("src/test/resources/old-saves/0.28.0-alpha.4");
	// made up
	private static final String PRICES = "{\"bazaarAt\":5,\"binsAt\":6,\"empty\":false,\"prices\":{\"FINE_JADE_GEM\":[26000.0,28000.0,null,2400.0],"
			+ "\"DIVAN_POWDER_COATING\":[null,null,9000000.0]},\"names\":{\"Glossy Gemstone\":\"GLOSSY_GEMSTONE\"}}";

	@Test
	void fromTheText(@TempDir Path dir) throws IOException {
		List<String> journal = Files.readAllLines(SAVES.resolve("journal.jsonl"));
		// session in the middle, others around it: the file comes out in time order
		String session = String.join("\n", journal.subList(100, 110)) + "\n";
		String others = String.join("\n", journal.subList(0, 100)) + "\n" + String.join("\n", journal.subList(110, journal.size())) + "\n";
		long id = new com.google.gson.Gson().fromJson(journal.get(100), JournalEntry.class).sessionId();
		Report report = new Report("AB12", List.of(), List.of(new Section("Game", List.of("Area: Mineshaft", "Window: 2560x1440, GUI scale 3"))),
				List.of(new Part("config", "{\"money\":{}}"), new Part("view", "{\"session\":{\"id\":" + id + "}}"), new Part("session", session),
						new Part("prices", PRICES), new Part("others", others), new Part("hud", "{\"boxes\":[]}")),
				List.of());
		ReportText.Parsed parsed = ReportText.parse(ReportText.text(report));
		List<String> wrote = Unpack.unpack(parsed, null, dir);
		assertEquals(List.of("journal.jsonl", "config.json", "hud.json", "prices.json", "items.json", Unpack.SHOTS), wrote);
		List<String> lines = Files.readAllLines(dir.resolve("journal.jsonl"));
		assertEquals(journal.size(), lines.size());
		assertEquals(journal.get(105), lines.get(105));
		PriceBook book = PriceBook.fromJson(JsonParser.parseString(Files.readString(dir.resolve("prices.json"))).getAsJsonObject());
		assertEquals(28000.0, book.get("FINE_JADE_GEM").sellOffer());
		assertEquals(9000000.0, book.get("DIVAN_POWDER_COATING").lowestBin());
		assertTrue(Files.readString(dir.resolve("items.json")).contains("\"GLOSSY_GEMSTONE\""));
		Properties shots = new Properties();
		shots.load(Files.newBufferedReader(dir.resolve(Unpack.SHOTS)));
		assertEquals("2560", shots.getProperty("width"));
		assertEquals("1440", shots.getProperty("height"));
		assertEquals("3", shots.getProperty("scale"));
		assertEquals(Long.toString(id), shots.getProperty("session"));
	}

	@Test
	void fromAZip(@TempDir Path dir) throws IOException {
		Report report = new Report("AB12", List.of(), List.of(), List.of(new Part("prices", PRICES)), List.of());
		Map<String, byte[]> zip = new LinkedHashMap<>();
		zip.put("report.txt", ReportText.text(report).getBytes(StandardCharsets.UTF_8));
		zip.put("journal.jsonl", "{}\n".getBytes(StandardCharsets.UTF_8));
		zip.put("prices.json", "{\"bazaar\":{}}".getBytes(StandardCharsets.UTF_8));
		zip.put("recordings/2026-12-04_10-00-00.jsonl.gz", new byte[] { 1, 2 });
		zip.put("../outside.txt", new byte[] { 1 });
		Unpack.unpack(ReportText.parse(ReportText.text(report)), zip, dir.resolve("out"));
		Path out = dir.resolve("out");
		assertTrue(Files.exists(out.resolve("journal.jsonl")));
		assertTrue(Files.exists(out.resolve("recordings/2026-12-04_10-00-00.jsonl.gz")));
		assertFalse(Files.exists(out.resolve("report.txt")), "not data");
		assertFalse(Files.exists(dir.resolve("outside.txt")), "zip slip");
		// the zip's own prices.json is the whole book, kept
		assertEquals("{\"bazaar\":{}}", Files.readString(out.resolve("prices.json")));
	}
}
