package dev.skysurveyor.looks;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import dev.skysurveyor.api.look.LookAddon;
import dev.skysurveyor.api.look.LookAddonRegistry;
import dev.skysurveyor.hud.HudLayout;
import dev.skysurveyor.hud.HudLayout.Box;
import dev.skysurveyor.hud.HudLook;
import dev.skysurveyor.hud.HudPlace;
import dev.skysurveyor.settings.LooksSettings;

// HUD box and sidebar looks. client thread
public final class LiveLooks implements HudLook {
	// gametest forces a december day
	public static volatile Supplier<LocalDate> today = LocalDate::now;
	// 20 fps, display choice (mockup)
	private static final int FRAME = 50;
	// unused textures go after this
	private static final long KEEP = 5000;

	private final Supplier<LooksSettings> settings;
	private final Supplier<List<Box>> boxes;
	private final Map<String, Tex> textures = new HashMap<>();
	private final Snowman hudSnowman = new Snowman();
	private final Snowman previewSnowman = new Snowman();
	// the editor's per box calls reuse the frame
	private final Frame hudFrame = new Frame();
	private final Frame previewFrame = new Frame();
	private int next;
	// header fill held back until the lines fill
	private int[] header;
	private long dayCheckedAt = Long.MIN_VALUE;
	private LocalDate day = LocalDate.now();

	private static final class Tex {
		final Identifier id;
		final DynamicTexture texture;
		final int w;
		final int h;
		long usedAt;

		Tex(Identifier id, DynamicTexture texture, int w, int h) {
			this.id = id;
			this.texture = texture;
			this.w = w;
			this.h = h;
		}
	}

	public LiveLooks(Supplier<LooksSettings> settings, Supplier<List<Box>> boxes) {
		this.settings = settings;
		this.boxes = boxes;
	}

	private boolean on(LooksSettings s) {
		long now = Util.getMillis();
		// a date check a second is plenty
		if (now - dayCheckedAt > 1000 || now < dayCheckedAt) {
			dayCheckedAt = now;
			day = today.get();
		}
		return s.on(day);
	}

	private boolean hudOn(LooksSettings s) {
		return on(s) && s.isHud();
	}

	public int version() {
		LooksSettings s = settings.get();
		return Objects.hash(hudOn(s), s.look(), s.style(), LookAddonRegistry.version());
	}

	public int[] room(Box box) {
		LooksSettings s = settings.get();
		if (!hudOn(s) || box.background == HudLayout.Background.NONE) return null;
		return room(s, ground(box));
	}

	public int[] room(LooksSettings s, boolean ground) {
		LookAddon addon = LookAddonRegistry.find(s.look());
		if (addon != null) return addon.room(ground);
		return s.isSeasonal() ? XmasPaint.room(s.style(), ground) : new int[4];
	}

	// village only where nothing hangs under it, from stickTo so the room never moves boxes
	private boolean ground(Box box) {
		for (Box other : boxes.get()) {
			if (other != box && other.stickSide == HudPlace.Side.BELOW && box.id != null && box.id.equals(other.stickTo)) return false;
		}
		return true;
	}

	public void paint(GuiGraphicsExtractor graphics, List<Drawn> drawn, Drawn only, boolean moving) {
		List<El> els = new ArrayList<>();
		float[] scales = new float[drawn.size()];
		int onlyAt = -1;
		for (int i = 0; i < drawn.size(); i++) {
			Drawn d = drawn.get(i);
			els.add(new El("hud:" + d.box().id, El.Kind.HUD, d.bounds().x(), d.bounds().y(), d.bounds().width(), d.bounds().height(), d.width(),
					d.height(), ground(d.box()), 0));
			scales[i] = d.box().scale;
			if (d == only) onlyAt = i;
		}
		LooksSettings s = settings.get();
		hudFrame.paint(graphics, s, els, scales, only == null ? -1 : onlyAt, moving ? hudSnowman : null);
	}

	// help pane: two boxes, the second stuck under the first. rects x, y, w, h. look on whatever the date
	public void preview(GuiGraphicsExtractor graphics, LooksSettings s, int[][] rects) {
		List<El> els = new ArrayList<>();
		for (int i = 0; i < rects.length; i++) {
			int[] r = rects[i];
			els.add(new El("preview:" + i, El.Kind.HUD, r[0], r[1], r[2], r[3], r[2], r[3], i == rects.length - 1, 0));
		}
		previewFrame.paint(graphics, s, els, null, -1, previewSnowman);
	}

	// one painted set of boxes, kept for the 50 ms frame
	private final class Frame {
		private String key;
		private List<El> els = List.of();
		private final List<Buf> bufs = new ArrayList<>();

		// only = index to draw alone, -1 = all. man null = no snowman
		void paint(GuiGraphicsExtractor graphics, LooksSettings s, List<El> fresh, float[] scales, int only, Snowman man) {
			long t = Util.getMillis() / FRAME * FRAME;
			LookAddon addon = LookAddonRegistry.find(s.look());
			XmasPaint.Opts opts = opts(s, t);
			StringBuilder k = new StringBuilder().append(opts);
			for (El e : fresh) {
				k.append('|').append(e.id).append(e.x).append(',').append(e.y).append(',').append(e.w).append(',').append(e.h).append(',')
						.append(e.bw).append(',').append(e.bh).append(e.ground);
			}
			k.append('|').append(s.look()).append('|').append(LookAddonRegistry.version());
			if (!k.toString().equals(key)) {
				key = k.toString();
				if (addon == null) XmasPaint.plan(fresh);
				bufs.clear();
				for (El e : fresh) {
					Buf b = addon == null ? XmasPaint.paint(e, opts) : addon.paint(e, s.accent().rgb, s.opacity() / 100.0, t);
					bufs.add(b);
					upload(e.id, b);
				}
				els = fresh;
			}
			for (int i = 0; i < els.size(); i++) {
				if (only >= 0 && i != only) continue;
				El e = els.get(i);
				blit(graphics, e.id, bufs.get(i), e.x, e.y, scales == null ? 1 : scales[i]);
			}
			if (man != null && addon == null && s.isSeasonal()) {
				man.draw(els, s.style(), s.accent().rgb, s.isMoves(), Util.getMillis(), (x, y, argb) -> graphics.fill(x, y, x + 1, y + 1, argb));
			}
			sweep();
		}
	}

	private XmasPaint.Opts opts(LooksSettings s, long t) {
		return new XmasPaint.Opts(s.style(), s.accent().rgb, s.opacity() / 100.0, s.snow(), t);
	}

	// sidebar header fill. true = held back, drawn w/ the lines
	public boolean boardHeader(int x0, int y0, int x1, int y1, int color) {
		LooksSettings s = settings.get();
		header = null;
		if (!on(s) || !s.isBoard()) return false;
		header = new int[] { x0, y0, x1, y1, color };
		return true;
	}

	// sidebar lines fill. false = draw vanilla, call headerFallback too
	public boolean boardLines(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
		int[] head = header;
		if (head == null) return false;
		LooksSettings s = settings.get();
		LookAddon addon = LookAddonRegistry.find(s.look());
		int[] room = room(s, true);
		int bx = head[0] - room[0] - 1;
		int by = head[1] - room[1] - 1;
		int bw = Math.max(1, x1 - bx);
		int bh = Math.max(1, y1 - by + room[3] + 1);
		El e = new El("board", El.Kind.BOARD, bx, by, bw, bh, bw, bh, true, y0 - by);
		Buf b;
		if (addon != null) {
			long t = Util.getMillis() / FRAME * FRAME;
			b = addon.paint(e, s.accent().rgb, s.opacity() / 100.0, t);
		} else {
			XmasPaint.plan(List.of(e));
			b = XmasPaint.paint(e, opts(s, Util.getMillis() / FRAME * FRAME));
		}
		upload(e.id, b);
		blit(graphics, e.id, b, bx, by, 1);
		header = null;
		sweep();
		return true;
	}

	// lines fill went vanilla after the header was held back
	public void headerFallback(GuiGraphicsExtractor graphics) {
		int[] head = header;
		header = null;
		if (head != null) graphics.fill(head[0], head[1], head[2], head[3], head[4]);
	}

	private void upload(String key, Buf b) {
		Tex tex = textures.get(key);
		if (tex == null || tex.w != b.width() || tex.h != b.height()) {
			if (tex != null) Minecraft.getInstance().getTextureManager().release(tex.id);
			Identifier id = Identifier.fromNamespaceAndPath("skysurveyor", "looks/" + next++);
			NativeImage image = new NativeImage(NativeImage.Format.RGBA, b.width(), b.height(), false);
			DynamicTexture texture = new DynamicTexture(() -> "Surveyor looks", image);
			Minecraft.getInstance().getTextureManager().register(id, texture);
			tex = new Tex(id, texture, b.width(), b.height());
			textures.put(key, tex);
		}
		NativeImage pixels = tex.texture.getPixels();
		if (pixels == null) return;
		for (int y = 0; y < b.height(); y++) {
			for (int x = 0; x < b.width(); x++) pixels.setPixel(x, y, b.argb(x, y));
		}
		tex.texture.upload();
		tex.usedAt = Util.getMillis();
	}

	private void blit(GuiGraphicsExtractor graphics, String key, Buf b, int x, int y, float scale) {
		Tex tex = textures.get(key);
		if (tex == null || b == null) return;
		tex.usedAt = Util.getMillis();
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
		graphics.blit(RenderPipelines.GUI_TEXTURED, tex.id, -b.left(), -b.top(), 0, 0, b.width(), b.height(), b.width(), b.height());
		graphics.pose().popMatrix();
	}

	private void sweep() {
		long now = Util.getMillis();
		for (Iterator<Tex> it = textures.values().iterator(); it.hasNext();) {
			Tex tex = it.next();
			if (now - tex.usedAt < KEEP) continue;
			Minecraft.getInstance().getTextureManager().release(tex.id);
			it.remove();
		}
	}
}
