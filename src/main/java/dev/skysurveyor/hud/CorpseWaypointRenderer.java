package dev.skysurveyor.hud;

import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import dev.skysurveyor.data.CorpseSpots;
import dev.skysurveyor.data.CorpseSpots.Spot;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.detection.CorpsePingTracker;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.settings.WaypointSettings;

// Fixed spots guide the ping search; corpse labels only appear on the crosshair target.
public final class CorpseWaypointRenderer {
	private static final int COLOR = 0xFF5555FF;
	private static final int CANDIDATE_COLOR = 0x805555FF;
	private static final float WIDTH = 2.5f;
	private static final double LABEL_ABOVE = 1.5;
	private static final float MIN_TEXT_SCALE = 0.4f;
	private static final double TEXT_SCALE_PER_METER = 0.08;

	private final Supplier<Shaft> shaft;
	private final Supplier<WaypointSettings> settings;
	private final CorpsePingTracker pings;

	public CorpseWaypointRenderer(Supplier<Shaft> shaft, Supplier<WaypointSettings> settings, CorpsePingTracker pings) {
		this.shaft = shaft;
		this.settings = settings;
		this.pings = pings;
	}

	public void render() {
		if (!settings.get().isCorpseWaypoints()) return;
		Shaft current = shaft.get();
		if (current == null || current.id() == null) return;

		Minecraft client = Minecraft.getInstance();
		Vec3 eye = client.gameRenderer.mainCamera().position();
		Spot target = pings.target();
		for (Spot spot : CorpseSpots.defaults().get(current.id().id())) {
			AABB box = new AABB(spot.x(), spot.y(), spot.z(), spot.x() + 1, spot.y() + 1, spot.z() + 1);
			Vec3 label = new Vec3(spot.x() + 0.5, spot.y() + 1 + LABEL_ABOVE, spot.z() + 0.5);
			double distance = eye.distanceTo(label);
			boolean selected = spot.equals(target);
			int color = selected ? COLOR : CANDIDATE_COLOR;
			Gizmos.cuboid(box, GizmoStyle.stroke(color, WIDTH)).setAlwaysOnTop();
			String text = (selected ? "Ping target " : "Possible corpse ") + Math.round(distance) + "m";
			float scale = (float) Math.max(MIN_TEXT_SCALE, TEXT_SCALE_PER_METER * distance);
			Gizmos.billboardText(text, label, TextGizmo.Style.forColorAndCentered(color).withScale(scale)).setAlwaysOnTop();
		}
		renderLookedAtCorpse(client, target, eye);
	}

	private static void renderLookedAtCorpse(Minecraft client, Spot target, Vec3 eye) {
		if (target == null || !(client.hitResult instanceof EntityHitResult hit)
				|| !(hit.getEntity() instanceof ArmorStand stand)) return;
		if (distance(target, stand.position()) > 6) return;
		CorpseLabel corpse = classify(stand.getItemBySlot(EquipmentSlot.HEAD));
		if (corpse == null) return;

		Vec3 label = stand.position().add(0, 2, 0);
		float scale = (float) Math.max(MIN_TEXT_SCALE, TEXT_SCALE_PER_METER * eye.distanceTo(label));
		Gizmos.billboardText(corpse.name(), label,
				TextGizmo.Style.forColorAndCentered(corpse.color()).withScale(scale)).setAlwaysOnTop();
	}

	private static CorpseLabel classify(ItemStack helmet) {
		if (helmet.isEmpty()) return null;
		String id = skyblockId(helmet);
		if (id != null) {
			String upper = id.toUpperCase(java.util.Locale.ROOT);
			if (upper.contains("MINERAL")) return corpseLabel(CorpseType.TUNGSTEN);
			if (upper.contains("LAPIS")) return corpseLabel(CorpseType.LAPIS);
			if (upper.contains("UMBER")) return corpseLabel(CorpseType.UMBER);
			if (upper.contains("VANGUARD")) return corpseLabel(CorpseType.VANGUARD);
		}
		if (helmet.is(Items.SEA_LANTERN)) return corpseLabel(CorpseType.LAPIS);
		if (helmet.is(Items.LEATHER_HELMET) && helmet.get(DataComponents.DYED_COLOR) != null) {
			return corpseLabel(CorpseType.UMBER);
		}
		return null;
	}

	private static CorpseLabel corpseLabel(CorpseType type) {
		return new CorpseLabel(type.label() + " corpse", CorpseType.argb(type.label()));
	}

	private static String skyblockId(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return null;
		CompoundTag tag = data.copyTag();
		return tag.getString("id").orElse(null);
	}

	private static double distance(Spot spot, Vec3 position) {
		double dx = spot.x() + 0.5 - position.x;
		double dy = spot.y() + 0.5 - position.y;
		double dz = spot.z() + 0.5 - position.z;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private record CorpseLabel(String name, int color) {
	}
}
