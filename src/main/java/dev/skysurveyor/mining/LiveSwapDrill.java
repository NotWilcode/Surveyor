package dev.skysurveyor.mining;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

import net.minecraft.client.Minecraft;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.AlertTitle;
import dev.skysurveyor.sound.AlertSound;

// client thread. title + sound on this client only, sends nothing
public final class LiveSwapDrill {
	private final SwapDrillAlert alert = new SwapDrillAlert();
	private final BooleanSupplier on;
	private final IntSupplier at;
	private final AlertTitle title;

	public LiveSwapDrill(BooleanSupplier on, IntSupplier at, AlertTitle title) {
		this.on = on;
		this.at = at;
		this.title = title;
	}

	public void onEvent(ShaftEvent event) {
		if (event instanceof ShaftEvent.ShaftEntered || event instanceof ShaftEvent.ShaftLeft) alert.reset();
		if (!(event instanceof ShaftEvent.ColdChanged changed)) return;
		Integer cold = alert.onCold(changed.cold(), at.getAsInt(), on.getAsBoolean());
		if (cold == null) return;
		show(cold, System.currentTimeMillis());
		title.sound(Minecraft.getInstance(), AlertSound.SWAP_DRILL);
	}

	public void onWorldChange() {
		alert.reset();
	}

	// also the screenshot test
	public void show(int cold, long now) {
		title.show(AlertText.SWAP_DRILL, title.titles().text(AlertText.SWAP_DRILL, Integer.toString(cold)), now);
	}
}
