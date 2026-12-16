package dev.skysurveyor.money;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.OldSaves;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.util.SmallFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

// the set, file + toggle. sums w/ it in SessionMoneyTest
// real journal (0.28.0-alpha.4)
class ExcludedTest {
	private static final Gson GSON = new Gson();
	private static List<JournalEntry> entries;

	@BeforeAll
	static void read() throws IOException {
		entries = Files.readAllLines(OldSaves.ROOT.resolve("0.28.0-alpha.4").resolve("journal.jsonl"), StandardCharsets.UTF_8).stream()
				.filter(l -> !l.isBlank()).map(l -> GSON.fromJson(l, JournalEntry.class)).toList();
	}

	@Test
	void toggleBackIsEmpty() {
		JournalEntry out = entries.get(5);
		Excluded once = Excluded.NONE.toggle(out);
		assertTrue(once.has(out));
		assertFalse(once.has(entries.get(6)));
		Excluded back = once.toggle(out);
		assertTrue(back.isEmpty());
		assertFalse(back.has(out));
	}

	// exit null = the shaft ur in. outside mining isnt a JournalEntry
	@Test
	void liveShaftCantBeExcluded() {
		JsonObject json = GSON.toJsonTree(entries.getLast()).getAsJsonObject();
		json.add("exit", null);
		JournalEntry live = GSON.fromJson(json, JournalEntry.class);
		assertFalse(Excluded.canExclude(live));
		assertSame(Excluded.NONE, Excluded.NONE.toggle(live));
		assertFalse(Excluded.canExclude(null));
		assertTrue(Excluded.canExclude(entries.getLast()));
	}

	@Test
	void fileRoundTripsAndKeepsUnknownKeys(@TempDir Path dir) throws IOException {
		Path file = dir.resolve(Excluded.FILE);
		assertSame(Excluded.NONE, read(file));
		Excluded two = Excluded.NONE.toggle(entries.get(3)).toggle(entries.get(7));
		write(file, two);
		Excluded read = read(file);
		assertEquals(two.shafts(), read.shafts());
		assertTrue(read.has(entries.get(3)) && read.has(entries.get(7)) && !read.has(entries.get(4)));

		// newer version's keys + odd items
		Files.writeString(file, "{\"shafts\":[" + entries.get(3).enteredAt() + ",\"x\",null,{\"a\":1}],\"note\":{\"by\":\"later\"},\"version\":2}");
		Excluded newer = read(file);
		assertEquals(Set.of(entries.get(3).enteredAt()), newer.shafts());
		write(file, newer.toggle(entries.get(9)));
		JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals("later", saved.getAsJsonObject("note").get("by").getAsString());
		assertEquals(2, saved.get("version").getAsInt());
		assertEquals(2, saved.getAsJsonArray("shafts").size());
	}

	// list first, kept keys after, same bytes as before KeptIds
	@Test
	void savedTextStaysTheSame() {
		String text = "{\"note\":{\"by\":\"<later>\"},\"shafts\":[5,6],\"version\":2}";
		assertEquals("{\"shafts\":[5,6],\"note\":{\"by\":\"<later>\"},\"version\":2}", Excluded.fromJson(text).toJson());
		assertEquals("{\"shafts\":[]}", Excluded.NONE.toJson());
		assertSame(Excluded.NONE, Excluded.fromJson("null"));
	}

	@Test
	void brokenFileMovedAside(@TempDir Path dir) throws IOException {
		Path file = dir.resolve(Excluded.FILE);
		Files.writeString(file, "{\"shafts\":[1,2");
		assertSame(Excluded.NONE, read(file));
		assertFalse(Files.exists(file));
		try (Stream<Path> files = Files.list(dir)) {
			List<String> names = files.map(p -> p.getFileName().toString()).toList();
			assertEquals(1, names.size());
			assertTrue(names.getFirst().startsWith("excluded.json.") && names.getFirst().endsWith(".bad"), names.getFirst());
		}
		// not an object, own folder so the .bad names cant clash
		Path other = Files.createDirectory(dir.resolve("other")).resolve(Excluded.FILE);
		Files.writeString(other, "[1,2]");
		assertSame(Excluded.NONE, read(other));
		assertFalse(Files.exists(other));
	}

	private static Excluded read(Path file) {
		return SmallFile.read(file, Excluded::fromJson, Excluded.NONE, "excluded shafts");
	}

	private static void write(Path file, Excluded ids) {
		SmallFile.write(file, ids.toJson());
	}
}
