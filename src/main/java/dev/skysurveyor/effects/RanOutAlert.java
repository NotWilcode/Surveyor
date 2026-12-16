package dev.skysurveyor.effects;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.EntryTitle;
import dev.skysurveyor.settings.TitleSettings;

// game says nothing when an effect ends, so our timer does (0.28.4 design). memory only, a restart drops it
public final class RanOutAlert {

	// sound = a fresh title, not one added to the one on screen
	public record Alert(List<Consumable> ended, boolean sound) {
	}

	private final Set<Consumable> waiting = new LinkedHashSet<>();
	private List<Consumable> shown = List.of();

	public void onRanOut(List<Consumable> ended) {
		waiting.addAll(ended);
	}

	// every tick. inMines = dwarven mines, tunnels or a shaft. running = timers going now. showing = our title still up
	// (AlertTitle's, another alert or a lobby swap hides it). null = nothing new
	public Alert tick(boolean inMines, boolean on, Set<Consumable> running, boolean showing) {
		if (!on) {
			waiting.clear();
			return null;
		}
		// eaten again before u got back, didnt run out after all
		waiting.removeAll(running);
		if (!inMines || waiting.isEmpty()) return null;
		// potato + filet end seconds apart, one title
		Set<Consumable> all = new LinkedHashSet<>(showing ? shown : List.of());
		all.addAll(waiting);
		waiting.clear();
		shown = new ArrayList<>(all);
		return new Alert(List.copyOf(shown), !showing);
	}

	// display choices: one = its name in the title, more = a line each
	// several w/ own text: names joined in {effect}
	public static EntryTitle.Text text(List<Consumable> ended, TitleSettings titles) {
		if (ended.size() > 1 && titles.isDefault(AlertText.EFFECT)) return text(ended);
		return titles.text(AlertText.EFFECT, String.join(", ", ended.stream().map(Consumable::label).toList()));
	}

	public static EntryTitle.Text text(List<Consumable> ended) {
		if (ended.size() == 1) return TitleSettings.DEFAULTS.text(AlertText.EFFECT, ended.getFirst().label());
		List<String> lines = new ArrayList<>();
		for (Consumable c : ended) lines.add("§7" + c.label());
		return new EntryTitle.Text("§cEffects ran out", lines, 1);
	}
}
