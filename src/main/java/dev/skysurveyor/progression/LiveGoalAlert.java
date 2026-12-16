package dev.skysurveyor.progression;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;

import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.AlertTitle;
import dev.skysurveyor.sound.AlertSound;

// client thread. Goal reached, once per goal. title + sound on this client only, sends nothing
public final class LiveGoalAlert {
	private final Supplier<Goal.Status> status;
	private final BooleanSupplier screenOpen;
	private final BooleanSupplier on;
	private final AlertTitle title;

	// screenOpen = a mod screen hides titles, so it waits
	public LiveGoalAlert(Supplier<Goal.Status> status, BooleanSupplier screenOpen, BooleanSupplier on, AlertTitle title) {
		this.status = status;
		this.screenOpen = screenOpen;
		this.on = on;
		this.title = title;
	}

	public void onTick(Minecraft client, LiveProgression live, ProgressionRows rows) {
		Goal.Status now = status.get();
		Goal goal = live.goal();
		if (now == null || goal == null || !now.reached() || goal.reached() || !same(now.goal(), goal) || screenOpen.getAsBoolean()) return;
		live.goalReached();
		if (!on.getAsBoolean()) return;
		ProgressionList.Row row = rows.result().row(goal.id());
		show(row == null ? goal.id() : row.name(), System.currentTimeMillis());
		title.sound(client, AlertSound.GOAL);
	}

	// the hud's status can be a refresh old
	private static boolean same(Goal a, Goal b) {
		return a.id().equals(b.id()) && a.tier() == b.tier() && a.setAt() == b.setAt();
	}

	// also the screenshot test
	public void show(String name, long now) {
		title.show(AlertText.GOAL, title.titles().text(AlertText.GOAL, name), now);
	}
}
