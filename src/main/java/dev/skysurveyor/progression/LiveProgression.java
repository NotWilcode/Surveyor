package dev.skysurveyor.progression;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import dev.skysurveyor.detection.LiveTracker;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.util.Guard;
import dev.skysurveyor.util.SmallFile;
import dev.skysurveyor.util.TextUtil;

// owned gear (progression-design.md s6). reads the held item, worn armour, the tab and menus the player opened
// sends + clicks nothing. client thread, the file on the io thread
public final class LiveProgression {
	private static final String FILE = "progression.json";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final EquipmentSlot[] ARMOR = { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };
	// only the times moved, display choice
	private static final long SAVE_EVERY_MILLIS = 10 * 60_000;
	// ur inventory for drills + deployables, display choice
	private static final int INVENTORY_TICKS = 100;

	private final Supplier<Owned.Place> place;
	private final BooleanSupplier onSkyblock;
	private final BiConsumer<String, JsonElement> seen;
	private GearText text;
	private Path file;
	private Consumer<Runnable> io;
	// null = not loaded yet, nothing read before that
	private Gear gear;
	private boolean canSave;
	private boolean dirty;
	private boolean timesMoved;
	private long savedAt;
	private Gear.Pet tabPet;
	// per the last "You equipped" line this game, null = unknown
	private String loadout;
	private int tick;
	// the menu on screen, once read w/ its contents in. null = not yet
	private AbstractContainerScreen<?> read;
	// goes up when gear or a mark changes, the tab rebuilds on it
	private int changes;

	// place null = not in a shaft or the tunnels. seen = gear_seen to the game log
	public LiveProgression(Supplier<Owned.Place> place, BooleanSupplier onSkyblock, BiConsumer<String, JsonElement> seen) {
		this.place = place;
		this.onSkyblock = onSkyblock;
		this.seen = seen;
	}

	public void start(Path folder, Consumer<Runnable> io) {
		this.file = folder.resolve(FILE);
		this.io = io;
		text = new GearText(TextPatterns.defaults(), Upgrades.current());
		Path target = file;
		io.accept(() -> {
			Gear read = SmallFile.read(target, Gear::fromJson, new Gear(), "owned gear");
			Minecraft.getInstance().execute(() -> Guard.run("progression load", () -> {
				// null = broken file still there, never save over it
				canSave = read != null;
				gear = read == null ? new Gear() : read;
				changes++;
				goalOwned();
			}));
		});
	}

	// newer upgrade data came in (UpgradeFeed): the drill ids and the tab follow. client thread
	public void upgradesChanged() {
		text = new GearText(TextPatterns.defaults(), Upgrades.current());
		changes++;
	}

	// null = not loaded yet
	public Gear gear() {
		return gear;
	}

	public int changes() {
		return changes;
	}

	// every menu was read, saved so the tab asks once
	public void synced() {
		if (gear == null || gear.synced()) return;
		gear.synced(true);
		dirty = true;
	}

	// null = none or not loaded yet
	public Goal goal() {
		return gear == null ? null : gear.goal();
	}

	// one at a time, a new one replaces it
	public void setGoal(String id, int tier) {
		long now = System.currentTimeMillis();
		int from = -1;
		List<String> gems = null;
		Upgrades all = Upgrades.current();
		if (gear != null && all.get(id) != null) {
			Map<String, Owned.Answer> answers = Owned.of(all, gear).all(Owned.Place.SHAFT, now);
			Owned.Answer a = answers.get(id);
			if (a.state() == Owned.State.HAS) from = a.have().tier();
			gems = ProgressionList.gemsHad(all, answers, id, tier);
		}
		goal(new Goal(id, tier, now, 0, false, from, gems));
	}

	public void clearGoal() {
		goal(null);
	}

	public void goalSaved(double coins) {
		Goal g = goal();
		if (g != null && g.saved() != coins) goal(g.withSaved(coins));
	}

	// the title showed
	public void goalReached() {
		Goal g = goal();
		if (g != null && !g.reached()) goal(g.withReached());
	}

	private void goal(Goal value) {
		if (gear == null) return;
		gear.goal(value);
		dirty = true;
	}

	// seen on u or marked had: the goal is done
	private void goalOwned() {
		Goal g = gear.goal();
		// an id the file dropped: no price, it stays till cleared
		if (g == null || Upgrades.current().get(g.id()) == null) return;
		Owned.Answer a = Owned.of(Upgrades.current(), gear).answer(g.id(), Owned.Place.SHAFT, System.currentTimeMillis());
		if (a.state() == Owned.State.HAS && a.highest() >= g.tier()) goal(null);
	}

	// own hits only, AttackBlockCallback
	public void onBlockHit(Player player) {
		Owned.Place at = place.get();
		if (gear == null || at == null) return;
		long now = System.currentTimeMillis();
		List<GearText.Slot> armor = new ArrayList<>();
		for (EquipmentSlot s : ARMOR) armor.add(slot(-1, player.getItemBySlot(s), false));
		Gear.Pet pet = tabPet != null && Gear.fresh(tabPet.at(), now) ? tabPet : null;
		changed(text.blockHit(gear, at.key, slot(-1, player.getMainHandItem(), false), armor, pet, loadout, now));
		timesMoved = true;
	}

	// raw chat, legacy
	public void onChat(String legacy) {
		if (text == null) return;
		String name = text.equipped(legacy);
		if (name != null) loadout = name;
	}

	// LiveTracker's look, every 10 ticks
	public void onPoll(LiveTracker.Poll poll) {
		if (text == null) return;
		Gear.Pet pet = text.tabPet(poll.tab(), poll.at());
		if (pet != null) tabPet = pet;
	}

	public void onTick(Minecraft client) {
		tick++;
		if (gear == null) return;
		long now = System.currentTimeMillis();
		screen(client, now);
		// a hypixel lobby has items too, ur drills arent gone then
		if (tick % INVENTORY_TICKS == 0 && onSkyblock.getAsBoolean()) inventory(client, now);
		if (dirty || timesMoved && now - savedAt >= SAVE_EVERY_MILLIS) save(now);
	}

	// container screens only, not ur inventory
	private void screen(Minecraft client, long now) {
		if (!(client.gui.screen() instanceof AbstractContainerScreen<?> shown) || shown instanceof InventoryScreen
				|| shown instanceof CreativeModeInventoryScreen) {
			read = null;
			return;
		}
		// each tick till its contents are in, a page can be gone in under 10. then every 10
		if (shown == read && tick % 10 != 0) return;
		// a click lifts the item off its slot till the server answers, it isnt gone
		if (!shown.getMenu().getCarried().isEmpty()) return;
		String title = TextUtil.toLegacy(shown.getTitle());
		if (text.menu(title) == null) return;
		List<GearText.Slot> slots = new ArrayList<>();
		for (Slot s : shown.getMenu().slots) {
			if (s.container instanceof Inventory || s.getItem().isEmpty()) continue;
			slots.add(slot(s.index, s.getItem(), true));
		}
		if (text.closes(slots)) read = shown;
		int reads = gear.reads();
		changed(text.screen(gear, title, slots, place.get(), loadout, now));
		// a read w/o a change still moves its time, for the Menus fold
		if (gear.reads() != reads) timesMoved = true;
	}

	// drills + deployables only, the rest of ur inventory isnt read
	private void inventory(Minecraft client, long now) {
		if (client.player == null) return;
		List<GearText.Slot> slots = new ArrayList<>();
		for (ItemStack stack : client.player.getInventory().getNonEquipmentItems()) {
			if (!stack.isEmpty()) slots.add(slot(-1, stack, false));
		}
		// empty for a moment on a world change, dont drop drills for that
		if (slots.isEmpty()) return;
		int reads = gear.reads();
		changed(text.inventory(gear, slots, now));
		if (gear.reads() != reads) timesMoved = true;
	}

	private void changed(List<String> keys) {
		if (keys.isEmpty()) return;
		dirty = true;
		changes++;
		for (String key : keys) seen.accept(key, gear.seenJson(key));
		goalOwned();
	}

	// null = empty. withLore = menus only, the rest reads name + custom data
	private static GearText.Slot slot(int index, ItemStack stack, boolean withLore) {
		if (stack.isEmpty()) return null;
		List<String> lore = new ArrayList<>();
		ItemLore lines = withLore ? stack.get(DataComponents.LORE) : null;
		if (lines != null) lines.lines().forEach(line -> lore.add(TextUtil.toLegacy(line)));
		CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
		return new GearText.Slot(index, TextUtil.toLegacy(stack.getHoverName()), lore, custom == null || custom.isEmpty() ? null : json(custom.copyTag()));
	}

	// item custom data as json. tests run log snbt through this too
	public static JsonObject json(CompoundTag tag) {
		return NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, tag).getAsJsonObject();
	}

	// "Have it" or a typed level from the tab (slice 3). tier -1 = doesnt have
	public void mark(String id, int tier) {
		if (gear == null) return;
		gear.mark(id, tier, System.currentTimeMillis());
		dirty = true;
		changes++;
		goalOwned();
	}

	public void unmark(String id) {
		if (gear == null) return;
		gear.unmark(id);
		dirty = true;
		changes++;
	}

	private void save(long now) {
		dirty = false;
		timesMoved = false;
		savedAt = now;
		if (!canSave || file == null) return;
		// a deep copy, so the io thread can write it out
		JsonObject out = gear.toJson();
		Path target = file;
		io.accept(() -> SmallFile.write(target, GSON.toJson(out)));
	}

	// before the io thread closes
	public void close() {
		if (gear != null && (dirty || timesMoved)) save(System.currentTimeMillis());
	}

	// /sv debug gear
	public List<String> listing() {
		if (gear == null) return List.of("§7[Surveyor] Owned gear not loaded yet.");
		return GearListing.lines(gear, Upgrades.current(), System.currentTimeMillis());
	}
}
