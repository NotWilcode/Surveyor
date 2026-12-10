package dev.skysurveyor.gambler;

import net.fabricmc.api.ClientModInitializer;

import dev.skysurveyor.api.look.LookAddonRegistry;

public final class Gambler implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		LookAddonRegistry.register(new GamblerLook());
	}
}
