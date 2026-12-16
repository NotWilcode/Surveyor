package dev.skysurveyor.journal;

import java.util.ArrayList;
import java.util.List;

import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.journal.JournalStats.SessionSummary;

// sessions added up: an overview day, the picked ones, all time
// millis = wall clock, rateMillis = w/o breaks, spawn = avg over all their shafts
public record SessionTotals(long millis, long rateMillis, int shafts, int mined, long powder, int lapis, Long spawn) {
	public static SessionTotals of(List<SessionSummary> sessions) {
		long millis = 0;
		long rate = 0;
		int shafts = 0;
		int mined = 0;
		long powder = 0;
		int lapis = 0;
		List<JournalEntry> all = new ArrayList<>();
		for (SessionSummary s : sessions) {
			millis += s.lengthMillis();
			rate += s.rateMillis();
			shafts += s.shafts();
			mined += s.minedShafts();
			powder += s.powder();
			lapis += s.looted(CorpseType.LAPIS.label());
			all.addAll(s.entries());
		}
		return new SessionTotals(millis, rate, shafts, mined, powder, lapis, JournalStats.averageSearch(all));
	}

	public long breakMillis() {
		return millis - rateMillis;
	}

	public Double shaftsPerHour() {
		return JournalStats.perHour(shafts, rateMillis);
	}
}
