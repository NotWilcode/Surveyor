package dev.skysurveyor.badges;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.ChatFormatting;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.settings.BadgeSettings;
import dev.skysurveyor.settings.BadgeSettings.Placement;
import dev.skysurveyor.util.Guard;
import dev.skysurveyor.util.Resources;
import dev.skysurveyor.util.SafeWrite;

// chat, tab list, nametag + menu badges, docs/badges-design.md. only ever reads a public file, sends nothing about u
public final class LiveBadges {
	private static final Logger LOGGER = LoggerFactory.getLogger("Surveyor");
	// repo root badges.json, the jar has the same file built in
	static final URI SOURCE = URI.create("https://raw.githubusercontent.com/forenick/Surveyor/main/badges.json");
	private static final String BUILT_IN = "/skysurveyor/badges.json";
	private static final String CACHE = "badges.json";
	// display choice, the list is tiny
	private static final int MAX_CHARS = 256 * 1024;
	// display choice, tab list + a tooltip + nametags fit
	private static final int MEMO_SIZE = 512;
	// own colour, else the rank colour tints the sprite
	private static final Style BADGE = Style.EMPTY.withColor(ChatFormatting.WHITE).withBold(false).withItalic(false)
			.withUnderlined(false).withStrikethrough(false).withObfuscated(false);
	// grey like hypixels level box
	private static final Style BRACKET = BADGE.withColor(ChatFormatting.DARK_GRAY);
	// own font, a 1 unit space. sprites have no gap after them, so ] would touch
	static final Style GAP = BADGE.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("skysurveyor", "gap")));

	// defaults() = shared map, pattern overrides reach it too
	private final NameFinder chat = NameFinder.chat(TextPatterns.defaults());
	private final NameFinder tab = NameFinder.tab(TextPatterns.defaults());
	private final NameFinder lore = NameFinder.lore(TextPatterns.defaults());
	private final NameFinder friends = NameFinder.friends(TextPatterns.defaults());
	private final NameFinder island = NameFinder.island(TextPatterns.defaults());
	private final NameFinder members = NameFinder.member(TextPatterns.defaults());
	// last tab row was the Island header or a member. client thread, tab asks row by row once a frame
	private boolean inIsland;
	private volatile BadgeList list = builtIn();
	private final KnownNames known = new KnownNames();
	private final Supplier<Placement> placement;
	// same line in = same line out, tab + tooltips + nametags ask every frame. client thread
	private final Map<Memo, Component> memo = new LinkedHashMap<>(64, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Memo, Component> eldest) {
			return size() > MEMO_SIZE;
		}
	};
	// memo value for "line unchanged"
	private static final Component NO_BADGE = Component.empty();
	private BadgeList memoList;
	private Placement memoPlacement;
	private int memoKnown = -1;

	public LiveBadges() {
		this(() -> BadgeSettings.DEFAULTS.placement());
	}

	public LiveBadges(Supplier<Placement> placement) {
		this.placement = placement;
	}

	public BadgeList list() {
		return list;
	}

	// own thread, a slow github never holds up prices or config saves
	public void start(Path folder, String version) {
		Thread thread = new Thread(() -> Guard.run("badges load", () -> load(folder, version)), "Surveyor badges");
		thread.setDaemon(true);
		thread.start();
	}

	private void load(Path folder, String version) {
		Path cache = folder.resolve(CACHE);
		String cached = null;
		try {
			if (Files.exists(cache)) {
				cached = Files.readString(cache, StandardCharsets.UTF_8);
				BadgeList fromCache = BadgeList.parse(cached);
				if (fromCache.updated().compareTo(list.updated()) >= 0) list = fromCache;
			}
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Ignoring broken {}: {}", cache, e.toString());
		}
		String fetched;
		try {
			fetched = fetch(version);
			BadgeList fromMain = BadgeList.parse(fetched);
			// older than the jar's (an alpha b4 its release), keep the jar's
			if (fromMain.updated().compareTo(list.updated()) < 0) return;
			list = fromMain;
		} catch (IOException | RuntimeException e) {
			// not on main until a release, quiet
			LOGGER.info("Badge list not fetched ({}), using {}", e.toString(), cached != null ? "the cache" : "the built-in one");
			return;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return;
		}
		if (fetched.equals(cached)) return;
		try {
			SafeWrite.write(cache, fetched);
		} catch (IOException e) {
			LOGGER.warn("Could not save {}: {}", cache, e.toString());
		}
	}

	private static String fetch(String version) throws IOException, InterruptedException {
		try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
				.followRedirects(HttpClient.Redirect.NORMAL).build()) {
			HttpRequest request = HttpRequest.newBuilder(SOURCE).timeout(Duration.ofSeconds(20))
					.header("User-Agent", "Surveyor/" + version).GET().build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
			if (response.body().length() > MAX_CHARS) throw new IOException("too big");
			return response.body();
		}
	}

	private static BadgeList builtIn() {
		try {
			List<String> lines = Resources.lines(BUILT_IN);
			return lines == null ? BadgeList.EMPTY : BadgeList.parse(String.join("\n", lines));
		} catch (RuntimeException e) {
			LOGGER.warn("Broken built-in badge list: {}", e.toString());
			return BadgeList.EMPTY;
		}
	}

	// same component back when theres no badge. client thread
	// no memo, a chat line is split once and would only push tab + lore out
	public Component decorate(Component message) {
		return message == null ? null : find(message, chat);
	}

	// every frame while tab is held, ~80 lines. only the drawn name, detection reads its own copy
	public Component decorateTab(Component name) {
		if (list.isEmpty() || name == null) return name;
		boolean after = inIsland;
		List<String> texts = pieces(name).texts();
		boolean member = after && members.matches(texts);
		// a loaded member has a level, the bare ones after it still count (rec 12-06 visiting)
		inIsland = island.matches(texts) || member || after && tab.matches(texts);
		return decorate(name, member ? members : tab);
	}

	// menu tooltip lines, same list back when theres no badge, else a copy
	public List<Component> decorateLore(List<Component> lines) {
		if (list.isEmpty()) return lines;
		List<Component> copy = null;
		for (int i = 0; i < lines.size(); i++) {
			Component line = lines.get(i);
			Component out = decorate(line, lore);
			if (out == line) continue;
			if (copy == null) copy = new ArrayList<>(lines);
			copy.set(i, out);
		}
		return copy == null ? lines : copy;
	}

	private record Memo(NameFinder names, Component in, UUID uuid, String name) {
	}

	private Component memo(Memo key, Supplier<Component> work) {
		BadgeList badges = list;
		Placement now = placement.get();
		int seen = known.version();
		if (badges != memoList || now != memoPlacement || seen != memoKnown) {
			memo.clear();
			memoList = badges;
			memoPlacement = now;
			memoKnown = seen;
		}
		Component out = memo.get(key);
		if (out == null) {
			out = work.get();
			memo.put(key, out == key.in() ? NO_BADGE : out);
			return out;
		}
		// the callers own object back, they check w/ ==
		return out == NO_BADGE ? key.in() : out;
	}

	private Component decorate(Component message, NameFinder names) {
		if (list.isEmpty() || message == null) return message;
		return memo(new Memo(names, message, null, null), () -> find(message, names));
	}

	private Component find(Component message, NameFinder names) {
		BadgeList badges = list;
		if (badges.isEmpty()) return message;
		Pieces pieces = pieces(message);
		NameFinder.Spot spot = names.find(pieces.texts(), placement.get());
		if (spot != null) {
			BadgeList.Holder holder = known.holder(badges, spot.name());
			return holder == null ? message : rebuild(pieces, List.of(new Badged(spot, holder)));
		}
		if (names != chat) return message;
		List<Badged> found = new ArrayList<>();
		for (NameFinder.Spot line : friends.findLines(pieces.texts(), placement.get(), "badge.friends")) {
			BadgeList.Holder holder = known.holder(badges, line.name());
			if (holder != null) found.add(new Badged(line, holder));
		}
		return found.isEmpty() ? message : rebuild(pieces, found);
	}

	private record Badged(NameFinder.Spot spot, BadgeList.Holder holder) {
	}

	// above the head, matched by the entitys real uuid. learns its current name for chat + tab
	public Component decorateNametag(Component tag, UUID uuid, String name) {
		BadgeList.Holder holder = list.byUuid(uuid);
		if (holder == null) return tag;
		known.learn(uuid, name);
		if (tag == null) return null;
		return memo(new Memo(null, tag, uuid, name), () -> nametag(tag, holder, name));
	}

	private Component nametag(Component tag, BadgeList.Holder holder, String name) {
		if (!plainText(tag)) return tag;
		Pieces pieces = pieces(tag);
		if (pieces.texts().isEmpty()) return tag;
		NameFinder.Spot front = new NameFinder.Spot(name, 0, 0, "", true);
		NameFinder.Spot spot = switch (placement.get()) {
			case FRONT -> front;
			case BEFORE_NAME -> Objects.requireNonNullElse(NameFinder.beforeWord(pieces.texts(), name), front);
			case AFTER -> {
				int last = pieces.texts().size() - 1;
				yield new NameFinder.Spot(name, last, pieces.texts().get(last).length(), "", false);
			}
		};
		return rebuild(pieces, List.of(new Badged(spot, holder)));
	}

	// whole = a non text part kept as is (null for text)
	private record Pieces(List<String> texts, List<Style> styles, List<Component> whole) {
		void add(String text, Style style, Component part) {
			texts.add(text);
			styles.add(style);
			whole.add(part);
		}
	}

	// object replacement char, any symbol works for the emblem slot
	private static final String PART = "\uFFFC";

	private static Pieces pieces(Component component) {
		Pieces out = new Pieces(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
		walk(component, Style.EMPTY, out);
		return out;
	}

	// like Component.visit, but keeps parts that aren't text (another mods icon or head)
	private static void walk(Component component, Style parent, Pieces out) {
		Style style = component.getStyle().applyTo(parent);
		ComponentContents contents = component.getContents();
		if (contents instanceof PlainTextContents) {
			contents.visit((piece, text) -> {
				out.add(text, piece, null);
				return Optional.empty();
			}, style);
		} else out.add(PART, style, MutableComponent.create(contents).setStyle(style));
		for (Component sibling : component.getSiblings()) walk(sibling, style, out);
	}

	// flat copy, every piece keeps its full style (hover, click, colour). badges in text order
	private static Component rebuild(Pieces pieces, List<Badged> badged) {
		MutableComponent out = Component.empty();
		int next = 0;
		for (int i = 0; i < pieces.texts().size(); i++) {
			String text = pieces.texts().get(i);
			Style style = pieces.styles().get(i);
			Component whole = pieces.whole().get(i);
			if (whole != null) {
				// badge goes before or after the whole part
				boolean added = false;
				for (; next < badged.size() && badged.get(next).spot().piece() == i; next++) {
					NameFinder.Spot spot = badged.get(next).spot();
					if (spot.at() > 0 && !added) {
						out.append(whole);
						added = true;
					}
					if (spot.lead()) out.append(badges(badged.get(next).holder())).append(Component.literal(" "));
					else out.append(Component.literal(" ")).append(badges(badged.get(next).holder()));
				}
				if (!added) out.append(whole);
				continue;
			}
			// carry = codes b4 this spot, so each later bit starts w/ the codes it had
			String carry = "";
			int from = 0;
			boolean placed = false;
			for (; next < badged.size() && badged.get(next).spot().piece() == i; next++) {
				NameFinder.Spot spot = badged.get(next).spot();
				String part = text.substring(from, spot.at());
				if (!placed || !part.isEmpty()) out.append(Component.literal(carry + part).setStyle(style));
				placed = true;
				if (spot.lead()) out.append(badges(badged.get(next).holder())).append(Component.literal(" "));
				else out.append(Component.literal(" ")).append(badges(badged.get(next).holder()));
				carry = spot.carry();
				from = spot.at();
			}
			String rest = text.substring(from);
			if (!placed || !rest.isEmpty()) out.append(Component.literal(carry + rest).setStyle(style));
		}
		return out;
	}

	// another mods icon or a translation = leave the line alone
	private static boolean plainText(Component component) {
		if (!(component.getContents() instanceof PlainTextContents)) return false;
		for (Component sibling : component.getSiblings()) {
			if (!plainText(sibling)) return false;
		}
		return true;
	}

	// " [icon icon]", one pair of brackets for every role
	static MutableComponent badges(BadgeList.Holder holder) {
		HoverEvent hover = card(holder.roles().getFirst(), holder.note());
		MutableComponent out = Component.literal("[").setStyle(BRACKET.withHoverEvent(hover));
		for (Role role : holder.roles()) {
			out.append(badge(role, holder.note()));
			out.append(Component.literal(" ").setStyle(GAP));
		}
		return out.append(Component.literal("]").setStyle(BRACKET.withHoverEvent(hover)));
	}

	private static HoverEvent card(Role role, String note) {
		MutableComponent card = Component.empty();
		List<String> lines = role.card(note);
		for (int i = 0; i < lines.size(); i++) {
			if (i > 0) card.append(Component.literal("\n"));
			card.append(Component.literal(lines.get(i)));
		}
		return new HoverEvent.ShowText(card);
	}

	public static MutableComponent badge(Role role, String note) {
		// empty fallback, only ever on drawn copies so the brackets reach no parser
		return Component.object(new AtlasSprite(AtlasIds.ITEMS, Identifier.parse(role.sprite)), Component.empty())
				.setStyle(BADGE.withHoverEvent(card(role, note)));
	}
}
