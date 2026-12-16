package dev.skysurveyor.portal;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import dev.skysurveyor.detection.ShaftEvent;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.hud.FossilWaypoint;
import dev.skysurveyor.portal.PortalStands.Portal;
import dev.skysurveyor.settings.PortalSettings;
import dev.skysurveyor.util.TextUtil;

// client thread. read from the world, so never through walls: no setAlwaysOnTop (hard rule)
public final class LivePortal {
	// display choices
	private static final int SCAN_TICKS = 10;
	private static final double BEAM_HALF = 0.15;
	// line starts 1 block ahead + a bit under the crosshair, from the eye itself it's a dot
	private static final double LINE_AHEAD = 1;
	private static final double LINE_BELOW = 0.1;
	// fake portal in the panel: ahead + to the left, so its line runs across the free view
	private static final double PREVIEW_AHEAD = 6;
	private static final double PREVIEW_LEFT = 4;
	private static final long PREVIEW_COOLDOWN = 12_000;
	// font px around the label text
	private static final int BACK_PAD = 2;

	private final PortalStands stands = new PortalStands(TextPatterns.defaults());
	private final Supplier<PortalSettings> settings;
	// ms, null = none running
	private final Supplier<Long> cooldownLeft;
	// fake portal while the panel is open, null = none
	private Portal preview;
	private Supplier<PortalSettings> previewLook;
	private int ticks;

	public LivePortal(Supplier<PortalSettings> settings, Supplier<Long> cooldownLeft) {
		this.settings = settings;
		this.cooldownLeft = cooldownLeft;
	}

	// every named stand the client has, any distance
	public void onTick(Minecraft client) {
		if (client.level == null || ticks++ % SCAN_TICKS != 0) return;
		List<PortalStands.Stand> seen = new ArrayList<>();
		for (Entity entity : client.level.entitiesForRendering()) {
			if (!(entity instanceof ArmorStand stand) || !stand.hasCustomName()) continue;
			Component name = stand.getCustomName();
			if (name == null) continue;
			seen.add(new PortalStands.Stand(stand.getId(), TextUtil.toLegacy(name), stand.getX(), stand.getY(), stand.getZ()));
		}
		stands.onScan(System.currentTimeMillis(), seen);
	}

	public void onEvent(ShaftEvent event) {
		if (event instanceof ShaftEvent.ShaftEntered) stands.onShaftEntered();
		if (event instanceof ShaftEvent.PortalSpawned spawned) stands.onPortalSpawned(System.currentTimeMillis(), spawned.foundByYou());
	}

	public void onWorldChange() {
		stands.onWorldChange();
	}

	// hud, null = no portal of urs up
	public Long ownLeft() {
		return stands.ownLeft(ownName(), System.currentTimeMillis());
	}

	// recorder, particles near a portal only
	public boolean near(double x, double y, double z, double range) {
		for (Portal portal : stands.all()) {
			if (portal.distance(x, y, z) <= range) return true;
		}
		return false;
	}

	// panel open: a portal ahead of u w/ the panel's look, drawn instead of the real ones. null = closed
	public void preview(Supplier<PortalSettings> look) {
		LocalPlayer player = Minecraft.getInstance().player;
		previewLook = look;
		if (look == null || player == null) {
			preview = null;
			return;
		}
		Vec3 view = player.getLookAngle();
		Vec3 flat = new Vec3(view.x, 0, view.z);
		flat = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
		// facing +z, left is +x
		Vec3 left = new Vec3(flat.z, 0, -flat.x);
		Vec3 at = player.position().add(flat.scale(PREVIEW_AHEAD)).add(left.scale(PREVIEW_LEFT));
		preview = new Portal(ownName(), (int) Math.floor(at.x), (int) Math.floor(player.getY()), (int) Math.floor(at.z),
				System.currentTimeMillis(), "preview");
	}

	// BEFORE_GIZMOS, inside vanillas frame collector
	public void render() {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) return;
		long now = System.currentTimeMillis();
		Portal fake = preview;
		Supplier<PortalSettings> look = previewLook;
		if (fake != null && look != null) {
			draw(client, look.get(), fake, now);
			return;
		}
		PortalSettings shown = settings.get();
		if (!shown.isShow()) return;
		for (Portal portal : stands.shown(ownName(), shown.whose())) draw(client, shown, portal, now);
	}

	private void draw(Minecraft client, PortalSettings s, Portal portal, long now) {
		Camera camera = client.gameRenderer.mainCamera();
		Vec3 eye = camera.position();
		double distance = portal.distance(eye.x, eye.y, eye.z);
		int x = portal.x();
		int y = portal.y();
		int z = portal.z();
		if (s.beam()) {
			Gizmos.cuboid(new AABB(x + 0.5 - BEAM_HALF, y + PortalBox.HEIGHT, z + 0.5 - BEAM_HALF, x + 0.5 + BEAM_HALF,
					y + PortalBox.HEIGHT + s.beamHeight(), z + 0.5 + BEAM_HALF), GizmoStyle.fill(s.beamArgb()));
		}
		if (s.box()) {
			int stroke = 0xFF000000 | s.boxRgb();
			float width = PortalBox.lineWidth(s.boxWidth());
			// fill tints the screen from inside, same as the fossil
			boolean fill = (s.fillArgb() >>> 24) > 0 && FossilWaypoint.filled(distance);
			Gizmos.cuboid(new AABB(x, y, z, x + 1, y + PortalBox.HEIGHT, z + 1),
					fill ? GizmoStyle.strokeAndFill(stroke, width, s.fillArgb()) : GizmoStyle.stroke(stroke, width));
		}
		if (s.line()) line(camera, s, new Vec3(x + 0.5, y + PortalBox.HEIGHT / 2.0, z + 0.5));
		if (s.label()) label(client, camera, s, portal, distance, now);
	}

	private static void line(Camera camera, PortalSettings s, Vec3 to) {
		Vec3 from = camera.position().add(vec(camera.forwardVector()).scale(LINE_AHEAD)).subtract(vec(camera.upVector()).scale(LINE_BELOW));
		Vec3 along = to.subtract(from);
		double length = along.length();
		if (length < 1e-3) return;
		Vec3 dir = along.scale(1 / length);
		float width = PortalBox.lineWidth(s.lineWidth());
		for (double[] dash : PortalBox.dashes(s.lineStyle(), length)) {
			Gizmos.line(from.add(dir.scale(dash[0])), from.add(dir.scale(dash[1])), s.lineArgb(), width);
		}
	}

	private void label(Minecraft client, Camera camera, PortalSettings s, Portal portal, double distance, long now) {
		// preview counts down over and over
		// valueOf: a long next to a Long unboxes null, no label then
		Long despawn = portal == preview ? Long.valueOf(PortalStands.LIFE_MILLIS - (now - portal.since()) % PortalStands.LIFE_MILLIS)
				: stands.left(portal, ownName(), now);
		// preview loops a 12 s one, else the real one
		Long cooldown = portal == preview ? Long.valueOf(PREVIEW_COOLDOWN - (now - portal.since()) % PREVIEW_COOLDOWN) : cooldownLeft.get();
		String text = PortalLabel.text(s.labelText(), distance, portal.owner(), now - portal.since(), despawn, cooldown);
		if (text.isBlank()) return;
		Vec3 at = new Vec3(portal.x() + 0.5, portal.y() + PortalBox.HEIGHT + PortalBox.LABEL_ABOVE, portal.z() + 0.5);
		Vec3 eye = camera.position();
		float scale = FossilWaypoint.textScale(eye.distanceTo(at)) * s.labelSize().scale;
		int back = s.backingArgb();
		if ((back >>> 24) > 0) {
			// font px to blocks, gizmo text is scale / 16 a px and hangs down from at
			double px = scale / 16.0;
			double half = (client.font.width(text) / 2.0 + BACK_PAD) * px;
			double top = BACK_PAD * px;
			double bottom = -(client.font.lineHeight + BACK_PAD - 1) * px;
			Vec3 left = vec(camera.leftVector());
			Vec3 up = vec(camera.upVector());
			// a hair behind the text, else they fight
			Vec3 c = at.add(vec(camera.forwardVector()).scale(0.01 + 0.002 * eye.distanceTo(at)));
			Vec3 tl = c.add(left.scale(half)).add(up.scale(top));
			Vec3 tr = c.add(left.scale(-half)).add(up.scale(top));
			Vec3 br = c.add(left.scale(-half)).add(up.scale(bottom));
			Vec3 bl = c.add(left.scale(half)).add(up.scale(bottom));
			Gizmos.rect(tl, bl, br, tr, GizmoStyle.fill(back));
		}
		Gizmos.billboardText(text, at, TextGizmo.Style.forColorAndCentered(0xFFFFFFFF).withScale(scale));
	}

	private static Vec3 vec(Vector3fc v) {
		return new Vec3(v.x(), v.y(), v.z());
	}

	// null = no player
	private static String ownName() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player == null ? null : player.getGameProfile().name();
	}
}
