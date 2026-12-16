package dev.skysurveyor.screen;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.MissingItemModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.data.IconRules;
import dev.skysurveyor.data.SkyblockItems;

// screen only
// sb id in custom_data like hypixel, texture mods might find it??
final class ItemIcons {
	// per screen, picks up pack changes
	private final Map<String, ItemStack> cache = new HashMap<>();
	private final IconRules standIns = IconRules.defaults();
	private final SkyblockItems items = SkyblockItems.defaults();

	ItemStack stack(String name) {
		return cache.computeIfAbsent(name, this::create);
	}

	// by skyblock id: bundled model, then hypixels list (model or head), then a stand-in by name
	ItemStack byId(String id, String name) {
		return cache.computeIfAbsent("#" + id, key -> createById(id, name));
	}

	// signature null = unsigned
	static ItemStack head(String id, String value, String signature) {
		ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
		CompoundTag data = new CompoundTag();
		data.putString("id", id);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		PropertyMap properties = new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", value, signature)));
		// name is never shown, uuid stable per id
		GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8)), "Surveyor", properties);
		stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(profile));
		return stack;
	}

	private ItemStack createById(String id, String name) {
		List<String> skin = Surveyor.MONEY.skins().get(id);
		if (skin != null) return head(id, skin.get(0), skin.size() > 1 ? skin.get(1) : null);
		SkyblockItems.Info info = items.byId(id);
		ItemStack stack = new ItemStack(standIn(name == null ? id : name));
		CompoundTag data = new CompoundTag();
		data.putString("id", id);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		String modelName = info != null && info.model() != null ? info.model() : Surveyor.MONEY.models().get(id);
		Identifier model = modelName == null ? null : Identifier.tryParse(modelName);
		if (model != null && isLoaded(model)) stack.set(DataComponents.ITEM_MODEL, model);
		if (info != null && info.glint() || id.equals("ENCHANTED_BOOK")) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	private ItemStack create(String name) {
		ItemStack stack = new ItemStack(standIn(name));
		SkyblockItems.Info info = items.get(name);
		if (info == null) return stack;

		CompoundTag data = new CompoundTag();
		data.putString("id", info.id());
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		Identifier model = info.model() == null ? null : Identifier.tryParse(info.model());
		if (model != null && isLoaded(model)) stack.set(DataComponents.ITEM_MODEL, model);
		if (info.glint()) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	private static boolean isLoaded(Identifier model) {
		return !(Minecraft.getInstance().getModelManager().getItemModel(model) instanceof MissingItemModel);
	}

	private Item standIn(String name) {
		Identifier id = Identifier.tryParse(standIns.itemId(name));
		Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(id);
		return item == Items.AIR ? Items.PAPER : item;
	}
}
