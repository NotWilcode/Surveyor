package dev.skysurveyor.mining;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.AlertTitle;
import dev.skysurveyor.mixin.AbstractContainerScreenAccessor;
import dev.skysurveyor.recorder.ShaftRecorder;
import dev.skysurveyor.settings.MiningSettings;
import dev.skysurveyor.sound.AlertSound;
import dev.skysurveyor.util.TextUtil;

// client thread. titles, sound + the menu cover on this client only. sends nothing,
// the one thing it changes is the Enter Mineshaft click (EntryClickMixin)
public final class LiveEntryCooldown {
	// display choices
	private static final int RED = 0xD0B02020;
	private static final int GREEN = 0xD020A040;
	private static final int BLOCKED_TEXT = 0xFFFF5555;
	private static final int BLOCKED_BACK = 0xC0000000;
	private static final float SMALL = 0.75f;

	private final EntryCooldown cooldown;
	private final Supplier<MiningSettings> settings;
	private final BooleanSupplier portalUp;
	private final AlertTitle title;
	private final ShaftRecorder recorder;

	public LiveEntryCooldown(Supplier<MiningSettings> settings, BooleanSupplier portalUp, AlertTitle title,
			ShaftRecorder recorder) {
		this.settings = settings;
		this.portalUp = portalUp;
		this.title = title;
		this.recorder = recorder;
		cooldown = new EntryCooldown(TextPatterns.defaults(), () -> settings.get().cooldownSeconds() * 1000L);
	}

	// hud + portal label, null = none running
	public Long left() {
		return cooldown.left(System.currentTimeMillis());
	}

	public void onEvent(ShaftEvent event) {
		long now = System.currentTimeMillis();
		if (event instanceof ShaftEvent.ShaftEntered entered) onEntered(entered.shaft().enteredAt());
		if (event instanceof ShaftEvent.PortalSpawned spawned && spawned.foundByYou()) {
			Long left = cooldown.onPortalSpawned(now);
			if (left != null && settings.get().isCooldownAlert()) showWait(left, now);
		}
	}

	// also the screenshot test
	public void onEntered(long at) {
		cooldown.onEntered(at);
	}

	public void onChat(String legacy) {
		cooldown.onChat(legacy);
	}

	public void onTick(Minecraft client) {
		long now = System.currentTimeMillis();
		if (cooldown.overAlert(now, portalUp.getAsBoolean()) && settings.get().isCooldownAlert()) {
			showOver(now);
			title.sound(client, AlertSound.COOLDOWN);
		}
		Long failed = cooldown.failed(now);
		if (failed != null) recorder.onEntryFailed(failed);
	}

	// also the screenshot test
	public void showWait(long left, long now) {
		title.show(AlertText.COOLDOWN_WAIT, title.titles().text(AlertText.COOLDOWN_WAIT, EntryCooldown.seconds(left)), now);
	}

	public void showOver(long now) {
		title.show(AlertText.COOLDOWN_OVER, title.titles().text(AlertText.COOLDOWN_OVER, null), now);
	}

	// true = swallow it. only Enter Mineshaft in Glacite Mineshaft, only w/ the setting on + the cooldown running
	public boolean onSlotClick(Screen screen, Slot slot) {
		if (slot == null || slot.container instanceof Inventory || !slot.hasItem()) return false;
		String menu = TextUtil.toLegacy(screen.getTitle());
		String name = TextUtil.toLegacy(slot.getItem().getHoverName());
		if (!cooldown.enterClick(menu, name)) return false;
		long now = System.currentTimeMillis();
		boolean block = cooldown.block(settings.get().isBlockEarlyEntry(), now);
		recorder.onEnterClick(cooldown.sinceEntry(now), block);
		if (!block) cooldown.onEnterClick(now);
		return block;
	}

	public boolean isMenu(Screen screen) {
		return screen instanceof AbstractContainerScreen<?> && cooldown.menu(TextUtil.toLegacy(screen.getTitle()));
	}

	// after the screen drew, under the tooltip. draws only
	public void renderCover(Screen screen, GuiGraphicsExtractor graphics) {
		if (!(screen instanceof AbstractContainerScreen<?> shown)) return;
		EntryCooldown.Cover cover = cooldown.cover(System.currentTimeMillis());
		if (cover == null) return;
		for (Slot slot : shown.getMenu().slots) {
			if (slot.container instanceof Inventory || !slot.hasItem() || !cooldown.enter(TextUtil.toLegacy(slot.getItem().getHoverName()))) continue;
			AbstractContainerScreenAccessor at = (AbstractContainerScreenAccessor) shown;
			draw(graphics, Minecraft.getInstance().font, at.skysurveyor$getLeftPos() + slot.x, at.skysurveyor$getTopPos() + slot.y, cover,
					!cover.go() && settings.get().isBlockEarlyEntry());
			return;
		}
	}

	// x, y = the slot's item corner
	public static void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, EntryCooldown.Cover cover, boolean blocked) {
		graphics.nextStratum();
		graphics.fill(x - 1, y - 1, x + 17, y + 17, cover.go() ? GREEN : RED);
		graphics.centeredText(font, cover.time(), x + 8, y + 4, 0xFFFFFFFF);
		if (!blocked) return;
		graphics.pose().pushMatrix();
		graphics.pose().translate(x + 8, y + 19);
		graphics.pose().scale(SMALL, SMALL);
		int half = font.width("Blocked") / 2 + 2;
		graphics.fill(-half, -2, half, font.lineHeight, BLOCKED_BACK);
		graphics.centeredText(font, "Blocked", 0, 0, BLOCKED_TEXT);
		graphics.pose().popMatrix();
	}
}
