package dev.skysurveyor.money;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;

import dev.skysurveyor.journal.BreakEntry;
import dev.skysurveyor.journal.Breaks;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.ShaftLoops.Loop;

// what a session, day, range or all time is worth (Docs/session-money-design.md)
// the journal screen, hud, report + pbs ask here. own values in, excluded shafts taken out here only
// immutable, the valuer decides the thread. spend = own consumables, a sessions cost (design 0.30 s5)
// + vanguard sales, session coins not shaft coins (design 0.32 s5)
public final class SessionMoney {
	private final Valuer valuer;
	private final Excluded excluded;
	private final Spend spend;

	public SessionMoney(Valuer valuer, Excluded excluded) {
		this(valuer, excluded, Spend.NONE);
	}

	public SessionMoney(Valuer valuer, Excluded excluded, Spend spend) {
		this.valuer = valuer;
		this.excluded = excluded;
		this.spend = spend;
	}

	// in the money. null = excluded or no price
	public Double shaft(JournalEntry entry) {
		return excluded.has(entry) ? null : valuer.net(entry);
	}

	// saved session, ends at its last activity
	public Worth of(SessionSummary session) {
		return span(session.start(), session.entries(), session.entries(), session.mining(), session.breaks(), session.breakAfter(), session.end(),
				null).plusSpent(spend.coins(session.id())).plusSold(spend.sales().coins(session.id()));
	}

	// type null = all. else only those shafts, no outside coins, consumables or sales, the sessions whole time
	public Worth of(SessionSummary session, String shaftType) {
		if (shaftType == null) return of(session);
		List<JournalEntry> typed = session.entries().stream().filter(entry -> shaftType.equals(entry.shaftType())).toList();
		return span(session.start(), typed, session.entries(), List.of(), session.breaks(), session.breakAfter(), session.end(), null);
	}

	// part of a saved session, after from up to to (the 1st part from its start)
	// shafts that left in it, mining saved in it, breaks clipped to it. parts cut at any times add up to of(session)
	// a consumable or sale counts where it falls, clamped into the session
	public Worth between(SessionSummary session, long from, long to) {
		return between(session, List.of(new Loop(null, from, to))).getFirst();
	}

	// sales + consumables after at, also past the sessions end. 0 = none
	public double paidAfter(SessionSummary session, long at) {
		Double spent = Spend.coins(spend.uses(session.id()).stream().filter(use -> use.at() > at).toList());
		Double sold = Sales.coins(spend.sales().sales(session.id()).stream().filter(sale -> sale.at() > at).toList());
		return (spent == null ? 0 : spent) + (sold == null ? 0 : sold);
	}

	// between per loop, in their order. spans built once, one pass over the lines
	public List<Worth> between(SessionSummary session, List<Loop> loops) {
		long start = session.start();
		long until = session.end();
		List<List<JournalEntry>> shafts = new ArrayList<>();
		List<List<MiningEntry>> mining = new ArrayList<>();
		for (int i = 0; i < loops.size(); i++) {
			shafts.add(new ArrayList<>());
			mining.add(new ArrayList<>());
		}
		for (JournalEntry entry : session.entries()) {
			for (int i = 0; i < loops.size(); i++) if (in(entry.endedAt(), start, loops.get(i))) shafts.get(i).add(entry);
		}
		for (MiningEntry entry : session.mining()) {
			for (int i = 0; i < loops.size(); i++) if (in(entry.at(), start, loops.get(i))) mining.get(i).add(entry);
		}
		List<List<Spend.Use>> used = new ArrayList<>();
		for (int i = 0; i < loops.size(); i++) used.add(new ArrayList<>());
		for (Spend.Use use : spend.uses(session.id())) {
			long at = Math.clamp(use.at(), start, Math.max(start, until));
			for (int i = 0; i < loops.size(); i++) if (in(at, start, loops.get(i))) used.get(i).add(use);
		}
		List<List<Sale>> sold = new ArrayList<>();
		for (int i = 0; i < loops.size(); i++) sold.add(new ArrayList<>());
		for (Sale sale : spend.sales().sales(session.id())) {
			long at = Math.clamp(sale.at(), start, Math.max(start, until));
			for (int i = 0; i < loops.size(); i++) if (in(at, start, loops.get(i))) sold.get(i).add(sale);
		}
		Spans spans = spans(session.entries(), session.breaks(), session.breakAfter(), start, until);
		List<Worth> worths = new ArrayList<>(loops.size());
		for (int i = 0; i < loops.size(); i++) {
			long a = Math.max(loops.get(i).from(), start);
			long b = Math.min(loops.get(i).to(), until);
			Double spent = Spend.coins(used.get(i));
			Double sales = Sales.coins(sold.get(i));
			if (b <= a) {
				worths.add(coins(shafts.get(i), mining.get(i), null, 0, 0).plusSpent(spent).plusSold(sales));
				continue;
			}
			long rate = spans.rate(a, b);
			worths.add(coins(shafts.get(i), mining.get(i), null, rate, Math.max(0, rate - spans.off(a, b))).plusSpent(spent).plusSold(sales));
		}
		return worths;
	}

	private static boolean in(long at, long start, Loop loop) {
		return at <= loop.to() && (at > loop.from() || loop.from() <= start);
	}

	// day, range, all time
	public Worth of(List<SessionSummary> sessions) {
		Worth total = Worth.NONE;
		for (SessionSummary session : sessions) total = total.plus(of(session));
		return total;
	}

	// running session up to now, w/ or w/o a shaft yet
	// breaks incl the one going on. breakAfter = the setting. inside = net of the shaft ur in, null = none
	public Worth live(long start, List<JournalEntry> saved, List<MiningEntry> mining, List<BreakEntry> breaks, long breakAfter, long now,
			Double inside) {
		return live(start, saved, mining, breaks, breakAfter, now, inside, null);
	}

	// insideRare = rare drops of the shaft ur in, null = none
	public Worth live(long start, List<JournalEntry> saved, List<MiningEntry> mining, List<BreakEntry> breaks, long breakAfter, long now,
			Double inside, RareDrops insideRare) {
		Worth worth = span(start, saved, saved, mining, breaks, breakAfter, now, inside).plusSpent(spend.coins(start))
				.plusSold(spend.sales().coins(start));
		return insideRare == null || inside == null ? worth : worth.withRare(insideRare);
	}

	// shafts in the money, f.e. whose lines a drops line shows
	public List<JournalEntry> inMoney(List<JournalEntry> entries) {
		if (excluded.isEmpty()) return entries;
		return entries.stream().filter(entry -> !excluded.has(entry)).toList();
	}

	// hud all time = what stats shows + the running session (live below)
	// saved: shafts in the money + mining of sessions w/ a shaft. no times, no consumables (allTime w/ the running one adds them)
	public Worth allTime(List<JournalEntry> shafts, List<MiningEntry> mining) {
		return allTime(shafts, mining, withShaft(shafts));
	}

	// withShaft = sessions w/ a saved shaft, shafts may be only the new ones
	public Worth allTime(List<JournalEntry> shafts, List<MiningEntry> mining, Set<Long> withShaft) {
		return coins(shafts, allTimeMining(mining, withShaft), null, 0, 0);
	}

	// + the running session. saved = allTime of the saved entries, running = its saved shafts + mining
	// its mining isnt in saved till it has a saved shaft, so it counts here
	public Worth allTime(Worth saved, List<JournalEntry> running, List<MiningEntry> runningMining, Double inside) {
		return saved.plus(coins(List.of(), runningMining(running, runningMining), inside, 0, 0));
	}

	// same + consumables and sales of the saved sessions w/ a shaft and the running one (id null = none)
	public Worth allTime(Worth saved, Collection<Long> withShaft, Long runningId, List<JournalEntry> running, List<MiningEntry> runningMining,
			Double inside) {
		Set<Long> sessions = new HashSet<>(withShaft);
		if (runningId != null) sessions.add(runningId);
		return allTime(saved, running, runningMining, inside).plusSpent(spend.coins(sessions)).plusSold(spend.sales().coins(sessions));
	}

	// consumables of these sessions, null = none or no price
	public Double spent(Collection<Long> sessions) {
		return spend.coins(sessions);
	}

	public static Set<Long> withShaft(List<JournalEntry> shafts) {
		Set<Long> sessions = new HashSet<>();
		for (JournalEntry entry : shafts) sessions.add(entry.sessionId());
		return sessions;
	}

	// the mining all time counts, the drops line takes the same
	public static List<MiningEntry> allTimeMining(List<MiningEntry> mining, Set<Long> withShaft) {
		return mining.stream().filter(entry -> withShaft.contains(entry.sessionId())).toList();
	}

	// the running sessions mining all time adds live
	public static List<MiningEntry> runningMining(List<JournalEntry> running, List<MiningEntry> mining) {
		return running.isEmpty() ? mining : List.of();
	}

	// by part, item, corpse + shaft type. lists in the callers order
	public MoneyStats breakdown(List<JournalEntry> entries, List<MiningEntry> mining) {
		return MoneyStats.of(entries, this::counted, mining, valuer::lines, valuer.ironman());
	}

	// + the sessions consumables + sales
	public MoneyStats breakdown(SessionSummary session) {
		return breakdown(session.entries(), session.mining()).withSpent(Spend.lines(spend.uses(session.id())))
				.withSold(spend.sales().coins(session.id()));
	}

	// a range: entries + mining of these sessions, + their consumables + sales
	public MoneyStats breakdown(List<SessionSummary> sessions, List<JournalEntry> entries, List<MiningEntry> mining) {
		List<Long> ids = sessions.stream().map(SessionSummary::id).toList();
		return breakdown(entries, mining).withSpent(spend.lines(ids)).withSold(spend.sales().coins(ids));
	}

	// frozen perfection coins in mined gems. mined = mined shafts, excluded + unpriced left out
	public PristineCoins pristine(List<JournalEntry> mined, ToDoubleFunction<JournalEntry> perCorpse) {
		return PristineCoins.of(mined, this::counted, perCorpse);
	}

	// bazaar tax taken off what came in, taxed = breakdown of the same lists. 0 = no tax line
	public double tax(List<JournalEntry> entries, List<MiningEntry> mining, MoneyStats taxed) {
		Valuer untaxed = valuer.untaxed();
		if (untaxed == null) return 0;
		return MoneyStats.tax(taxed, new SessionMoney(untaxed, excluded).breakdown(entries, mining));
	}

	private ShaftValue counted(JournalEntry entry) {
		return excluded.has(entry) ? null : valuer.value(entry);
	}

	// shafts = the ones summed, all = every shaft of the span (time)
	private Worth span(long start, List<JournalEntry> shafts, List<JournalEntry> all, List<MiningEntry> mining, List<BreakEntry> breaks,
			long breakAfter, long now, Double inside) {
		long until = Math.max(end(start, all, mining), now);
		Spans spans = spans(all, breaks, breakAfter, start, until);
		long rate = spans.rate(start, until);
		return coins(shafts, mining, inside, rate, Math.max(0, rate - spans.off(start, until)));
	}

	private Worth coins(List<JournalEntry> shafts, List<MiningEntry> mining, Double inside, long rate, long money) {
		Double coins = null;
		RareDrops rare = null;
		int counted = 0;
		int valued = 0;
		int out = 0;
		for (JournalEntry entry : shafts) {
			if (excluded.has(entry)) {
				out++;
				continue;
			}
			counted++;
			Double net = valuer.net(entry);
			if (net == null) continue;
			valued++;
			coins = MoneyStats.plus(coins, net);
			RareDrops one = valuer.rare(entry);
			if (one != null) rare = one.plus(rare);
		}
		Double outside = null;
		for (MiningEntry entry : mining) outside = MoneyStats.plus(outside, valuer.total(entry));
		return new Worth(coins, outside, inside, counted, valued, out, rate, money, null, rare);
	}

	// last activity, mining after the last shaft counts
	private static long end(long start, List<JournalEntry> entries, List<MiningEntry> mining) {
		long end = entries.isEmpty() ? start : Math.max(start, entries.getLast().endedAt());
		return mining.isEmpty() ? end : Math.max(end, mining.getLast().at());
	}

	// breaks + pauses, w/ excluded shafts as pauses too (null = none excluded)
	private record Spans(List<long[]> breaks, List<long[]> withExcluded) {
		long rate(long a, long b) {
			return b - a - Breaks.within(breaks, a, b);
		}

		// excluded time not already a break or pause, else a pause in one counts twice
		long off(long a, long b) {
			return withExcluded == null ? 0 : Breaks.within(withExcluded, a, b) - Breaks.within(breaks, a, b);
		}
	}

	private Spans spans(List<JournalEntry> entries, List<BreakEntry> breaks, long breakAfter, long start, long until) {
		return new Spans(Breaks.spans(breaks, start, until, breakAfter),
				excluded.isEmpty() ? null : Breaks.spans(withExcluded(entries, breaks), start, until, breakAfter));
	}

	private List<BreakEntry> withExcluded(List<JournalEntry> entries, List<BreakEntry> breaks) {
		List<BreakEntry> all = new ArrayList<>(breaks);
		for (JournalEntry entry : entries) {
			// as a pause = counts whole
			if (excluded.has(entry)) all.add(new BreakEntry(BreakEntry.VERSION, entry.sessionId(), entry.enteredAt(), entry.endedAt(), "excluded"));
		}
		return all;
	}
}
