package dev.skysurveyor.ability;

import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.EntryTitle;
import dev.skysurveyor.mining.MiningMeter;
import dev.skysurveyor.settings.TitleSettings;

// hold = a boost used now is still on cooldown at the freeze. cooldown carries over the exit, no ready msg after it
// (9 of 17 late boosts cost the next spawns start, boost_carry.py). design in docs/suggestions-0.29-design.md
// client thread, or replay
public final class BoostHold {
	// holding: ready but hold it, hud says so. title once per hold. readyNow: the timers own ready alert (sound + title),
	// never during a hold
	public record Step(boolean holding, boolean title, boolean readyNow) {
	}

	private boolean titled;

	// left = freeze in, null = not in a shaft or cant tell yet. on = the setting. inMines = mines or a shaft
	public Step tick(long now, Long left, AbilityTimer timer, boolean on, boolean inMines) {
		AbilityTimer.View view = timer.view(now);
		Long cooldown = view == null ? null : timer.shaftLength(view.ability());
		boolean hold = on && left != null && cooldown != null && left < cooldown;
		// a campfire or the exit ends it, the next one titles again
		if (!hold) titled = false;
		boolean ready = view != null && view.phase() == AbilityTimer.Phase.READY;
		boolean title = hold && ready && !titled;
		if (title) titled = true;
		// held back, so it plays if the hold ends w/ it still ready
		boolean readyNow = !hold && timer.alert(now, inMines);
		return new Step(hold && ready, title, readyNow);
	}

	public static EntryTitle.Text text(String ability, TitleSettings titles) {
		String name = ability == null || MiningMeter.BOOST.equals(ability) ? "boost" : ability;
		return titles.text(AlertText.HOLD, name);
	}
}
