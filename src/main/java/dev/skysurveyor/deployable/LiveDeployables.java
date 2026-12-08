package dev.skysurveyor.deployable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import dev.skysurveyor.deployable.DeployableTimers.Change;
import dev.skysurveyor.deployable.DeployableTimers.RanOut;
import dev.skysurveyor.deployable.Deployables.Kind;
import dev.skysurveyor.detection.LiveTracker;
import dev.skysurveyor.detection.ScoreboardParser;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.hud.AlertTitle;
import dev.skysurveyor.sound.AlertSound;
import dev.skysurveyor.util.TextUtil;

// client thread. reads name stands the client already has, draws nothing in the world, sends nothing
public final class LiveDeployables {
	// countdown moves once a second. display choice
	private static final int SCAN_TICKS = 5;
	private static final int BAG_TICKS = 20;

	private final DeployableText text = new DeployableText(TextPatterns.defaults(), Deployables.defaults());
	private final DeployableTimers timers = new DeployableTimers(text);
	private final DeployableAlert alert = new DeployableAlert();
	private final ScoreboardParser scoreboard = new ScoreboardParser(TextPatterns.defaults());
	private final LiveTracker tracker;
	private final BooleanSupplier on;
	private final AlertTitle title;
	private Kind carried;
	private boolean inShaft;
	private int tick;

	public LiveDeployables(LiveTracker tracker, BooleanSupplier on, AlertTitle title) {
		this.tracker = tracker;
		this.on = on;
		this.title = title;
	}

	public void onTick(Minecraft client) {
		long now = System.currentTimeMillis();
		inShaft = tracker.currentShaft() != null;
		tick++;
		if (client.level != null && client.player != null) {
			if (tick % SCAN_TICKS == 0) scan(client.level, client.player, now);
			if (tick % BAG_TICKS == 0) carried = carried(client.player.getInventory());
			// only reads the key, a click in a menu isnt a placement
			if (client.options.keyUse.isDown() && client.gui.screen() == null) used(client.player.getInventory().getSelectedItem(), now);
		}
		Kind ranOut = null;
		for (Change change : timers.tick(now, inShaft)) {
			if (change instanceof RanOut out) ranOut = out.kind();
		}
		DeployableAlert.Alert shown = alert.tick(now, inShaft, on.getAsBoolean(), carried, timers.shown(now, inShaft), ranOut);
		if (shown == null) return;
		title.show(shown.title(), DeployableAlert.text(shown, title.titles()), now);
		if (shown.sound()) title.sound(client, AlertSound.DEPLOYABLE);
	}

	public void onChat(String legacy) {
		timers.onChat(System.currentTimeMillis(), legacy);
	}

	public void onPoll(LiveTracker.Poll poll) {
		timers.onServer(scoreboard.server(poll.scoreboard()));
	}

	// inShaft is still the last ticks
	public void onWorldChange() {
		timers.onWorldChange(System.currentTimeMillis(), inShaft);
		alert.onWorldChange();
	}

	// own hits only, block = id w/o namespace
	public void onBlockHit(String block) {
		if (tracker.inMiningArea() || tracker.currentShaft() != null) alert.onHit(System.currentTimeMillis(), MinedBlocks.defaults().counts(block));
	}

	// null = none out for u
	public DeployableTimers.Shown view() {
		return timers.shown(System.currentTimeMillis(), inShaft);
	}

	// screenshot test
	public void show(DeployableAlert.Alert shown) {
		title.show(shown.title(), DeployableAlert.text(shown, title.titles()), System.currentTimeMillis());
	}

	// every entity the client has, a shaft wisp counts at any distance
	private void scan(ClientLevel level, LocalPlayer player, long now) {
		List<DeployableTimers.Seen> seen = new ArrayList<>();
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof ArmorStand stand) || !stand.hasCustomName()) continue;
			Component name = stand.getCustomName();
			if (name == null || !text.maybeStand(name.getString())) continue;
			seen.add(new DeployableTimers.Seen(stand.getId(), TextUtil.toLegacy(name), stand.getX(), stand.getY(), stand.getZ()));
		}
		timers.onScan(now, seen, player.getX(), player.getY(), player.getZ());
	}

	private void used(ItemStack stack, long now) {
		Kind kind = kind(stack);
		if (kind != null && kind != Deployables.UNKNOWN) timers.onUse(now, kind);
	}

	// null = not a mining deployable
	private Kind kind(ItemStack stack) {
		if (stack.isEmpty()) return null;
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null || lore.lines().isEmpty()) return null;
		return text.item(TextUtil.toLegacy(stack.getHoverName()), List.of(TextUtil.toLegacy(lore.lines().getFirst())));
	}

	// 1st in file order, the one a title names
	private Kind carried(Inventory inventory) {
		Kind found = null;
		int foundAt = Integer.MAX_VALUE;
		List<Kind> order = text.deployables().kinds();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			Kind kind = kind(inventory.getItem(i));
			if (kind == null) continue;
			int at = order.indexOf(kind);
			if (at < 0) at = order.size();
			if (found == null || at < foundAt) {
				found = kind;
				foundAt = at;
			}
		}
		return found;
	}
}
