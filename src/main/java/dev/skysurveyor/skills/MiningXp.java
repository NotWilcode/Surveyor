package dev.skysurveyor.skills;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import dev.skysurveyor.detection.TextPatterns;

// gains -> xp.jsonl lines (design 0.32 s2). on* = client thread, the rest any thread
// a shafts xp is saved w/ the shaft, outside xp once a minute + on a world change
public final class MiningXp {
	// display choice, a crash loses at most this
	static final long FLUSH_MILLIS = 60_000;

	private final SkillXp xp;
	private final Consumer<XpGain> append;
	private final IntConsumer levelUp;
	private final XpSums sums = new XpSums();
	// unsaved, read by the hud thread
	private volatile long shaftKey;
	private volatile long shaftXp;
	private volatile long shaftSession;
	private volatile long outsideXp;
	private volatile long outsideSession;
	private long outsideSince;

	// append = save a line, levelUp = a level past 60 seen live
	public MiningXp(TextPatterns patterns, Consumer<XpGain> append, IntConsumer levelUp) {
		this.xp = new SkillXp(patterns);
		this.append = append;
		this.levelUp = levelUp;
	}

	// file read, io thread. lines saved since are in already
	public void loaded(List<XpGain> read) {
		sums.add(read);
	}

	// session null = none running, shaft = enteredAt of the shaft ur in, null = not in one
	public void onActionBar(String legacy, long now, Long session, Long shaft) {
		SkillXp.Gain gain = xp.onActionBar(legacy);
		if (gain.xp() > 0) add(gain.xp(), now, session == null ? 0 : session, shaft);
		// the game shows its own title up to 60
		if (gain.levelUp() != null && gain.levelUp() > SkillLevels.CAP) levelUp.accept(gain.levelUp());
	}

	private void add(long gained, long now, long session, Long shaft) {
		if (shaft != null) {
			if (shaftKey != shaft) unsavedShaft(now);
			shaftKey = shaft;
			shaftSession = session;
			shaftXp += gained;
			return;
		}
		if (outsideXp > 0 && outsideSession != session) flushOutside(now);
		if (outsideXp == 0) outsideSince = now;
		outsideSession = session;
		outsideXp += gained;
	}

	// the journal just saved this shaft
	public void onShaftSaved(long enteredAt, long session, long now) {
		if (enteredAt != shaftKey || shaftXp == 0) return;
		save(new XpGain(now, session, enteredAt, shaftXp));
		shaftXp = 0;
		shaftKey = 0;
	}

	// after the journal saw the shaft leave
	public void onWorldChange(long now) {
		unsavedShaft(now);
		flushOutside(now);
		xp.reset();
	}

	public void onTick(long now) {
		if (outsideXp > 0 && now - outsideSince >= FLUSH_MILLIS) flushOutside(now);
	}

	// shaft never saved, its xp still counts
	private void unsavedShaft(long now) {
		if (shaftXp > 0) save(new XpGain(now, shaftSession, 0, shaftXp));
		shaftXp = 0;
		shaftKey = 0;
	}

	private void flushOutside(long now) {
		if (outsideXp > 0) save(new XpGain(now, outsideSession, 0, outsideXp));
		outsideXp = 0;
	}

	private void save(XpGain line) {
		sums.add(List.of(line));
		append.accept(line);
	}

	// saved + unsaved. null = none seen
	public Long session(long id) {
		long pending = (shaftSession == id ? shaftXp : 0) + (outsideSession == id ? outsideXp : 0);
		Long saved = sums.session(id);
		if (saved == null) return pending > 0 ? pending : null;
		return saved + pending;
	}

	public long allTime() {
		return sums.allTime() + shaftXp + outsideXp;
	}

	// saved, or the shaft ur in. null = none
	public Long shaft(long enteredAt) {
		Long saved = sums.shaft(enteredAt);
		if (saved != null) return saved;
		return enteredAt == shaftKey && shaftXp > 0 ? shaftXp : null;
	}

	// null = not seen this run
	public Long total() {
		return xp.total();
	}

	public SkillLevels.Level level() {
		return xp.level();
	}
}
