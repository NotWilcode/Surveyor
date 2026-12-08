package dev.skysurveyor.effects;

import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;

import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.AlertTitle;
import dev.skysurveyor.sound.AlertSound;

// client thread. title + sound on this client only, sends nothing
public final class LiveRanOut {
	private final RanOutAlert alert = new RanOutAlert();
	private final LiveEffects effects;
	private final BooleanSupplier inMines;
	private final BooleanSupplier on;
	private final AlertTitle title;

	public LiveRanOut(LiveEffects effects, BooleanSupplier inMines, BooleanSupplier on, AlertTitle title) {
		this.effects = effects;
		this.inMines = inMines;
		this.on = on;
		this.title = title;
	}

	// after the effects tick
	public void onTick(Minecraft client) {
		long now = System.currentTimeMillis();
		alert.onRanOut(effects.takeRanOut());
		RanOutAlert.Alert shown = alert.tick(inMines.getAsBoolean(), on.getAsBoolean(), effects.left().keySet(),
				title.showing(AlertText.EFFECT, now));
		if (shown == null) return;
		title.show(AlertText.EFFECT, RanOutAlert.text(shown.ended(), title.titles()), now);
		if (shown.sound()) title.sound(client, AlertSound.EFFECT);
	}

	// screenshot test
	public void show(List<Consumable> ended) {
		title.show(AlertText.EFFECT, RanOutAlert.text(ended, title.titles()), System.currentTimeMillis());
	}
}
