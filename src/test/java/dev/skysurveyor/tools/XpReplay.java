package dev.skysurveyor.tools;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.Journal;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalRun;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.skills.MiningXp;
import dev.skysurveyor.skills.SkillLevels;
import dev.skysurveyor.util.Format;

// mining xp over a rec, like LiveSkills (design 0.32 s2)
final class XpReplay {
	private final Consumer<String> out;
	private final MiningXp xp;
	private final Map<Long, Journal.Session> sessions = new LinkedHashMap<>();
	private long first = -1;
	private long last = -1;

	XpReplay(Consumer<String> out) {
		this.out = out;
		this.xp = new MiningXp(TextPatterns.defaults(), line -> {
		}, level -> out.accept("MINING " + level + " (level up title)"));
	}

	void onBar(String legacy, long now, JournalRun run, Shaft shaft) {
		Journal.Session session = run.activeSession(now);
		if (session != null) sessions.putIfAbsent(session.id(), session);
		long before = xp.allTime();
		xp.onActionBar(legacy, now, session == null ? null : session.id(), shaft == null ? null : shaft.enteredAt());
		if (xp.allTime() == before) return;
		if (first < 0) first = now;
		last = now;
	}

	void onShaftSaved(JournalEntry entry, long now) {
		xp.onShaftSaved(entry.enteredAt(), entry.sessionId(), now);
		Long gained = xp.shaft(entry.enteredAt());
		out.accept("  | Mining XP " + (gained == null ? "none" : "+" + Format.number(gained)));
	}

	void onWorldChange(long now) {
		xp.onWorldChange(now);
	}

	void onTick(long now) {
		xp.onTick(now);
	}

	void print(JournalRun run, long end) {
		System.out.println();
		SkillLevels.Level level = xp.level();
		if (level == null) {
			System.out.println("Mining XP: no Mining XP on the action bar");
			return;
		}
		System.out.println("Mining XP: total " + Format.number(xp.total()) + ", level " + level.level() + " (" + Format.number(level.done()) + " of "
				+ Format.number(level.need()) + "), seen " + Format.number(xp.allTime()) + " from " + Format.duration(first) + " to " + Format.duration(last));
		for (Journal.Session session : sessions.values()) {
			Long gained = xp.session(session.id());
			List<JournalEntry> entries = run.sessionEntries(session);
			long rate = entries.isEmpty() ? end - session.id()
					: new SessionSummary(session.id(), entries, run.sessionMining(session), run.sessionBreaks(session, end)).rateMillis(end);
			Double perHour = gained == null ? null : JournalStats.perHour(gained, rate);
			System.out.println("  session " + session.id() + ": " + (gained == null ? "none" : Format.number(gained)) + " XP in " + Format.duration(rate)
					+ (perHour == null ? "" : ", " + Format.number(Math.round(perHour)) + " XP / h")
					+ (perHour == null || perHour <= 0 ? "" : ", next level in " + Format.duration(Math.round(level.left() / perHour * 3_600_000))));
		}
	}

}
