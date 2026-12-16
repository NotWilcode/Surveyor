package dev.skysurveyor.progression;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientPacketListener;

import dev.skysurveyor.Surveyor;

// the only thing in the mod that sends (CLAUDE.md hard rules, Nick 2026-12-12): one command that opens a game
// menu, from Menu's fixed list, when the player clicks Open on the progression tab. one per click
// only ProgressionPanel's Open click calls open(). never a keybind, timer, loop, retry, or a click in the menu
public final class MenuCommands {
	private static final MenuGate GATE = new MenuGate();
	// the game test never sends, set by its jvm arg
	private static final boolean OFF = Boolean.getBoolean("skysurveyor.gametest");

	private MenuCommands() {
	}

	// Open shows greyed when false
	public static boolean canOpen(Menu menu) {
		return menu.confirmed && menu.read && !OFF && Surveyor.EFFECTS.onSkyblock();
	}

	// client thread, from the click. true = sent
	public static boolean open(Menu menu) {
		Minecraft client = Minecraft.getInstance();
		ClientPacketListener connection = client.getConnection();
		if (OFF || connection == null || client.player == null) return false;
		boolean container = client.gui.screen() instanceof AbstractContainerScreen<?>;
		if (GATE.check(menu, Surveyor.EFFECTS.onSkyblock(), container, System.currentTimeMillis()) != null) return false;
		// a command packet, not chat
		connection.sendCommand(menu.command());
		return true;
	}
}
