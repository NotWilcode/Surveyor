package dev.skysurveyor.detection;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;

import dev.skysurveyor.detection.ShaftEvent.ColdChanged;
import dev.skysurveyor.detection.ShaftEvent.CorpsesChanged;
import dev.skysurveyor.detection.ShaftEvent.FossilEssence;
import dev.skysurveyor.detection.ShaftEvent.PetOut;
import dev.skysurveyor.detection.ShaftEvent.ShaftEntered;
import dev.skysurveyor.detection.ShaftEvent.ShaftLeft;

// candidate per world change, so msgs before its confirmed still count
public final class ShaftTracker {
	// wiki Fossil_Essence: quartz block, stairs, slabs
	public static final Set<String> FOSSIL_BLOCKS = Set.of("quartz_block", "quartz_stairs", "quartz_slab");

	private final ChatParser chat;
	private final ScoreboardParser scoreboard;
	private final TabListParser tabList;
	private final PetParser pets;
	private final Consumer<ShaftEvent> listener;

	private Shaft shaft;
	private Integer cold;
	private List<Corpse> corpses = List.of();
	private boolean corpsesKnown;
	private boolean inMiningArea;
	// bar comes ~2x a sec, same text = nothing new
	private String lastBar;
	private final TextPatterns patterns;
	// old recs have no block hits, Shafts mining rule stays off for them
	private boolean hitsKnown;
	// null = unknown (widget hidden, no chat yet). kept over world changes
	private Pet pet;
	// last widget line, only a change counts: the widget lags autopets chat
	private String petLine;

	public ShaftTracker(TextPatterns patterns, Consumer<ShaftEvent> listener) {
		this.chat = new ChatParser(patterns);
		this.scoreboard = new ScoreboardParser(patterns);
		this.tabList = new TabListParser(patterns);
		this.pets = new PetParser(patterns);
		this.listener = listener;
		this.patterns = patterns;
	}

	// false right after a world change
	public boolean inMiningArea() {
		return inMiningArea;
	}

	public Shaft current() {
		return shaft != null && shaft.confirmed ? shaft : null;
	}

	public void onWorldChange(long now) {
		if (shaft != null && shaft.confirmed) {
			shaft.leave(now);
			listener.accept(new ShaftLeft(shaft));
		}
		// transfer or mining right before a world change, msg after it
		shaft = shaft == null ? new Shaft(now, hitsKnown, -1, -1) : new Shaft(now, hitsKnown, shaft.transferAt(), shaft.minedAt());
		chat.reset();
		cold = null;
		corpses = List.of();
		corpsesKnown = false;
		inMiningArea = false;
		lastBar = null;
	}

	public void onChat(long now, String legacy, List<String> hovers) {
		Pet chatPet = pets.chat(legacy);
		if (chatPet != null) setPet(chatPet);
		ShaftEvent event = chat.parse(legacy, hovers);
		if (event == null) return;
		if (shaft != null) shaft.apply(event, now);
		listener.accept(event);
	}

	public void onActionBar(long now, String legacy) {
		boolean same = legacy.equals(lastBar);
		// resend still samples a pending block, 1st bar beats BlockWatch by a tick
		if (same && (shaft == null || !shaft.essencePending())) return;
		lastBar = legacy;
		Matcher m = patterns.match("fossil.essence", TextPatterns.clean(legacy));
		if (m == null) return;
		int amount = Integer.parseInt(m.group("amount"));
		if (shaft != null) shaft.sampleEssence(amount);
		if (!same) listener.accept(new FossilEssence(amount));
	}

	// own hits only (AttackBlockCallback, rec block_hit)
	public void onBlockHit(long now) {
		hitsKnown = true;
		if (shaft != null) shaft.mined(now, pet);
	}

	// BlockWatch block ids. gone = spread
	public void onBlockBreak(String block, List<String> gone) {
		int fossil = FOSSIL_BLOCKS.contains(block) ? 1 : 0;
		for (String other : gone) {
			if (FOSSIL_BLOCKS.contains(other)) fossil++;
		}
		if (fossil > 0 && shaft != null) shaft.addFossilBlocks(fossil);
	}

	public void onScoreboard(long now, List<String> lines) {
		ShaftId id = scoreboard.shaftId(lines);
		if (id != null) {
			Shaft candidate = candidate(now);
			candidate.confirmed = true;
			if (candidate.id() == null) {
				candidate.setId(id);
				listener.accept(new ShaftEntered(candidate));
			}
		}
		// cold line can vanish for a sec, keep the last value
		Integer newCold = scoreboard.cold(lines);
		if (newCold != null && !newCold.equals(cold)) {
			cold = newCold;
			if (shaft != null) shaft.setCold(now, newCold);
			listener.accept(new ColdChanged(newCold));
		}
	}

	public void onTabList(long now, List<String> lines) {
		// empty while loading, says nothing. first, tab listeners read it
		if (!lines.isEmpty()) inMiningArea = tabList.inMiningArea(lines);
		if (tabList.inMineshaft(lines)) candidate(now).confirmed = true;
		String line = pets.tabLine(lines);
		if (line != null && !line.equals(petLine)) {
			petLine = line;
			Pet shown = pets.tab(line);
			if (shown != null) setPet(shown);
		}
		// A present empty widget means no corpses; an absent widget is still loading.
		List<Corpse> newCorpses = tabList.corpses(lines);
		if (tabList.hasCorpsesWidget(lines) && (!corpsesKnown || !newCorpses.equals(corpses))) {
			corpses = newCorpses;
			corpsesKnown = true;
			if (shaft != null) shaft.setCorpses(newCorpses);
			listener.accept(new CorpsesChanged(newCorpses));
		}
	}

	// null = unknown
	public Pet pet() {
		return pet;
	}

	public String petLine() {
		return petLine;
	}

	// replay: what live knew when the log started, no event
	public void knowPet(Pet known, String line) {
		pet = known;
		petLine = line;
	}

	private void setPet(Pet next) {
		if (next.equals(pet)) return;
		pet = next;
		listener.accept(new PetOut(next));
	}

	private Shaft candidate(long now) {
		if (shaft == null) shaft = new Shaft(now, hitsKnown, -1, -1);
		return shaft;
	}
}
