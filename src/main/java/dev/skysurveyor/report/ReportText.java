package dev.skysurveyor.report;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

// the pasted text: head, sections, data parts. writer + reader (./gradlew report)
public final class ReportText {
	public static final int SCHEMA = 1;
	// waypointer's cap, 26.3 clipboard has a limit. utf-8 bytes
	public static final int MAX_BYTES = 48 * 1024;
	static final String FENCE = "```";
	static final String TITLE = "Surveyor report ";
	static final String DATA_TITLE = "Data, leave as is";

	private ReportText() {
	}

	public record Section(String title, List<String> lines) {
	}

	// json = the raw text, gzip + base64 only in the paste. encoded once, fit + the preview reuse it
	public record Part(String name, String json, String encoded) {
		public Part(String name, String json) {
			this(name, json, encode(json));
		}
	}

	// head = "Key: value" lines under the title. dropped = parts left out for size
	public record Report(String id, List<String> head, List<Section> sections, List<Part> parts, List<String> dropped) {
	}

	public static String text(Report report) {
		StringBuilder out = new StringBuilder(FENCE).append('\n');
		out.append(TITLE).append(report.id()).append(", schema ").append(SCHEMA).append('\n');
		for (String line : report.head()) out.append(line).append('\n');
		for (Section section : report.sections()) {
			out.append('\n').append("== ").append(section.title()).append(" ==\n");
			for (String line : section.lines()) out.append(line).append('\n');
		}
		out.append('\n').append("== ").append(DATA_TITLE).append(" ==\n");
		for (Part part : report.parts()) out.append("data ").append(part.name()).append(' ').append(part.encoded()).append('\n');
		if (!report.dropped().isEmpty()) out.append("left out, too big: ").append(String.join(", ", report.dropped())).append('\n');
		out.append("end ").append(report.id()).append(' ').append(report.parts().size()).append(" parts\n");
		return out.append(FENCE).toString();
	}

	public static int bytes(String text) {
		return text.getBytes(StandardCharsets.UTF_8).length;
	}

	// parts last in the list go first. then the longest sections lose their tail
	public static Report fit(Report report, int maxBytes) {
		List<Part> parts = new ArrayList<>(report.parts());
		List<String> dropped = new ArrayList<>(report.dropped());
		Report fitted = report;
		while (bytes(text(fitted)) > maxBytes && !parts.isEmpty()) {
			dropped.addFirst(parts.removeLast().name());
			fitted = new Report(report.id(), report.head(), report.sections(), List.copyOf(parts), List.copyOf(dropped));
		}
		List<Section> sections = new ArrayList<>(fitted.sections());
		while (bytes(text(fitted)) > maxBytes) {
			int longest = 0;
			for (int i = 1; i < sections.size(); i++) {
				if (sections.get(i).lines().size() > sections.get(longest).lines().size()) longest = i;
			}
			Section section = sections.get(longest);
			if (section.lines().size() <= 1) break;
			int keep = section.lines().size() / 2;
			List<String> lines = new ArrayList<>(section.lines().subList(0, keep));
			lines.add("(" + (section.lines().size() - keep) + " more lines left out, too big)");
			sections.set(longest, new Section(section.title(), List.copyOf(lines)));
			fitted = new Report(report.id(), report.head(), List.copyOf(sections), fitted.parts(), fitted.dropped());
		}
		return fitted;
	}

	public static String encode(String json) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
			gzip.write(json.getBytes(StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return Base64.getEncoder().encodeToString(bytes.toByteArray());
	}

	public static String decode(String base64) throws IOException {
		try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(base64.strip())))) {
			return new String(gzip.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IllegalArgumentException e) {
			throw new IOException("not base64: " + e.getMessage());
		}
	}

	// broken = parts that didnt decode, cut off paste. whole = the end line came
	public record Parsed(String id, int schema, Map<String, String> head, List<Section> sections, Map<String, String> parts,
			List<String> broken, List<String> dropped, boolean whole) {
		public String head(String key) {
			return head.get(key);
		}

		public Section section(String title) {
			return sections.stream().filter(s -> s.title().equals(title)).findFirst().orElse(null);
		}
	}

	// anything around it is skipped, discord + github add their own lines
	public static Parsed parse(String text) {
		String[] lines = text.replace("\r", "").split("\n");
		int start = 0;
		while (start < lines.length && !lines[start].startsWith(TITLE)) start++;
		if (start == lines.length) return null;
		String title = lines[start].substring(TITLE.length());
		int comma = title.indexOf(',');
		String id = comma < 0 ? title.strip() : title.substring(0, comma).strip();
		int schema = 0;
		int at = title.indexOf("schema ");
		if (at >= 0) {
			try {
				schema = Integer.parseInt(title.substring(at + 7).strip());
			} catch (NumberFormatException e) {
				schema = 0;
			}
		}
		Map<String, String> head = new LinkedHashMap<>();
		List<Section> sections = new ArrayList<>();
		Map<String, String> parts = new LinkedHashMap<>();
		List<String> broken = new ArrayList<>();
		List<String> dropped = new ArrayList<>();
		boolean whole = false;
		String current = null;
		List<String> body = new ArrayList<>();
		for (int i = start + 1; i < lines.length; i++) {
			String line = lines[i];
			if (line.startsWith(FENCE)) break;
			if (line.startsWith("== ") && line.endsWith(" ==") && line.length() > 6) {
				if (current != null) sections.add(new Section(current, trimEnd(body)));
				current = line.substring(3, line.length() - 3);
				body = new ArrayList<>();
				continue;
			}
			if (current == null) {
				int colon = line.indexOf(": ");
				if (colon > 0) head.put(line.substring(0, colon), line.substring(colon + 2));
				continue;
			}
			if (current.equals(DATA_TITLE)) {
				if (line.startsWith("data ")) {
					String[] bits = line.split(" ", 3);
					if (bits.length < 3) continue;
					try {
						parts.put(bits[1], decode(bits[2]));
					} catch (IOException e) {
						broken.add(bits[1]);
					}
				} else if (line.startsWith("left out, too big: ")) {
					dropped.addAll(List.of(line.substring(19).split(", ")));
				} else if (line.startsWith("end ")) {
					whole = true;
				}
				continue;
			}
			body.add(line);
		}
		if (current != null && !current.equals(DATA_TITLE)) sections.add(new Section(current, trimEnd(body)));
		return new Parsed(id, schema, head, sections, parts, broken, dropped, whole);
	}

	private static List<String> trimEnd(List<String> lines) {
		List<String> out = new ArrayList<>(lines);
		while (!out.isEmpty() && out.getLast().isBlank()) out.removeLast();
		return List.copyOf(out);
	}
}
