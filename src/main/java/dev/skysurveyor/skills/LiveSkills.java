package dev.skysurveyor.skills;

import java.nio.file.Path;
import java.util.concurrent.Executor;

import net.minecraft.client.Minecraft;

import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.AlertTitle;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JsonLinesFile;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.sound.AlertSound;

// reads the action bar only, sends nothing. on* = client thread, views any thread
public final class LiveSkills {
	private final LiveSettings settings;
	private final AlertTitle title;
	private final MiningXp xp;
	private volatile JsonLinesFile<XpGain> file;

	public LiveSkills(LiveSettings settings, AlertTitle title) {
		this.settings = settings;
		this.title = title;
		this.xp = new MiningXp(TextPatterns.defaults(), this::append, this::levelUp);
	}

	public void start(Path folder, Executor io) {
		JsonLinesFile<XpGain> lines = new JsonLinesFile<>(folder.resolve(XpGain.FILE), XpGain.class, XpGain::complete, io);
		file = lines;
		lines.load().thenAccept(xp::loaded);
	}

	private void append(XpGain line) {
		JsonLinesFile<XpGain> f = file;
		if (f != null) f.append(line);
	}

	// session null = none running, shaft = enteredAt of the shaft ur in
	public void onActionBar(String legacy, long now, Long session, Long shaft) {
		xp.onActionBar(legacy, now, session, shaft);
	}

	public void onShaftSaved(JournalEntry entry) {
		xp.onShaftSaved(entry.enteredAt(), entry.sessionId(), System.currentTimeMillis());
	}

	// after the journal, so a shaft that left is saved first
	public void onWorldChange() {
		xp.onWorldChange(System.currentTimeMillis());
		saveTotal();
	}

	public void onTick() {
		xp.onTick(System.currentTimeMillis());
	}

	private void levelUp(int level) {
		saveTotal();
		if (!settings.get().mining().isLevelUpAlert()) return;
		show(level, System.currentTimeMillis());
		title.sound(Minecraft.getInstance(), AlertSound.LEVEL_UP);
	}

	// also the screenshot test
	public void show(int level, long now) {
		title.show(AlertText.LEVEL_UP, title.titles().text(AlertText.LEVEL_UP, Integer.toString(level)), now);
	}

	// so the level shows before the first block next time
	private void saveTotal() {
		Long total = xp.total();
		if (total == null || total.equals(settings.get().skills().miningTotal())) return;
		settings.change(s -> s.withSkills(s.skills().withMiningTotal(total)));
	}

	public Long session(long id) {
		return xp.session(id);
	}

	public long allTime() {
		return xp.allTime();
	}

	// null = none
	public Long shaft(long enteredAt) {
		return xp.shaft(enteredAt);
	}

	// live, else the saved total. null = never seen
	public SkillLevels.Level level() {
		SkillLevels.Level live = xp.level();
		if (live != null) return live;
		Long saved = settings.get().skills().total();
		return saved == null ? null : SkillLevels.of(saved);
	}
}
