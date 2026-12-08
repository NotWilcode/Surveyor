package dev.skysurveyor.debug;

import java.util.List;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.calc.GuideProgress;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.money.PriceBook;
import dev.skysurveyor.money.ShaftValue;
import dev.skysurveyor.report.ReportParts;
import dev.skysurveyor.settings.DevSettings;
import dev.skysurveyor.util.Guard;

// counts what the checks need since the game started. client thread
public final class LiveChecks {
	private final long started = System.currentTimeMillis();
	private boolean skyblockSeen;
	private boolean areaSeen;
	private int shaftsEntered;
	private int shaftsWithCorpses;
	private boolean corpsesThisShaft;
	private int blocks;
	private long firstBlock = -1;
	private int sacks;
	private long unpricedKey = -1;
	private JournalEntry unpricedFirst;
	private int unpricedCount;

	public void onEvent(ShaftEvent event) {
		if (event instanceof ShaftEvent.ShaftEntered entered) {
			shaftsEntered++;
			// tab can show them a poll before the scoreboard names the shaft
			corpsesThisShaft = !entered.shaft().corpses().isEmpty();
			if (corpsesThisShaft) shaftsWithCorpses++;
		} else if (event instanceof ShaftEvent.CorpsesChanged && shaftsEntered > 0 && !corpsesThisShaft) {
			corpsesThisShaft = true;
			shaftsWithCorpses++;
		} else if (event instanceof ShaftEvent.SacksChanged) {
			sacks++;
		}
	}

	// tab poll, every 10 ticks
	public void onTabList(List<String> lines) {
		if (!skyblockSeen && Surveyor.EFFECTS.onSkyblock()) skyblockSeen = true;
		if (areaSeen || !skyblockSeen) return;
		for (String line : lines) {
			if (TextPatterns.defaults().matches("tab.area", TextPatterns.clean(line))) {
				areaSeen = true;
				return;
			}
		}
	}

	public void onBlockBreak() {
		if (firstBlock < 0) firstBlock = System.currentTimeMillis();
		blocks++;
	}

	public List<Checks.Check> run() {
		long now = System.currentTimeMillis();
		PriceBook book = Surveyor.MONEY.book();
		List<Guard.Failure> errors = Guard.failures();
		GuideProgress progress = Surveyor.GUIDE.cachedProgress();
		Checks.Input in = new Checks.Input(now - started, skyblockSeen, areaSeen, shaftsEntered, shaftsWithCorpses, blocks,
				firstBlock < 0 ? 0 : now - firstBlock, sacks, Surveyor.EVENT_LOG.unmatched(), TextPatterns.overrides().size(),
				book.bazaarAt() <= 0 ? -1 : now - book.bazaarAt(), book.binsAt() <= 0 ? -1 : now - book.binsAt(), Surveyor.MONEY.lastPriceFailure(), unpriced(),
				Surveyor.journalSkippedLines().values().stream().mapToInt(Integer::intValue).sum(), Surveyor.SETTINGS.saveError(),
				Guard.errorCount(), errors.size(), Surveyor.SETTINGS.get().dev().autoRecord() == DevSettings.AutoRecord.MINING_AREAS,
				progress.shows() ? TextPatterns.strip(progress.line()) : null, Surveyor.GUIDE.cachedNumbers() != null);
		List<Checks.Check> checks = new java.util.ArrayList<>(Checks.run(in));
		CrashPickup.Crash crash = Surveyor.lastCrash;
		if (crash != null) checks.addFirst(Checks.lastGame(crash));
		return checks;
	}

	// items w/o a price in the newest session, as the journal values them
	// same journal + prices = same count, settings pages ask often
	private int unpriced() {
		// views + changes only go up, so their sum does too
		long key = (long) Surveyor.JOURNAL.entryCount() << 32 | (Surveyor.MONEY.changes() + Surveyor.JOURNAL.views());
		// entries only get added, a reload swaps the 1st one
		JournalEntry first = Surveyor.JOURNAL.firstEntry();
		if (key != unpricedKey || first != unpricedFirst) {
			unpricedKey = key;
			unpricedFirst = first;
			unpricedCount = countUnpriced();
		}
		return unpricedCount;
	}

	private static int countUnpriced() {
		SessionSummary newest = ReportParts.pick(JournalStats.sessions(Surveyor.JOURNAL.entries()), null);
		if (newest == null) return 0;
		int count = 0;
		for (JournalEntry entry : newest.entries()) {
			ShaftValue value = Surveyor.MONEY.valuer().value(entry);
			if (value != null) count += value.unpriced().size();
		}
		return count;
	}
}
