package dev.skysurveyor.detection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.detection.ShaftEvent.CampfirePlaced;
import dev.skysurveyor.detection.ShaftEvent.CampfireUsed;
import dev.skysurveyor.detection.ShaftEvent.CaveIn;
import dev.skysurveyor.detection.ShaftEvent.CorpseLooted;
import dev.skysurveyor.detection.ShaftEvent.CrystalFound;
import dev.skysurveyor.detection.ShaftEvent.CrystalOwned;
import dev.skysurveyor.detection.ShaftEvent.ExitBonus;
import dev.skysurveyor.detection.ShaftEvent.ExtraCorpses;
import dev.skysurveyor.detection.ShaftEvent.FossilEssence;
import dev.skysurveyor.detection.ShaftEvent.FrozeToDeath;
import dev.skysurveyor.detection.ShaftEvent.KeySaved;
import dev.skysurveyor.detection.ShaftEvent.MayhemBuff;
import dev.skysurveyor.detection.ShaftEvent.PickaxeAbility;
import dev.skysurveyor.detection.ShaftEvent.Pristine;
import dev.skysurveyor.detection.ShaftEvent.RareDrop;
import dev.skysurveyor.detection.ShaftEvent.SacksChanged;
import dev.skysurveyor.detection.ShaftEvent.ScrapFound;
import dev.skysurveyor.detection.ShaftEvent.StashTransfer;
import dev.skysurveyor.detection.ShaftEvent.Supercraft;
import dev.skysurveyor.detection.ShaftEvent.WarpFailed;
import dev.skysurveyor.detection.ShaftEvent.Warping;

// only ShaftTracker changes it, final once exitReason is set
public final class Shaft {
	public enum ExitReason {
		BYE,
		WARP,
		DEATH,
		UNKNOWN
	}

	private final long enteredAt;
	private long leftAt = -1;
	private ExitReason exitReason;
	boolean confirmed;
	private ShaftId id;
	private boolean corpsesKnown;
	private ExitReason pendingExit;
	private long exitPowder;
	private Integer cold;
	// for the freeze timer, ~150 a shaft
	private final List<ColdStep> coldSteps = new ArrayList<>();
	private List<Corpse> corpses = List.of();
	private int extraCorpses;
	private final List<CorpseLoot> loots = new ArrayList<>();
	// loot indexes resourceful saved a key on
	private final List<Integer> keysSaved = new ArrayList<>();
	// -1 = none
	private long keySavedAt = -1;
	private long lastKeyLootAt = -1;
	private int lastKeyLoot = -1;
	private final List<String> mayhemBuffs = new ArrayList<>();
	private final List<Long> campfiresPlaced = new ArrayList<>();
	// scoreboard still shows the cold before the -50 (rec 1)
	private final List<Integer> campfireColds = new ArrayList<>();
	private long caveInAt = -1;
	private int scrapFound;
	private final List<String> crystals = new ArrayList<>();
	private int pristineProcs;
	private final Map<String, Long> pristineItems = new LinkedHashMap<>();
	// raw, every msg
	private final Map<String, Long> sacksAdded = new LinkedHashMap<>();
	private final Map<String, Long> sacksRemoved = new LinkedHashMap<>();
	// only msgs that count, see counts()
	private final Map<String, Long> countedAdded = new LinkedHashMap<>();
	private final Map<String, Long> sacksCompacted = new LinkedHashMap<>();
	// left in the sacks by msgs that didnt count (stash, loot)
	private final Map<String, Long> uncounted = new LinkedHashMap<>();
	private final Map<String, Long> craftedSinceSacks = new LinkedHashMap<>();
	private long lastSacksAt = -1;
	private final Map<String, Long> pristineSinceSacks = new LinkedHashMap<>();
	// procs a msg that didnt count hid, estimated like the tail
	private final Map<String, Long> pristineHidden = new LinkedHashMap<>();
	// counted from chat, like corpse loot
	private final Map<String, Long> rareDrops = new LinkedHashMap<>();
	// corpse loot, rare drops + supercrafts wait for a sacks msg
	private final Map<String, Long> notMinedPending = new LinkedHashMap<>();
	private final Map<String, Long> notMinedInSacks = new LinkedHashMap<>();
	// msg lags its window, same as outside mining
	static final long SLACK_MILLIS = 2_000L;
	// false = no block hit ever seen (old recs), mining rule off
	private boolean hitsKnown;
	// block hit or pickaxe ability in here, same as MiningClock. -1 = none
	private long minedAt = -1;
	// stash -> sacks line, -1 = none. carried over world changes
	private long transferAt;
	// display choice, unconfirmed. loot + msg same click i think
	static final long KEY_SAVED_WINDOW = 3_000;
	// bar only shows the last ones essence: essence = blocks x avg bar after a break
	private int fossilBlocks;
	private int essenceSamples;
	private long essenceShown;
	private boolean essencePending;
	// frozen perfection summed over hits w/ a known pet
	private double perfectionSum;
	private int perfectionHits;
	private int petHits;
	// bumps on every change but cold, so callers can cache
	private int version;

	Shaft(long enteredAt) {
		this(enteredAt, false, -1, -1);
	}

	Shaft(long enteredAt, boolean hitsKnown, long transferAt, long minedAt) {
		this.enteredAt = enteredAt;
		this.hitsKnown = hitsKnown;
		this.transferAt = transferAt;
		this.minedAt = minedAt;
	}

	// no version bump, ~10 a sec + changes nothing till the next msg
	void mined(long now) {
		hitsKnown = true;
		minedAt = now;
	}

	// pet null = unknown, that hit isnt counted
	void mined(long now, Pet pet) {
		mined(now);
		petHits++;
		if (pet == null) return;
		perfectionSum += pet.perfection();
		perfectionHits++;
	}

	// only msgs w/ mining in their window, else stash items count as drops (research/22)
	// drops mob drops w/o mining too, ~10k a kill
	private boolean counts(SacksChanged sacks, long now) {
		long from = now - sacks.windowSeconds() * 1000L - SLACK_MILLIS;
		// stash items, even while mining
		if (transferAt >= 0 && transferAt >= from) return false;
		return !hitsKnown || minedAt >= 0 && minedAt >= from;
	}

	void apply(ShaftEvent event, long now) {
		version++;
		switch (event) {
			case ExitBonus bye -> {
				pendingExit = ExitReason.BYE;
				exitPowder = bye.powder();
			}
			case Warping warping -> pendingExit = ExitReason.WARP;
			case WarpFailed failed -> {
				if (pendingExit == ExitReason.WARP) pendingExit = null;
			}
			case FrozeToDeath death -> pendingExit = ExitReason.DEATH;
			case MayhemBuff mayhem -> mayhemBuffs.add(mayhem.buff());
			case ExtraCorpses extra -> extraCorpses += extra.count();
			case CaveIn caveIn -> caveInAt = now;
			case CorpseLooted looted -> {
				loots.add(looted.loot());
				looted.loot().items().forEach(item -> add(notMinedPending, item));
				if (CorpseType.key(looted.loot().type()) != null) {
					lastKeyLootAt = now;
					lastKeyLoot = loots.size() - 1;
					if (keySavedAt >= 0 && now - keySavedAt <= KEY_SAVED_WINDOW) keySaved();
				}
			}
			case KeySaved saved -> {
				// msg order vs loot block unrecorded, so either way
				if (lastKeyLootAt >= 0 && now - lastKeyLootAt <= KEY_SAVED_WINDOW && !keysSaved.contains(lastKeyLoot)) {
					keySaved();
				} else {
					keySavedAt = now;
				}
			}
			case Supercraft craft -> {
				add(notMinedPending, craft.result());
				add(craftedSinceSacks, craft.result());
			}
			case RareDrop drop -> {
				add(rareDrops, drop.item());
				add(notMinedPending, drop.item());
			}
			case StashTransfer transfer -> transferAt = now;
			case PickaxeAbility ability -> minedAt = now;
			case CampfirePlaced placed -> campfiresPlaced.add(now);
			case CampfireUsed used -> campfireColds.add(cold);
			case ScrapFound scrap -> scrapFound++;
			// ShaftTracker samples it
			case FossilEssence essence -> {
			}
			case CrystalFound crystal -> crystals.add(crystal.item());
			// each click runs twice: find = FOUND + 1 owned, owned crystal = 2 owned (recs)
			case CrystalOwned owned -> {
			}
			case Pristine pristine -> {
				pristineProcs++;
				add(pristineItems, pristine.gems());
				add(pristineSinceSacks, pristine.gems());
			}
			case SacksChanged sacks -> {
				sacks.added().forEach(item -> add(sacksAdded, item));
				sacks.removed().forEach(item -> add(sacksRemoved, item));
				Map<String, Long> compacted = Compaction.of(sacks, craftedSinceSacks);
				if (counts(sacks, now)) {
					sacks.added().forEach(item -> add(countedAdded, item));
					compacted.forEach((item, count) -> sacksCompacted.merge(item, count, Long::sum));
					reported(sacks);
				} else {
					// its adds + its compaction both stay out, value stays right
					Compaction.own(sacks, compacted).forEach((item, count) -> uncounted.merge(item, count, Long::sum));
					// loot was in this msg, nothing to take off
					notMinedPending.clear();
					pristineSinceSacks.forEach((item, count) -> pristineHidden.merge(item, count, Long::sum));
				}
				craftedSinceSacks.clear();
				lastSacksAt = now;
				pristineSinceSacks.clear();
			}
			default -> {
			}
		}
	}

	void addFossilBlocks(int count) {
		version++;
		fossilBlocks += count;
		essencePending = true;
	}

	boolean essencePending() {
		return essencePending;
	}

	// 1st bar after a new block, else the last block counts twice. version only on a sample
	void sampleEssence(int amount) {
		if (!essencePending) return;
		version++;
		essenceSamples++;
		essenceShown += amount;
		essencePending = false;
	}

	void setId(ShaftId id) {
		version++;
		this.id = id;
	}

	// no version bump, cold changes every few secs + never changes coins
	void setCold(long now, Integer cold) {
		this.cold = cold;
		if (cold != null) coldSteps.add(new ColdStep(now - enteredAt, cold));
	}

	void setCorpses(List<Corpse> corpses) {
		version++;
		this.corpses = corpses;
		corpsesKnown = true;
	}

	public boolean corpsesKnown() {
		return corpsesKnown;
	}

	void leave(long now) {
		version++;
		leftAt = now;
		exitReason = pendingExit == null ? ExitReason.UNKNOWN : pendingExit;
	}

	// capped hover ends in "+N other items", that loot never hit sacksAdded so stays (rec 8 PERI_C)
	private void reported(SacksChanged sacks) {
		if (sacks.otherAdded() > 0) {
			Map<String, Long> listed = new LinkedHashMap<>();
			sacks.added().forEach(item -> add(listed, item));
			notMinedPending.replaceAll((item, count) -> Math.min(count, listed.getOrDefault(item, 0L)));
		}
		notMinedPending.forEach((item, count) -> {
			if (count > 0) notMinedInSacks.merge(item, count, Long::sum);
		});
		notMinedPending.clear();
	}

	private void keySaved() {
		keysSaved.add(lastKeyLoot);
		keySavedAt = -1;
		lastKeyLootAt = -1;
	}

	private static void add(Map<String, Long> totals, ItemCount item) {
		totals.merge(item.item(), item.count(), Long::sum);
	}

	public int version() {
		return version;
	}

	public long enteredAt() {
		return enteredAt;
	}

	// -1 = still inside
	public long leftAt() {
		return leftAt;
	}

	public long durationMillis() {
		return leftAt < 0 ? -1 : leftAt - enteredAt;
	}

	public ExitReason exitReason() {
		return exitReason;
	}

	public ShaftId id() {
		return id;
	}

	public long exitPowder() {
		return pendingExit == ExitReason.BYE ? exitPowder : 0;
	}

	public Integer cold() {
		return cold;
	}

	// millis since entry, cold as the scoreboard shows it (-12)
	public record ColdStep(long millis, int cold) {
	}

	// oldest 1st
	public List<ColdStep> coldSteps() {
		return Collections.unmodifiableList(coldSteps);
	}

	// last non empty widget
	public List<Corpse> corpses() {
		return corpses;
	}

	// already in corpses() too
	public int extraCorpses() {
		return extraCorpses;
	}

	public List<CorpseLoot> loots() {
		return Collections.unmodifiableList(loots);
	}

	public List<Integer> keysSaved() {
		return Collections.unmodifiableList(keysSaved);
	}

	public List<String> mayhemBuffs() {
		return Collections.unmodifiableList(mayhemBuffs);
	}

	public List<Long> campfiresPlaced() {
		return Collections.unmodifiableList(campfiresPlaced);
	}

	// null = no cold line
	public List<Integer> campfireColds() {
		return Collections.unmodifiableList(campfireColds);
	}

	public long caveInAt() {
		return caveInAt;
	}

	public int scrapFound() {
		return scrapFound;
	}

	public List<String> crystals() {
		return Collections.unmodifiableList(crystals);
	}

	public int fossilBlocks() {
		return fossilBlocks;
	}

	public int essenceSamples() {
		return essenceSamples;
	}

	// sum of the sampled bars
	public long essenceShown() {
		return essenceShown;
	}

	public int pristineProcs() {
		return pristineProcs;
	}

	// misses silent spread procs, sacksAdded() has real totals
	public Map<String, Long> pristineItems() {
		return Collections.unmodifiableMap(pristineItems);
	}

	// last few secs before leaving never get reported. gross, compaction not off
	// raw: every msg, also the ones that didnt count
	public Map<String, Long> sacksAdded() {
		return Collections.unmodifiableMap(sacksAdded);
	}

	public Map<String, Long> sacksRemoved() {
		return Collections.unmodifiableMap(sacksRemoved);
	}

	// whole shaft, so one msgs shortfall is paid by the others. counted msgs only
	public Map<String, Long> sacksNet() {
		return compaction().net(countedAdded, sacksCompacted);
	}

	// compacted here but added before the shaft, OutsideMining pays it
	public Map<String, Long> compactionOwed() {
		Compaction compaction = compaction();
		compaction.net(countedAdded, sacksCompacted);
		return compaction.owed();
	}

	private Compaction compaction() {
		Compaction compaction = new Compaction();
		compaction.free(uncounted);
		return compaction;
	}

	// gross w/o what compaction made, tier mix as mined
	public Map<String, Long> sacksBeforeCompacting() {
		return Compaction.beforeCompacting(countedAdded, sacksCompacted);
	}

	// unreported tail start, everything if no sacks msg yet. + procs in msgs that didnt count
	public Map<String, Long> pristineSinceSacks() {
		Map<String, Long> unreported = new LinkedHashMap<>(pristineHidden);
		pristineSinceSacks.forEach((item, count) -> unreported.merge(item, count, Long::sum));
		return Collections.unmodifiableMap(unreported);
	}

	// carried into the next world
	long transferAt() {
		return transferAt;
	}

	// carried too, 1st msg inside can hold the spawn block tail
	long minedAt() {
		return minedAt;
	}

	public Map<String, Long> rareDrops() {
		return Collections.unmodifiableMap(rareDrops);
	}

	public Map<String, Long> notMinedInSacks() {
		return Collections.unmodifiableMap(notMinedInSacks);
	}

	// avg frozen perfection over block hits w/ a known pet, null = known for under half of them (display choice)
	public Double perfection() {
		return perfectionHits == 0 || perfectionHits * 2 < petHits ? null : perfectionSum / perfectionHits;
	}

	public long lastSacksAt() {
		return lastSacksAt;
	}
}
