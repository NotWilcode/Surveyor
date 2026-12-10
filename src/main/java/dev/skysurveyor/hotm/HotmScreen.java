package dev.skysurveyor.hotm;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import dev.skysurveyor.hotm.HotmData.Cost;
import dev.skysurveyor.hotm.HotmData.Perk;
import dev.skysurveyor.hotm.HotmData.Stat;
import dev.skysurveyor.hotm.HotmData.Totals;
import dev.skysurveyor.screen.ModScreen;

/**
 * The tree: a 9 column x 10 row grid (tier 10 on top, tier 1 at the bottom) plus a bottom bar.
 * Column 0 is the tier marker (click it to set your HOTM tier), columns 1-8 hold perks.
 *
 *  - Left click: level a perk up (shift = up to 10 levels). Clicking an unlocked ability toggles it active.
 *  - Right click: switch an unlocked perk off (no stats, shows as redstone, still bridges the tree) or back on.
 *  - A perk can only be unlocked next to an already unlocked perk, starting from tier 1.
 *    The Core of the Mountain is the exception: it only needs HOTM tier 5.
 *  - Bottom bar: reset (barrier), export tree code (book and quill), import tree code (book).
 *  - Left panel: all stats you gain. Right panel: totals used and perk details.
 */
public class HotmScreen extends Screen implements ModScreen {
	private static final int COLS = 9;
	private static final int ROWS = 10; // tier rows; row 10 is the bottom bar
	private static final int BAR_RESET = 0, BAR_EXPORT = 6, BAR_IMPORT = 7;

	private final HotmData data = HotmData.INSTANCE;
	private int s, gx, gy, leftX, leftW, rightX, rightW;
	private Perk selected;
	private long resetArmedUntil;
	private int leftTab; // 0 = stats, 1 = save slots, 2 = presets
	private EditBox renameBox; // shown while naming a save slot or preset
	private int renameKind, renameIndex; // kind 1 = save slot, 2 = preset
	private String armedKey = "";
	private long armedUntil;
	private int mx, my;
	private int saveScroll;
	private int saveListTop, saveListBottom;
	private int panelClipBottom;
	private boolean draggingLeft;
	private int draggedPerk = -1;
	private record Hit(int x, int y, int w, int h, Runnable action) {}
	private final java.util.List<Hit> hits = new java.util.ArrayList<>();
	private String status = "";
	private int statusColor;
	private long statusUntil;

	public HotmScreen() {
		super(Component.literal("Heart of the Mountain"));
		Minecraft mc = Minecraft.getInstance();
		// save slots belong to the player (their UUID)
		HotmData.INSTANCE.setPlayer(mc.player != null ? mc.player.getUUID().toString() : "local");
	}

	@Override
	protected void init() {
		renameBox = null; // widgets are cleared when the screen is rebuilt
		int gap = Math.min(10, Math.max(4, this.width / 80));
		int minPanel = Math.min(80, Math.max(48, (this.width - 24) / 6));
		int byHeight = (this.height - 52) / (ROWS + 1);
		int byWidth = (this.width - 24 - 2 * gap - 2 * minPanel) / COLS;
		s = Math.max(6, Math.min(40, Math.min(byHeight, byWidth)));
		int rest = this.width - 24 - 2 * gap - COLS * s;
		leftW = Math.max(minPanel, Math.min(190, rest / 2));
		rightW = leftW;
		int total = leftW + gap + COLS * s + gap + rightW;
		leftX = (this.width - total) / 2;
		gx = leftX + leftW + gap;
		rightX = gx + COLS * s + gap;
		gy = (this.height - (ROWS + 1) * s) / 2 + 8;
	}

	// ---------------------------------------------------------------- helpers

	private Perk perkAt(int row, int idx) {
		int tier = ROWS - row;
		for (Perk p : data.perks) {
			if (p.tier == tier && p.col - 1 == idx) return p;
		}
		return null;
	}

	private int[] cellAt(double mx, double my) {
		if (mx < gx || my < gy) return null;
		int idx = (int) ((mx - gx) / s);
		int row = (int) ((my - gy) / s);
		if (idx >= COLS || row > ROWS) return null;
		return new int[]{row, idx};
	}

	private static String n(long v) {
		return String.format(Locale.ROOT, "%,d", v);
	}

	private static String kindName(char k) {
		return switch (k) {
			case 'm' -> "Mithril";
			case 'g' -> "Gemstone";
			default -> "Glacite";
		};
	}

	private static int kindColor(char k) {
		return switch (k) {
			case 'm' -> 0xFF55FF55;
			case 'g' -> 0xFFFF55FF;
			default -> 0xFF55FFFF;
		};
	}

	private Icons.Kind iconFor(Perk p) {
		int l = data.level(p);
		if (p.core) return Icons.Kind.REDSTONE_BLOCK;
		if (p.ability) {
			if (l < 1) return Icons.Kind.COAL_BLOCK;
			return data.active == p.id ? Icons.Kind.EMERALD_BLOCK : Icons.Kind.REDSTONE_BLOCK;
		}
		if (l < 1) return Icons.Kind.COAL;
		if (data.isOff(p)) return Icons.Kind.REDSTONE; // switched off: bridging only
		return l >= p.max ? Icons.Kind.DIAMOND : Icons.Kind.EMERALD;
	}

	private void slot(GuiGraphicsExtractor g, int x, int y, int color) {
		g.fill(x, y, x + s, y + s, 0xFF373737);
		g.fill(x + 1, y + 1, x + s, y + s, 0xFFFFFFFF);
		g.fill(x + 1, y + 1, x + s - 1, y + s - 1, color);
	}

	private void frame(GuiGraphicsExtractor g, int x, int w, int top, int bottom) {
		HotmStyle.panel(g, x, top, w, bottom - top);
	}

	/** Draws wrapped text inside a panel of the given width, returns the next free y. */
	private int para(GuiGraphicsExtractor g, String text, int x, int y, int color, int panelW) {
		int maxW = panelW - 12;
		StringBuilder line = new StringBuilder();
		for (String w : text.split(" ")) {
			if (this.font.width(w) > maxW) w = this.font.plainSubstrByWidth(w, maxW);
			String t = line.length() == 0 ? w : line + " " + w;
			if (this.font.width(t) > maxW && line.length() > 0) {
				if (y + this.font.lineHeight <= panelClipBottom) g.text(this.font, line.toString(), x, y, color, false);
				y += this.font.lineHeight + 1;
				line = new StringBuilder(w);
			} else {
				line = new StringBuilder(t);
			}
		}
		if (line.length() > 0) {
			if (y + this.font.lineHeight <= panelClipBottom) g.text(this.font, line.toString(), x, y, color, false);
			y += this.font.lineHeight + 1;
		}
		return y;
	}

	private String costText(Perk p) {
		int l = data.level(p);
		if (l >= p.max) return "Maxed out";
		int next = l + 1;
		Cost c = data.cost(p, next);
		int tk = data.tokensNeeded(p, l);
		String tokens = tk > 0 ? tk + (tk > 1 ? " tokens" : " token") : "";
		String powder = c.amount() > 0 ? n(c.amount()) + " " + kindName(c.kind()) + " powder" : "";
		String both = tokens.isEmpty() ? powder : (powder.isEmpty() ? tokens : tokens + " + " + powder);
		if (both.isEmpty()) both = "Free";
		return (l == 0 && p.costs == null ? "Unlock: " : "Level " + next + ": ") + both;
	}

	private void say(String text, boolean ok) {
		status = text;
		statusColor = ok ? 0xFF55FF55 : 0xFFFF6B6B;
		statusUntil = System.currentTimeMillis() + 5000;
	}

	// ----------------------------------------------------------------- render

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		hits.clear();
		mx = mouseX;
		my = mouseY;

		int top = gy - 20, bottom = gy + (ROWS + 1) * s + 6;
		panelClipBottom = Math.min(bottom - 6, this.height - 4);

		// grid frame
		if (data.isBordered()) {
			HotmStyle.panel(g, gx - 6, top, COLS * s + 12, bottom - top);
		} else {
			g.fill(gx - 6, top, gx + COLS * s + 6, bottom, 0xFF000000);
			g.fill(gx - 5, top + 1, gx + COLS * s + 5, bottom - 1, 0xFFC6C6C6);
		}
		g.text(this.font, "Heart of the Mountain", gx, gy - 14, 0xFF404040, false);

		Perk hover = null;
		int hoverBar = -1;
		for (int row = 0; row <= ROWS; row++) {
			for (int idx = 0; idx < COLS; idx++) {
				int x = gx + idx * s, y = gy + row * s;
				boolean over = mouseX >= x && mouseX < x + s && mouseY >= y && mouseY < y + s;

				if (row == ROWS) { // bottom bar
					slot(g, x, y, 0xFF8B8B8B);
					Icons.Kind k = idx == BAR_RESET ? Icons.Kind.BARRIER
							: idx == BAR_EXPORT ? Icons.Kind.EXPORT
							: idx == BAR_IMPORT ? Icons.Kind.IMPORT : null;
					if (k != null) {
						Icons.draw(g, k, x, y, s);
						if (over) hoverBar = idx;
					}
					continue;
				}
				if (idx == 0) { // tier marker
					int tier = ROWS - row;
					boolean open = tier <= data.hotmTier;
					slot(g, x, y, open ? 0xFF7FA650 : 0xFFA84A4A);
					String label = String.valueOf(tier);
					g.text(this.font, label, x + (s - this.font.width(label)) / 2,
							y + (s - this.font.lineHeight) / 2 + 1, open ? 0xFF1D2E0D : 0xFF2E0D0D, false);
					continue;
				}

				slot(g, x, y, 0xFF8B8B8B);
				Perk p = perkAt(row, idx);
				if (p == null) continue;
				Icons.draw(g, iconFor(p), x, y, s);
				int l = data.level(p);
				boolean reachable = l > 0 || data.connected(p);
				if (data.locked(p)) {
					g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x99555555);
				} else if (!reachable) {
					g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x66404040); // not connected yet
				} else if (l == 0 && data.canLevelUp(p)) {
					// perks you can unlock next: green frame
					g.fill(x + 1, y + 1, x + s - 1, y + 2, 0xFF55FF55);
					g.fill(x + 1, y + s - 2, x + s - 1, y + s - 1, 0xFF55FF55);
					g.fill(x + 1, y + 1, x + 2, y + s - 1, 0xFF55FF55);
					g.fill(x + s - 2, y + 1, x + s - 1, y + s - 1, 0xFF55FF55);
				}
				if (p.max > 1 && l > 0) {
					String lv = String.valueOf(l);
					g.text(this.font, lv, x + s - this.font.width(lv) - 2, y + s - this.font.lineHeight, 0xFFFFFFFF, true);
				}
				if (p == selected) {
					g.fill(x, y, x + s, y + 1, 0xFFFFFFFF);
					g.fill(x, y + s - 1, x + s, y + s, 0xFFFFFFFF);
					g.fill(x, y, x + 1, y + s, 0xFFFFFFFF);
					g.fill(x + s - 1, y, x + s, y + s, 0xFFFFFFFF);
				}
				if (over) {
					hover = p;
					g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x40FFFFFF);
				}
			}
		}

		drawLeftPanel(g, top, bottom);
		if (renameBox != null) {
			g.fill(leftX + 3, bottom - 36, leftX + leftW - 3, bottom - 3, 0xFF000000);
			g.text(this.font, "Name (Enter = ok, Esc = cancel)", leftX + 6, bottom - 33, 0xFFFFFF55, false);
			renameBox.extractRenderState(g, mouseX, mouseY, delta);
		}
		drawInfoPanel(g, top, bottom, hover != null ? hover : selected, hoverBar);
	}

	private void button(GuiGraphicsExtractor g, int x, int y, int w, String label, boolean enabled, boolean selected, Runnable action) {
		int h = 12;
		boolean over = enabled && mx >= x && mx < x + w && my >= y && my < y + h;
		int bg = !enabled ? 0xFF2A2A30 : selected ? 0xFF5A6A90 : over ? 0xFF6A6A78 : 0xFF4A4A56;
		g.fill(x, y, x + w, y + h, bg);
		g.fill(x, y, x + w, y + 1, enabled ? 0xFF8A8A98 : 0xFF3A3A40);
		g.text(this.font, label, x + (w - this.font.width(label)) / 2, y + 2, enabled ? 0xFFFFFFFF : 0xFF777777, false);
		if (enabled) hits.add(new Hit(x, y, w, h, action));
	}

	private boolean arm(String key) {
		long now = System.currentTimeMillis();
		if (key.equals(armedKey) && now < armedUntil) {
			armedKey = "";
			return true;
		}
		armedKey = key;
		armedUntil = now + 3000;
		return false;
	}

	private boolean armed(String key) {
		return key.equals(armedKey) && System.currentTimeMillis() < armedUntil;
	}

	private void finishLoad(String error, String okMessage) {
		if (error == null) {
			selected = null;
			say(okMessage, true);
		} else {
			say(error, false);
		}
	}

	private void drawLeftPanel(GuiGraphicsExtractor g, int top, int bottom) {
		frame(g, leftX, leftW, top, bottom);
		int x = leftX + 6, y = top + 6;
		int tw = (leftW - 12 - 4) / 3;
		String[] tabs = {"Stats", "Saves", "Presets"};
		for (int i = 0; i < 3; i++) {
			final int tab = i;
			button(g, x + i * (tw + 2), y, tw, tabs[i], true, leftTab == i, () -> leftTab = tab);
		}
		y += 18;
		button(g, x, y, leftW - 12, data.isBordered() ? "Seasonal borders: On" : "Seasonal borders: Off", true, false,
				() -> data.setBordered(!data.isBordered()));
		y += 16;

		if (leftTab == 0) {
			List<Stat> stats = data.stats();
			if (stats.isEmpty()) {
				para(g, "No stats yet. Level up a perk to see what you gain.", x, y, 0xFFAAAAAA, leftW);
				return;
			}
			for (Stat st : stats) {
				String value = "+" + HotmData.fmt(st.value()) + st.unit();
				y = para(g, st.name() + ": " + value, x, y, 0xFFB8E6B8, leftW);
				if (y > bottom - 12) break;
			}
			return;
		}

		if (leftTab == 1) { // unlimited save slots, saved per player
			saveListTop = y;
			saveListBottom = bottom - 7;
			int rowHeight = 44;
			int visibleRows = Math.max(1, (saveListBottom - saveListTop) / rowHeight);
			int maxScroll = Math.max(0, data.slotCount() - visibleRows);
			saveScroll = Math.clamp(saveScroll, 0, maxScroll);
			int bw = Math.max(1, (leftW - 20) / 2);
			g.enableScissor(leftX + 3, saveListTop, leftX + leftW - 3, saveListBottom);
			for (int i = saveScroll; i < data.slotCount() && y + rowHeight <= saveListBottom; i++) {
				final int slot = i;
				String code = data.slotCode(i);
				String desc = data.describe(code);
				g.text(this.font, fit(data.slotName(i), leftW - 12), x, y, 0xFFFFFF55, false);
				g.text(this.font, fit(desc == null ? "Empty" : desc, leftW - 12), x, y + this.font.lineHeight + 1,
						desc == null ? 0xFF777777 : 0xFFAAAAAA, false);
				int buttonsY = y + this.font.lineHeight * 2 + 3;
				button(g, x, buttonsY, bw, armed("s" + i) ? "Sure?" : "Save", true, false, () -> {
					if (!data.slotCode(slot).isEmpty() && !arm("s" + slot)) {
						say("Click Save again to overwrite " + data.slotName(slot) + ".", false);
						return;
					}
					data.saveSlot(slot);
					say("Saved your tree to " + data.slotName(slot) + ".", true);
				});
				button(g, x + bw + 4, buttonsY, bw, "Load", desc != null && !"unreadable".equals(desc), false,
						() -> finishLoad(data.loadSlot(slot), "Loaded " + data.slotName(slot) + "."));
				button(g, x, buttonsY + 13, bw, "Name", true, renameBox != null && renameKind == 1 && renameIndex == slot,
						() -> startRename(1, slot));
				boolean deletable = i < data.slotCount() - 1 && !code.isEmpty();
				button(g, x + bw + 4, buttonsY + 13, bw, armed("d" + i) ? "Sure?" : "Delete",
						deletable, false, () -> {
					if (!arm("d" + slot)) {
						say("Click Delete again to remove " + data.slotName(slot) + ".", false);
						return;
					}
					String name = data.slotName(slot);
					if (data.deleteSlot(slot)) {
						saveScroll = Math.min(saveScroll, Math.max(0, data.slotCount() - visibleRows));
						say("Deleted " + name + ".", true);
					}
				});
				y += rowHeight;
			}
			g.disableScissor();
			if (maxScroll > 0) {
				int trackTop = saveListTop, trackBottom = saveListBottom;
				int thumbHeight = Math.max(12, (trackBottom - trackTop) * visibleRows / data.slotCount());
				int thumbY = trackTop + (trackBottom - trackTop - thumbHeight) * saveScroll / maxScroll;
				g.fill(leftX + leftW - 4, trackTop, leftX + leftW - 2, trackBottom, 0xFF404048);
				g.fill(leftX + leftW - 4, thumbY, leftX + leftW - 2, thumbY + thumbHeight, 0xFFAAAAAA);
			}
			return;
		}

		// presets that ship with the mod (read only)
		for (int i = 0; i < HotmData.PRESET_COUNT; i++) {
			final int preset = i;
			HotmData.Preset pr = data.presets.get(i);
			String desc = data.describe(pr.code());
			g.text(this.font, fit(pr.name(), leftW - 12), x, y, 0xFFFFFF55, false);
			y += this.font.lineHeight + 1;
			g.text(this.font, fit(desc == null ? "Empty" : desc, leftW - 12), x, y, desc == null ? 0xFF777777 : 0xFFAAAAAA, false);
			y += this.font.lineHeight + 1;
			button(g, x, y, leftW - 12, "Load", desc != null && !"unreadable".equals(desc), false,
					() -> finishLoad(data.loadPreset(preset), "Loaded " + data.presets.get(preset).name() + "."));
			y += 18;
		}
	}

	/** Shortens text with "..." so it fits the given pixel width. */
	private String fit(String text, int maxW) {
		if (this.font.width(text) <= maxW) return text;
		String t = text;
		while (t.length() > 1 && this.font.width(t + "...") > maxW) t = t.substring(0, t.length() - 1);
		return t + "...";
	}

	private void startRename(int kind, int index) {
		stopRename();
		renameKind = kind;
		renameIndex = index;
		int bottom = gy + (ROWS + 1) * s + 6;
		renameBox = new EditBox(this.font, leftX + 6, bottom - 22, leftW - 12, 14, Component.literal("Name"));
		renameBox.setMaxLength(20);
		renameBox.setValue(kind == 1 ? data.slotName(index) : data.presets.get(index).name());
		this.addWidget(renameBox); // gets key presses, drawn by us on top of the panel
		this.setFocused(renameBox);
		renameBox.setFocused(true);
	}

	private void stopRename() {
		if (renameBox != null) {
			this.removeWidget(renameBox);
			renameBox = null;
		}
	}

	private void commitRename() {
		if (renameBox == null) return;
		String name = renameBox.getValue();
		data.setSlotName(renameIndex, name); // only save slots can be renamed
		stopRename();
		say("Renamed.", true);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (renameBox != null) {
			int key = event.key();
			if (key == InputConstants.KEY_ESCAPE) { // cancel the rename instead of closing the screen
				stopRename();
				return true;
			}
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				commitRename();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	private void drawInfoPanel(GuiGraphicsExtractor g, int top, int bottom, Perk p, int hoverBar) {
		frame(g, rightX, rightW, top, bottom);
		int x = rightX + 6, y = top + 8;

		Totals t = data.totals();
		g.text(this.font, "Total used", x, y, 0xFFFFFFFF, true);
		y += this.font.lineHeight + 3;
		boolean full = t.tokens() >= data.tokenCap();
		g.text(this.font, "Tokens: " + t.tokens() + " / " + data.tokenCap(), x, y, full ? 0xFFFF6B6B : 0xFFFFFFFF, false);
		y += this.font.lineHeight + 1;
		g.text(this.font, "Mithril: " + n(t.mithril()), x, y, kindColor('m'), false);
		y += this.font.lineHeight + 1;
		g.text(this.font, "Gemstone: " + n(t.gemstone()), x, y, kindColor('g'), false);
		y += this.font.lineHeight + 1;
		g.text(this.font, "Glacite: " + n(t.glacite()), x, y, kindColor('c'), false);
		y += this.font.lineHeight + 8;
		g.fill(x, y - 4, rightX + rightW - 6, y - 3, 0xFF555555);

		if (System.currentTimeMillis() < statusUntil) {
			y = para(g, status, x, y, statusColor, rightW) + 4;
		}

		boolean armed = System.currentTimeMillis() < resetArmedUntil;
		if (hoverBar == BAR_RESET || armed) {
			y = para(g, "Reset tree", x, y, 0xFFFF5555, rightW);
			para(g, armed ? "Click again to confirm." : "Click to reset all perks (asks to confirm).", x, y, 0xFFAAAAAA, rightW);
			return;
		}
		if (hoverBar == BAR_EXPORT) {
			y = para(g, "Export tree", x, y, 0xFFFFFF55, rightW);
			para(g, "Copies a short tree code to your clipboard (also saved to config/hotm_tree.txt).", x, y, 0xFFAAAAAA, rightW);
			return;
		}
		if (hoverBar == BAR_IMPORT) {
			y = para(g, "Import tree", x, y, 0xFFFFFF55, rightW);
			para(g, "Loads a tree code from your clipboard. Replaces your current tree.", x, y, 0xFFAAAAAA, rightW);
			return;
		}
		if (p == null) {
			para(g, "Hover a perk for details. Left click levels it up, right click switches it off or on. Click a tier number to set your HOTM tier.", x, y, 0xFFAAAAAA, rightW);
			return;
		}

		int l = data.level(p);
		y = para(g, p.name, x, y, 0xFFFFFF55, rightW);
		y = para(g, "Tier " + p.tier + " - level " + l + "/" + p.max, x, y, 0xFFAAAAAA, rightW);
		y += 3;
		if (p.max == 1) {
			y = para(g, data.effect(p, 1), x, y, 0xFFFFFFFF, rightW);
		} else if (l > 0) {
			y = para(g, data.effect(p, l), x, y, 0xFFFFFFFF, rightW);
		} else {
			y = para(g, "Not unlocked", x, y, 0xFFAAAAAA, rightW);
		}
		if (l < p.max && p.max > 1) {
			y = para(g, "Next: " + data.effect(p, l + 1), x, y, 0xFF999999, rightW);
		}
		y += 3;
		if (!p.ability && l > 0 && data.isOff(p)) {
			y = para(g, "Switched off: no stats, still connects the tree. Right click to turn on.", x, y, 0xFFFF8855, rightW);
		}
		if (p.ability && l >= 1) {
			y = para(g, data.active == p.id ? "Active ability. Right click to deactivate." : "Unlocked. Click to activate.", x, y, 0xFF55FF55, rightW);
		} else if (data.locked(p)) {
			y = para(g, "Requires HOTM tier " + p.tier, x, y, 0xFFFF6B6B, rightW);
		} else if (l == 0 && !data.connected(p)) {
			y = para(g, "Not connected. Unlock a perk next to this one first, working up from tier 1.", x, y, 0xFFFF6B6B, rightW);
		} else {
			y = para(g, costText(p), x, y, l >= p.max ? 0xFF55FFFF : 0xFFFFFFFF, rightW);
			if (l < p.max && !data.canLevelUp(p)) {
				y = para(g, "Token limit of " + data.tokenCap() + " reached. Level up the Core of the Mountain for more.", x, y, 0xFFFF6B6B, rightW);
			}
		}
		if (l > 0) {
			y = para(g, "Shift + right click: remove one level.", x, y + 3, 0xFFFF9955, rightW);
		}
	}

	// ------------------------------------------------------------------ input

	private void doExport() {
		String code = data.exportCode();
		Minecraft.getInstance().keyboardHandler.setClipboard(code);
		try {
			Files.writeString(data.treeFile(), code, StandardCharsets.UTF_8);
		} catch (IOException ignored) {
			// the clipboard copy is the main path
		}
		say("Copied tree code (" + code.length() + " characters).", true);
	}

	private void doImport() {
		String code = Minecraft.getInstance().keyboardHandler.getClipboard();
		if ((code == null || code.isBlank()) && Files.exists(data.treeFile())) {
			try { // clipboard unavailable: read config/hotm_tree.txt instead
				code = Files.readString(data.treeFile(), StandardCharsets.UTF_8);
			} catch (IOException ignored) {
				// fall through
			}
		}
		String error = data.importCode(code);
		if (error == null) {
			selected = null;
			say("Tree imported.", true);
		} else {
			say(error, false);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int button = event.button();
		if (button == 0) {
			for (Hit h : hits) {
				if (event.x() >= h.x() && event.x() < h.x() + h.w() && event.y() >= h.y() && event.y() < h.y() + h.h()) {
					h.action().run();
					return true;
				}
			}
		}
		if (button == 0 || button == 1) {
			int[] c = cellAt(event.x(), event.y());
			if (c != null) {
				if (c[0] == ROWS) { // bottom bar
					if (button == 0) {
						if (c[1] == BAR_RESET) {
							long now = System.currentTimeMillis();
							if (now < resetArmedUntil) {
								data.reset();
								resetArmedUntil = 0;
								say("Tree reset.", true);
							} else {
								resetArmedUntil = now + 3000;
							}
							return true;
						}
						if (c[1] == BAR_EXPORT) {
							doExport();
							return true;
						}
						if (c[1] == BAR_IMPORT) {
							doImport();
							return true;
						}
					}
				} else if (c[1] == 0) { // tier marker: set HOTM tier
					if (button == 0) {
						data.setHotmTier(ROWS - c[0]);
						return true;
					}
				} else {
					Perk p = perkAt(c[0], c[1]);
					if (p != null) {
						selected = p;
						if (button == 1) {
							if (event.hasShiftDown()) data.levelDown(p);
							else data.toggleOff(p);
						} else if (event.hasControlDown()) {
							data.maxLevel(p);
						} else if (p.ability && data.level(p) >= 1) {
							data.toggleActive(p);
						} else {
							int times = event.hasShiftDown() ? 10 : 1;
							for (int i = 0; i < times; i++) if (!data.levelUp(p)) break;
						}
						return true;
					}
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent drag, double dx, double dy) {
		if (drag.button() == 0) {
			int[] c = cellAt(drag.x(), drag.y());
			if (c != null && c[1] > 0 && c[0] < ROWS) {
				Perk p = perkAt(c[0], c[1]);
				if (p != null && p.id != draggedPerk) {
					draggedPerk = p.id;
					selected = p;
					if (drag.hasControlDown()) data.maxLevel(p);
					else data.levelUp(p);
					draggingLeft = true;
					return true;
				}
			}
		}
		return super.mouseDragged(drag, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent release) {
		draggingLeft = false;
		draggedPerk = -1;
		return super.mouseReleased(release);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (leftTab == 1 && mouseX >= leftX && mouseX < leftX + leftW &&
				mouseY >= saveListTop && mouseY < saveListBottom) {
			int visibleRows = Math.max(1, (saveListBottom - saveListTop) / 44);
			int maxScroll = Math.max(0, data.slotCount() - visibleRows);
			saveScroll = Math.max(0, Math.min(maxScroll, saveScroll - (int) Math.signum(verticalAmount)));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}
}
