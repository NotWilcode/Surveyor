package dev.skysurveyor.journal;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import java.util.regex.Matcher;

import dev.skysurveyor.data.Ladder;
import dev.skysurveyor.detection.Compaction;
import dev.skysurveyor.detection.ItemCount;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftEvent.PickaxeAbility;
import dev.skysurveyor.detection.ShaftEvent.Pristine;
import dev.skysurveyor.detection.ShaftEvent.SacksChanged;
import dev.skysurveyor.detection.ShaftEvent.ShaftEntered;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;
import dev.skysurveyor.detection.ShaftEvent.StashTransfer;
import dev.skysurveyor.detection.ShaftEvent.Supercraft;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.mining.TunnelMeter;

// mines sacks gains outside shafts (research/09)
// only msgs w/ mining in their window, idle pickups + crafts dont count
// removed ignored, selling isnt lost income. only compaction comes off
public final class OutsideMining {
	// msg lags its window, display choice
	private static final long SLACK_MILLIS = 2_000L;

	private final TextPatterns patterns;
	private final MiningClock clock;
	private final LongFunction<Journal.Session> session;
	private final Consumer<MiningEntry> listener;
	private final Map<String, Long> pristineSinceSacks = new LinkedHashMap<>();
	private final Map<String, Long> crafted = new HashMap<>();
	// owed carries all game, later compacted leftovers were counted here
	private final Compaction compaction = new Compaction();
	// per gem rough + flawed, for the tails rough
	private final Map<String, long[]> reported = new HashMap<>();
	// stash -> sacks line, -1 = none
	private long transferAt = -1;
	// blocks, cold + boost behind each line. gaps capped like the spawn timer
	private final TunnelMeter tunnel = new TunnelMeter(Journal.PAUSE_MILLIS);
	// block id -> a gem block, f.e. lime_stained_glass_pane
	private final Predicate<String> gemBlock;

	public OutsideMining(TextPatterns patterns, BooleanSupplier inMiningArea, LongFunction<Journal.Session> session,
			Consumer<MiningEntry> listener) {
		this(patterns, inMiningArea, session, listener, block -> false);
	}

	public OutsideMining(TextPatterns patterns, BooleanSupplier inMiningArea, LongFunction<Journal.Session> session,
			Consumer<MiningEntry> listener, Predicate<String> gemBlock) {
		this.patterns = patterns;
		this.clock = new MiningClock(MiningClock.Scope.MINES_OUTSIDE_SHAFT, inMiningArea);
		this.session = session;
		this.listener = listener;
		this.gemBlock = gemBlock;
	}

	public void onBlockHit(long now) {
		if (clock.onBlockHit(now)) tunnel.onMined(now);
	}

	// spread = same kind gone w/ it (MiningMeter.spread)
	public void onBlockBreak(String block, int spread) {
		if (clock.inScope() && gemBlock.test(block)) tunnel.onBreak(spread);
	}

	public void onEvent(ShaftEvent event, long now) {
		tunnel.onEvent(event, now);
		if (clock.onEvent(event, now)) {
			tunnel.onMined(now);
			if (event instanceof PickaxeAbility used) tunnel.onAbility(used.ability());
		}
		switch (event) {
			case ShaftEntered entered -> {
				pristineSinceSacks.clear();
				crafted.clear();
			}
			case ShaftLeft left -> {
				// mining before the shaft doesnt count for later msgs
				clock.reset();
				tunnel.onShaftLeft();
				// leftovers compacted in the shaft, counted out first
				compaction.owe(left.shaft().compactionOwed());
			}
			case Pristine pristine -> {
				if (clock.inScope()) add(pristineSinceSacks, pristine.gems());
			}
			case Supercraft craft -> {
				if (!clock.inShaft()) add(crafted, craft.result());
			}
			// in a shaft too, its msg can come after leaving
			case StashTransfer transfer -> transferAt = now;
			case SacksChanged sacks -> onSacks(sacks, now);
			default -> {
			}
		}
	}

	// biggest first
	public static Map<String, Double> fineGems(List<MiningEntry> mining, TextPatterns patterns) {
		Map<String, Double> gems = new HashMap<>();
		for (MiningEntry entry : mining) GemYield.fineByGem(entry.items(), patterns).forEach((gem, fine) -> gems.merge(gem, fine, Double::sum));
		Map<String, Double> sorted = new LinkedHashMap<>();
		gems.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
				.forEach(e -> sorted.put(e.getKey(), e.getValue()));
		return sorted;
	}

	// last secs never show in sacks (research/06, 07)
	public void onWorldChange(long now) {
		if (!clock.inShaft() && !pristineSinceSacks.isEmpty() && clock.minedSince(now - Journal.PAUSE_MILLIS)) {
			Map<String, Long> tail = tail();
			if (!tail.isEmpty()) emit(now, tail, true);
		}
		pristineSinceSacks.clear();
		crafted.clear();
		// blocks w/o a msg go w/ it
		tunnel.onWorldChange();
	}

	private void onSacks(SacksChanged sacks, long now) {
		if (!clock.inScope()) return;
		Map<String, Long> compacted = Compaction.of(sacks, crafted);
		Map<String, Long> items = new LinkedHashMap<>();
		for (ItemCount item : sacks.added()) {
			long count = item.count() - crafted.getOrDefault(item.item(), 0L);
			if (count > 0) items.merge(item.item(), count, Long::sum);
		}
		crafted.clear();
		pristineSinceSacks.clear();
		// transfer in the window = stash items, even while mining (research/22)
		long from = windowStart(sacks, now);
		boolean transfer = transferAt >= 0 && transferAt >= from;
		// stash or mob drops left in the sacks, compacting them later isnt short (like Shaft)
		if (transfer || !clock.minedSince(from)) {
			compaction.free(Compaction.own(sacks, compacted));
			// its blocks arent this msgs gems
			tunnel.take();
			return;
		}
		// their gems come in the next msg
		if (items.isEmpty()) return;
		// tail ratio from gross mix, like GemYield
		Compaction.beforeCompacting(items, compacted).forEach(this::remember);
		Map<String, Long> net = compaction.net(items, compacted);
		if (!net.isEmpty()) emit(now, net, false);
		else tunnel.take();
	}

	static long windowStart(SacksChanged sacks, long now) {
		return now - sacks.windowSeconds() * 1000L - SLACK_MILLIS;
	}

	private void emit(long now, Map<String, Long> items, boolean estimated) {
		// taken even w/o a session, the blocks go w/ their gems
		TunnelMeter.Counts counts = tunnel.take();
		Journal.Session current = session.apply(now);
		if (current == null) return;
		listener.accept(new MiningEntry(MiningEntry.VERSION, current.id(), now, Collections.unmodifiableMap(new LinkedHashMap<>(items)), estimated,
				null).withTunnel(counts));
	}

	// pristine = flawed only, rough by this gems ratio
	private Map<String, Long> tail() {
		Map<String, Long> tail = new LinkedHashMap<>();
		pristineSinceSacks.forEach((item, flawed) -> {
			tail.merge(item, flawed, Long::sum);
			Matcher m = patterns.match("gem.item", item);
			if (m == null || !"Flawed".equals(m.group("quality"))) return;
			long[] seen = reported.get(m.group("gem"));
			if (seen == null) return;
			long rough = GemYield.tailRough(flawed, seen[0], seen[1]);
			if (rough > 0) tail.merge(Ladder.gem().name(0, m.group("gem")), rough, Long::sum);
		});
		return tail;
	}

	private void remember(String item, long count) {
		Matcher m = patterns.match("gem.item", item);
		if (m == null) return;
		Integer tier = Ladder.gem().tier(item, m.group("gem"));
		if (tier != null && tier <= 1) reported.computeIfAbsent(m.group("gem"), gem -> new long[2])[tier] += count;
	}

	private static void add(Map<String, Long> totals, ItemCount item) {
		totals.merge(item.item(), item.count(), Long::sum);
	}
}
