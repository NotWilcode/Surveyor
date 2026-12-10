package dev.skysurveyor.gambler;

import dev.skysurveyor.api.look.LookAddon;
import dev.skysurveyor.api.look.LookEntryContext;
import dev.skysurveyor.gambler.hud.GamblerEntrySlot;
import dev.skysurveyor.gambler.looks.GamblerPaint;
import dev.skysurveyor.looks.Buf;
import dev.skysurveyor.looks.El;

public final class GamblerLook implements LookAddon {
	@Override
	public String id() {
		return "gambler";
	}

	@Override
	public String label() {
		return "Gambler";
	}

	@Override
	public String description() {
		return "Green felt, gold trim and poker-chip accents.";
	}

	@Override
	public int[] room(boolean ground) {
		return GamblerPaint.room(ground);
	}

	@Override
	public Buf paint(El element, int accent, double opacity, long time) {
		return GamblerPaint.paint(element, new GamblerPaint.Opts(accent, opacity, time));
	}

	@Override
	public long entryFadeInMillis() {
		return 60;
	}

	@Override
	public long entryFadeOutMillis() {
		return 120;
	}

	@Override
	public boolean drawEntryTitle(LookEntryContext context) {
		GamblerEntrySlot.draw(context);
		return true;
	}
}
