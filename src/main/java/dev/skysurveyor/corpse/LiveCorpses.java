package dev.skysurveyor.corpse;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import dev.skysurveyor.data.CorpseSpots;
import dev.skysurveyor.data.CorpseSpots.Spot;
import dev.skysurveyor.data.CorpseType;
import dev.skysurveyor.detection.Shaft;
import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.ShaftEvent.CorpseLooted;
import dev.skysurveyor.hud.FossilWaypoint;
import dev.skysurveyor.settings.WaypointSettings;

// client thread. a box where the pings proved a corpse (through walls ok then), or on a corpse
// u really see: on screen + nothing in between. no stand read through walls (nick 12-09).
// small cubes on spots from our own data a corpse can still be on, fine through walls (nick 11-21)
public final class LiveCorpses {
	// display choices
	private static final int LOOK_TICKS = 5;
	private static final double SEE_RANGE = 64;
	private static final int FILL_ALPHA = 0x30000000;
	private static final float WIDTH = 2.5f;
	private static final double LABEL_ABOVE = 0.5;
	private static final int MAYBE_ALPHA = 0xA0000000;
	private static final float MAYBE_WIDTH = 1.5f;
	// organ donor ping, pitch = distance (log 12-09)
	private static final String PING = "block.note_block.harp";

	private final Supplier<Shaft> shaft;
	private final Supplier<WaypointSettings> settings;
	private final CorpseMap map = new CorpseMap();
	private final PingFinder pings = new PingFinder();
	private List<CorpseMap.Box> boxes = List.of();
	private List<Spot> maybe = List.of();
	private int ticks;

	public LiveCorpses(Supplier<Shaft> shaft, Supplier<WaypointSettings> settings) {
		this.shaft = shaft;
		this.settings = settings;
	}

	public void onTick(Minecraft client) {
		Shaft now = shaft.get();
		if (client.level == null || client.player == null || now == null || now.id() == null || !settings.get().isCorpse()) {
			boxes = List.of();
			maybe = List.of();
			return;
		}
		List<Spot> fixed = spots(now);
		Set<Spot> ruledOut = pings.ruledOut(now);
		List<Spot> confirmed = new ArrayList<>(pings.confirmed(now));
		for (Spot spot : map.counted(now, fixed, CorpseSpots.defaults().complete(now.id().id()), ruledOut)) {
			if (!confirmed.contains(spot)) confirmed.add(spot);
		}
		if (ticks++ % LOOK_TICKS == 0) look(client, now, fixed);
		boxes = map.boxes(now, fixed, confirmed);
		maybe = map.possible(now, fixed, confirmed, ruledOut);
	}

	// stands u really see, nothing read before the see check
	private void look(Minecraft client, Shaft now, List<Spot> fixed) {
		LocalPlayer player = client.player;
		Vec3 eye = player.getEyePosition();
		Vec3 forward = player.getViewVector(1);
		Vec3 right = forward.cross(new Vec3(0, 1, 0)).normalize();
		Vec3 up = right.cross(forward);
		double tanV = Math.tan(Math.toRadians(client.options.fov().get()) / 2);
		double tanH = tanV * client.getWindow().getWidth() / Math.max(1, client.getWindow().getHeight());
		for (ArmorStand stand : player.level().getEntitiesOfClass(ArmorStand.class, player.getBoundingBox().inflate(SEE_RANGE))) {
			if (map.seen(stand.getId())) continue;
			Vec3 to = stand.getBoundingBox().getCenter().subtract(eye);
			double ahead = to.dot(forward);
			boolean onScreen = ahead > 0 && Math.abs(to.dot(right)) <= ahead * tanH && Math.abs(to.dot(up)) <= ahead * tanV;
			// on screen + nothing opaque in between, nothing read before
			if (!onScreen || !sees(player.level(), eye, stand) || stand.isInvisible()) continue;
			CorpseType type = CorpseType.ofHelmet(skyblockId(stand.getItemBySlot(EquipmentSlot.HEAD)));
			if (type == null) continue;
			map.onSeen(now, fixed, stand.getId(), type, dye(stand.getItemBySlot(EquipmentSlot.CHEST)), stand.getX(), stand.getY(), stand.getZ());
		}
	}

	// corpses sit in ice, packed ice or snow (peridot 2 save), clear ice + glass dont block, opaque blocks do.
	// vanillas hasLineOfSight counts ice as a wall
	private static boolean sees(Level level, Vec3 eye, ArmorStand stand) {
		AABB box = stand.getBoundingBox();
		for (Vec3 to : List.of(stand.getEyePosition(), box.getCenter(), new Vec3(box.getCenter().x, box.maxY - 0.1, box.getCenter().z))) {
			Boolean blocked = BlockGetter.traverseBlocks(eye, to, level, (l, pos) -> l.getBlockState(pos).isSolidRender() ? Boolean.TRUE : null,
					l -> Boolean.FALSE);
			if (!blocked) return true;
		}
		return false;
	}

	public void onEvent(ShaftEvent event) {
		LocalPlayer player = Minecraft.getInstance().player;
		Shaft now = shaft.get();
		if (!(event instanceof CorpseLooted) || player == null || now == null) return;
		map.onLoot(now, spots(now), player.getX(), player.getY(), player.getZ());
		pings.onLoot(now);
	}

	// packet mixin. logs only have block harps so far, just in case
	public void onEntitySound(Holder<SoundEvent> sound, float pitch, int entityId) {
		ClientLevel level = Minecraft.getInstance().level;
		Entity entity = level == null ? null : level.getEntity(entityId);
		if (entity != null) onSound(sound, pitch, entity.getX(), entity.getY(), entity.getZ());
	}

	// packet mixin, after ensureRunningOnSameThread
	public void onSound(Holder<SoundEvent> sound, float pitch, double x, double y, double z) {
		Shaft now = shaft.get();
		if (now == null || !settings.get().isCorpse()) return;
		String id = sound.unwrapKey().map(key -> key.identifier().toString()).orElseGet(() -> sound.value().location().toString());
		if (!id.equals("minecraft:" + PING)) return;
		List<Spot> candidates = map.candidates(now, spots(now));
		if (candidates.isEmpty()) return;
		pings.onPing(now, x, y, z, pitch, candidates);
	}

	// BEFORE_GIZMOS, inside vanillas frame collector
	public void render() {
		List<CorpseMap.Box> shown = boxes;
		List<Spot> spots = maybe;
		if (shown.isEmpty() && spots.isEmpty()) return;
		int plain = settings.get().corpseRgb();
		Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
		for (Spot at : spots) {
			// small cube mid corpse, grows a bit w/ distance so u can still spot it
			Vec3 mid = new Vec3(at.x(), at.y() + CorpseMap.HEIGHT / 2, at.z());
			double h = Math.max(0.15, eye.distanceTo(mid) * 0.01);
			Gizmos.cuboid(new AABB(mid.x - h, mid.y - h, mid.z - h, mid.x + h, mid.y + h, mid.z + h), GizmoStyle.stroke(MAYBE_ALPHA | plain, MAYBE_WIDTH))
					.setAlwaysOnTop();
		}
		for (CorpseMap.Box box : shown) {
			Spot at = box.at();
			int rgb = box.rgb() < 0 ? plain : box.rgb();
			int stroke = 0xFF000000 | rgb;
			double distance = CorpseMap.distance(at, eye.x, eye.y, eye.z);
			// fill tints the screen from inside, same as the fossil
			GizmoStyle style = FossilWaypoint.filled(distance) ? GizmoStyle.strokeAndFill(stroke, WIDTH, FILL_ALPHA | rgb)
					: GizmoStyle.stroke(stroke, WIDTH);
			double h = CorpseMap.HALF_WIDTH;
			Gizmos.cuboid(new AABB(at.x() - h, at.y(), at.z() - h, at.x() + h, at.y() + CorpseMap.HEIGHT, at.z() + h), style).setAlwaysOnTop();
			Vec3 label = new Vec3(at.x(), at.y() + CorpseMap.HEIGHT + LABEL_ABOVE, at.z());
			Gizmos.billboardText(CorpseMap.label(box, distance), label,
					TextGizmo.Style.forColorAndCentered(stroke).withScale(FossilWaypoint.textScale(eye.distanceTo(label)))).setAlwaysOnTop();
		}
	}

	private static List<Spot> spots(Shaft now) {
		return CorpseSpots.defaults().get(now.id() == null ? null : now.id().id());
	}

	// null = no skyblock id
	private static String skyblockId(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? null : data.copyTag().getString("id").orElse(null);
	}

	// -1 = not dyed
	private static int dye(ItemStack stack) {
		DyedItemColor color = stack.get(DataComponents.DYED_COLOR);
		return color == null ? -1 : color.rgb() & 0xFFFFFF;
	}
}
