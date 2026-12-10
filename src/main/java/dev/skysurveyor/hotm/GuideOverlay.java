package dev.skysurveyor.hotm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.joml.Vector2ic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.skysurveyor.hotm.HotmData.Cost;
import dev.skysurveyor.hotm.HotmData.Perk;
import dev.skysurveyor.mixin.AbstractContainerScreenAccessor;

/**
 * Draws your draft tree on top of the real Hypixel SkyBlock "Heart of the Mountain" menu and walks you through
 * building it, one step at a time. Toggle with the overlay key (O by default).
 *
 * The real menu is a 6 row chest: 5 tree rows (top row = highest visible tier) plus a bottom bar. The left column
 * holds green panes whose stack size is the tier number, which tells us how far the menu is scrolled.
 * Real perk state is read from the item in each slot: coal = locked, emerald = unlocked, diamond = maxed,
 * redstone dust = switched off, coal / redstone / emerald block = ability locked / unlocked / active.
 * Levels are read from a "Level n/m" line in the item lore when there is one.
 */
final class GuideOverlay {
	private static final Pattern LEVEL = Pattern.compile("Level\\s+(\\d+)\\s*/\\s*(\\d+)");
	private static final String TITLE = "Heart of the Mountain";

	private static final Logger LOG = LoggerFactory.getLogger("hotm");
	private static boolean enabled = true;
	private static boolean dumped;
	/** Steps we have already seen completed in the real menu (so scrolling away does not undo progress). */
	private static final Set<String> done = new HashSet<>();
	private static int manualIndex = -1;
	private static final Map<Integer, Integer> capturedLevels = new HashMap<>();
	private static final Set<Integer> capturedOff = new HashSet<>();
	private static final Set<Integer> capturedTiers = new HashSet<>();
	private static boolean captureStarted;
	private static int capturedTier = 1;
	private static int capturedActive = -1;
	private static String capturePlayer = "";
	private static int captureX, captureY, captureW, captureH;
	private static int previousX, previousY, previousW, previousH;
	private static int nextX, nextY, nextW, nextH;

	private GuideOverlay() {}

	static boolean isHotmScreen(Screen screen) {
		return screen.getTitle().getString().trim().equalsIgnoreCase(TITLE);
	}

	/** Called when a container screen opens, so the first draw logs what the menu really contains. */
	static void attached(Screen screen) {
		dumped = false;
		done.clear();
		manualIndex = -1;
		String player = Minecraft.getInstance().player == null
				? "local" : Minecraft.getInstance().player.getUUID().toString();
		if (!player.equals(capturePlayer) || capturedTiers.size() == 10) {
			capturedLevels.clear();
			capturedOff.clear();
			capturedTiers.clear();
			captureStarted = false;
			capturedTier = 1;
			capturedActive = -1;
		}
		capturePlayer = player;
		LOG.info("HOTM guide attached to container screen '{}'", screen.getTitle().getString());
	}

	static void toggle() {
		enabled = !enabled;
	}

	static void previousStep() {
		manualIndex = manualIndex < 0 ? -1 : Math.max(0, manualIndex - 1);
	}

	static void nextStep(int size) {
		if (size <= 0) return;
		if (manualIndex < 0) manualIndex = 0;
		manualIndex = Math.min(size - 1, manualIndex + 1);
	}

	public static boolean handleMouseClick(AbstractContainerScreen<?> screen, double mouseX, double mouseY) {
		if (mouseX >= captureX && mouseX < captureX + captureW && mouseY >= captureY && mouseY < captureY + captureH) {
			return captureActual(screen);
		}
		if (mouseX >= previousX && mouseX < previousX + previousW && mouseY >= previousY && mouseY < previousY + previousH) {
			previousStep();
			return true;
		}
		if (mouseX >= nextX && mouseX < nextX + nextW && mouseY >= nextY && mouseY < nextY + nextH) {
			nextStep(HotmData.INSTANCE.perks.isEmpty() ? 0 : plan(HotmData.INSTANCE).size());
			return true;
		}
		return false;
	}

	public static boolean captureActual(AbstractContainerScreen<?> screen) {
		AbstractContainerMenu menu = screen.getMenu();
		int rows = (menu.slots.size() - 36) / 9;
		if (rows < 2) return false;
		int treeRows = rows - 1;
		HotmData d = HotmData.INSTANCE;
		int topTier = topTier(menu, treeRows);
		if (topTier < 0) {
			LOG.warn("Could not read HOTM tier markers while capturing actual perks");
			captureMessage("HOTM capture failed: could not read the tier markers.");
			return false;
		}
		if (!captureStarted) {
			capturedLevels.clear();
			capturedOff.clear();
			capturedTiers.clear();
			capturedTier = 0;
			capturedActive = -1;
			captureStarted = true;
		}
		boolean capturedAny = false;
		for (int r = 0; r < treeRows; r++) {
			int tier = tierMarker(menu.getSlot(r * 9).getItem());
			if (tier < 1 || tier > 10) continue;
			Map<Integer, Integer> tierLevels = new HashMap<>(capturedLevels);
			Set<Integer> tierOff = new HashSet<>(capturedOff);
			int tierActive = capturedActive;
			boolean tierObserved = false;
			for (int c = 1; c < 9; c++) {
				Perk p = d.perkAt(tier, c + 1);
				if (p == null) continue;
				ItemStack stack = menu.getSlot(r * 9 + c).getItem();
				Real k = kindOf(stack, p);
				if (k == Real.EMPTY) continue;
				tierObserved = true;
				tierLevels.remove(p.id);
				tierOff.remove(p.id);
				if (p.ability && tierActive == p.id) tierActive = -1;
				int level = realLevel(p, stack, k);
				if (k == Real.UNLOCKED || k == Real.MAXED || k == Real.OFF ||
						k == Real.AB_UNLOCKED || k == Real.AB_ACTIVE) {
					int captured = k == Real.MAXED ? p.max : Math.max(1, level);
					tierLevels.put(p.id, Math.min(p.max, captured));
					if (k == Real.OFF) tierOff.add(p.id);
					if (p.ability && k == Real.AB_ACTIVE) tierActive = p.id;
				}
			}
			if (!tierObserved) continue;
			capturedTiers.add(tier);
			capturedTier = Math.max(capturedTier, tier);
			capturedLevels.clear();
			capturedLevels.putAll(tierLevels);
			capturedOff.clear();
			capturedOff.addAll(tierOff);
			capturedActive = tierActive;
			capturedAny = true;
		}
		if (!capturedAny) {
			captureMessage("HOTM capture failed: no perk states were recognized in the visible tiers.");
			return false;
		}
		d.importRealState(capturedTier, capturedLevels, capturedOff, capturedActive);
		done.clear();
		manualIndex = -1;
		captureMessage("Captured tiers " + capturedTiers.stream().sorted().toList()
				+ " (" + capturedLevels.size() + " perks).");
		return true;
	}

	private static int tierMarker(ItemStack marker) {
		if (marker.isEmpty()) return -1;
		Matcher matcher = Pattern.compile("(?:tier\\s*)?(\\d+)", Pattern.CASE_INSENSITIVE)
				.matcher(marker.getHoverName().getString());
		if (matcher.find()) {
			int number = Integer.parseInt(matcher.group(1));
			if (number >= 1 && number <= 10) return number;
		}
		int stackSize = marker.getCount();
		return stackSize >= 1 && stackSize <= 10 ? stackSize : -1;
	}

	private static void captureMessage(String message) {
		Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(Component.literal(message));
	}

	private static int topTier(AbstractContainerMenu menu, int treeRows) {
		int topTier = -1;
		for (int row = 0; row < treeRows; row++) {
			topTier = Math.max(topTier, tierMarker(menu.getSlot(row * 9).getItem()));
		}
		return topTier;
	}

	// ---------------------------------------------------------- real menu state

	private enum Real { EMPTY, LOCKED, UNLOCKED, MAXED, OFF, AB_LOCKED, AB_UNLOCKED, AB_ACTIVE }

	private static Real kindOf(ItemStack st) {
		if (st.isEmpty()) return Real.EMPTY;
		if (st.is(Items.COAL)) return Real.LOCKED;
		if (st.is(Items.EMERALD)) return Real.UNLOCKED;
		if (st.is(Items.DIAMOND)) return Real.MAXED;
		if (st.is(Items.REDSTONE)) return Real.OFF;
		if (st.is(Items.COAL_BLOCK)) return Real.AB_LOCKED;
		if (st.is(Items.REDSTONE_BLOCK)) return Real.AB_UNLOCKED;
		if (st.is(Items.EMERALD_BLOCK)) return Real.AB_ACTIVE;
		return Real.EMPTY;
	}

	private static Real kindOf(ItemStack stack, Perk perk) {
		Real kind = kindOf(stack);
		return kind == Real.AB_UNLOCKED && perk != null && !perk.ability && !perk.core ? Real.OFF : kind;
	}

	private static int loreLevel(ItemStack st) {
		ItemLore lore = st.get(DataComponents.LORE);
		if (lore == null) return -1;
		for (Component line : lore.lines()) {
			Matcher m = LEVEL.matcher(line.getString());
			if (m.find()) return Integer.parseInt(m.group(1));
		}
		return -1;
	}

	/** Current real level of the perk in this slot, or -1 when it is unlocked but the level cannot be read. */
	private static int realLevel(Perk p, ItemStack st, Real k) {
		int lore = loreLevel(st);
		return switch (k) {
			case EMPTY, LOCKED, AB_LOCKED -> 0;
			case MAXED -> lore >= 0 ? lore : p.max;
			case UNLOCKED, OFF -> lore;
			case AB_UNLOCKED, AB_ACTIVE -> p.core ? lore : 1;
		};
	}

	// -------------------------------------------------------------------- plan

	private enum Kind { LEVEL, OFF, ACTIVE }

	private record Step(Perk perk, Kind kind, int target) {
		String key() {
			return perk.id + ":" + kind + ":" + target;
		}
	}

	private record TooltipBounds(int x, int y, int width, int height) {
		boolean overlaps(int left, int top, int right, int bottom) {
			return x < right && x + width > left && y < bottom && y + height > top;
		}
	}

	/** Orders the draft into buildable steps: tier 1 first, every perk next to one you already built. */
	private static List<Step> plan(HotmData d) {
		List<Perk> remaining = new ArrayList<>();
		for (Perk p : d.perks) if (d.level(p) > 0) remaining.add(p);
		remaining.sort((a, b) -> a.tier != b.tier ? Integer.compare(a.tier, b.tier) : Integer.compare(a.col, b.col));

		List<Step> steps = new ArrayList<>();
		Set<Integer> built = new HashSet<>();
		Perk core = d.core();
		int tokens = 0, coreLevel = 0;

		while (!remaining.isEmpty()) {
			Perk pick = null;
			for (Perk p : remaining) {
				if (p.tier == 1 || p.core || touches(d, p, built)) {
					pick = p;
					break;
				}
			}
			if (pick == null) pick = remaining.get(0); // should not happen; keep going anyway
			remaining.remove(pick);

			int need = pick.costs != null ? 0 : (pick.tpl > 0 ? d.level(pick) * pick.tpl : 1);
			if (core != null && !pick.core && tokens + need > d.baseTokens + Math.max(0, coreLevel - 5)
					&& remaining.remove(core)) {
				// out of tokens: raise the Core of the Mountain first
				steps.add(new Step(core, Kind.LEVEL, d.level(core)));
				coreLevel = d.level(core);
			}
			steps.add(new Step(pick, Kind.LEVEL, d.level(pick)));
			tokens += need;
			if (pick.core) coreLevel = d.level(pick);
			built.add(pick.id); // the Core bridges the tree too
			if (d.isOff(pick) && !pick.ability) steps.add(new Step(pick, Kind.OFF, 0));
			if (d.active == pick.id) steps.add(new Step(pick, Kind.ACTIVE, 0));
		}
		return steps;
	}

	static int planSize() {
		return plan(HotmData.INSTANCE).size();
	}

	private static boolean touches(HotmData d, Perk p, Set<Integer> built) {
		int[][] around = {{p.tier - 1, p.col}, {p.tier + 1, p.col}, {p.tier, p.col - 1}, {p.tier, p.col + 1}};
		for (int[] a : around) {
			Perk q = d.perkAt(a[0], a[1]);
			if (q != null && built.contains(q.id)) return true;
		}
		return false;
	}

	private static boolean satisfied(Step st, Real k, int level) {
		Perk p = st.perk();
		return switch (st.kind()) {
			case OFF -> k == Real.OFF;
			case ACTIVE -> k == Real.AB_ACTIVE;
			case LEVEL -> {
				if (k == Real.EMPTY || k == Real.LOCKED || k == Real.AB_LOCKED) yield false;
				if (p.ability || p.max == 1) yield st.target() <= 1 || level >= st.target();
				if (k == Real.MAXED) yield true;
				yield level >= 0 ? level >= st.target() : st.target() <= 1;
			}
		};
	}

	// ------------------------------------------------------------------- drawing

	static void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		AbstractContainerMenu menu = screen.getMenu();
		int rows = (menu.slots.size() - 36) / 9;
		int left = (screen.width - 176) / 2;
		int top = (screen.height - (114 + rows * 18)) / 2;

		if (!dumped) {
			dumped = true;
			for (int i = 0; i < Math.min(menu.slots.size(), rows * 9); i++) {
				ItemStack st = menu.getSlot(i).getItem();
				if (!st.isEmpty()) LOG.info("HOTM slot {} = {} x{} '{}'", i, st.getItem(), st.getCount(), st.getHoverName().getString());
			}
		}
		if (!enabled) {
			g.text(font, "[O] Show HOTM guide", left, top - 11, 0xFFAAAAAA, true);
			return;
		}
		if (rows < 2) return;

		HotmData d = HotmData.INSTANCE;
		int treeRows = rows - 1;

		int topTier = topTier(menu, treeRows);
		boolean assumed = false;
		if (topTier < 0) { // could not read it: assume the menu is scrolled to the bottom (tiers 1 to 5)
			topTier = treeRows;
			assumed = true;
		}
		int lowTier = topTier - treeRows + 1;

		List<Step> steps = plan(d);
		Step next = null;
		int nextIndex = 0;
		boolean nextVisible = false;
		int nextSlot = -1;
		int nextLevelNow = 0;
		if (manualIndex >= 0 && manualIndex < steps.size()) {
			next = steps.get(manualIndex);
			nextIndex = manualIndex;
			Perk p = next.perk();
			nextVisible = p.tier >= lowTier && p.tier <= topTier;
			if (nextVisible) {
				nextSlot = (topTier - p.tier) * 9 + (p.col - 1);
				ItemStack stack = menu.getSlot(nextSlot).getItem();
				nextLevelNow = Math.max(0, realLevel(p, stack, kindOf(stack, p)));
			}
		} else {
			for (int i = 0; i < steps.size(); i++) {
				Step st = steps.get(i);
				if (done.contains(st.key())) continue;
				Perk p = st.perk();
				boolean visible = p.tier >= lowTier && p.tier <= topTier;
				if (visible) {
					int slotIndex = (topTier - p.tier) * 9 + (p.col - 1);
					ItemStack stack = menu.getSlot(slotIndex).getItem();
					Real k = kindOf(stack, p);
					int lvl = realLevel(p, stack, k);
					if (satisfied(st, k, lvl)) {
						done.add(st.key());
						continue;
					}
					nextSlot = slotIndex;
					nextLevelNow = Math.max(0, lvl);
				}
				next = st;
				nextIndex = i;
				nextVisible = visible;
				break;
			}
		}
		boolean pulse = (System.currentTimeMillis() / 350) % 2 == 0;
		TooltipBounds tooltip = tooltipBounds(screen, font, mouseX, mouseY);

		// ---- per-slot overlay
		int mismatches = 0;
		Perk hovered = null;
		boolean hoveredMismatch = false;
		for (int r = 0; r < treeRows; r++) {
			int tier = topTier - r;
			for (int c = 1; c < 9; c++) {
				int idx = r * 9 + c;
				var slot = menu.getSlot(idx);
				int x = left + slot.x, y = top + slot.y;
				ItemStack stack = slot.getItem();
				Perk p = d.perkAt(tier, c + 1);
				Real k = kindOf(stack, p);

				if (p == null) {
					if (tooltip != null && tooltip.overlaps(x - 2, y - 2, x + 20, y + 18)) continue;
					if (k == Real.UNLOCKED || k == Real.MAXED || k == Real.OFF || k == Real.AB_UNLOCKED || k == Real.AB_ACTIVE) {
						g.fill(x, y, x + 16, y + 16, 0x55FF2020); // unlocked in the real tree but not part of the draft
						g.text(font, "X", x + 5, y + 4, 0xFFFFFFFF, true);
					}
					continue;
				}
				if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16) hovered = p;
				if (tooltip != null && tooltip.overlaps(x - 2, y - 2, x + 20, y + 18)) continue;

				int target = d.level(p);
				if (k == Real.EMPTY) { // the real menu has no perk in this spot
					g.fill(x, y, x + 16, y + 16, 0x66A020FF);
					g.text(font, "?", x + 6, y + 4, 0xFFFFFFFF, true);
					mismatches++;
					continue;
				}
				int lvl = realLevel(p, stack, k);

				if (target == 0) {
					if (k == Real.UNLOCKED || k == Real.MAXED || k == Real.OFF) {
						g.fill(x, y, x + 16, y + 16, 0x44FF2020); // unlocked but the draft wants it empty
						if (hovered == p) hoveredMismatch = true;
					}
					continue;
				}

				Icons.draw(g, draftKind(d, p), x + 7, y - 1, 12); // small icon of the target state, top-right

				boolean levelOk = satisfied(new Step(p, Kind.LEVEL, target), k, lvl);
				boolean offOk = d.isOff(p) ? k == Real.OFF : (k != Real.OFF || p.ability);
				boolean activeOk = d.active != p.id || k == Real.AB_ACTIVE;
				if (levelOk && offOk && activeOk) {
					g.fill(x, y + 13, x + 4, y + 16, 0xFF55FF55); // done
					continue;
				}
				mismatches++;
				if (hovered == p) hoveredMismatch = true;
				if (lvl > target && !p.ability && p.max > 1) {
					g.fill(x, y, x + 16, y + 16, 0x55FF2020); // over-levelled: cannot be undone
				}
				box(g, x - 1, y - 1, 18, 18, 1, 0xAAFFAA00);
				String label;
				int color = 0xFFFFFF55;
				if (!levelOk && p.max > 1) {
					label = (lvl >= 0 ? lvl : "?") + ">" + target;
					if (font.width(label) > 17) label = ">" + target;
				} else if (!offOk) {
					label = "RMB";
					color = 0xFFFF9955;
				} else if (!activeOk) {
					label = "ACT";
					color = 0xFF55FF55;
				} else {
					label = "+";
				}
				g.text(font, label, x + 17 - font.width(label), y + 9, color, true);
			}
		}

		// ---- next step: pulsing frame (or point at the scroll arrows)
		if (next != null && nextVisible && pulse) {
			int x = left + menu.getSlot(nextSlot).x, y = top + menu.getSlot(nextSlot).y;
			if (tooltip == null || !tooltip.overlaps(x - 2, y - 2, x + 18, y + 18)) {
				box(g, x - 2, y - 2, 20, 20, 2, 0xFFFFFF55);
			}
		}
		if (next != null && !nextVisible) {
			var slot = menu.getSlot((rows - 1) * 9 + 8);
			if (pulse && slot.getItem().is(Items.ARROW)) {
				int x = left + slot.x, y = top + slot.y;
				if (tooltip == null || !tooltip.overlaps(x - 2, y - 2, x + 18, y + 18)) {
					box(g, x - 2, y - 2, 20, 20, 2, 0xFFFFFF55);
				}
			}
		}

		if (assumed) {
			g.text(font, "HOTM guide: could not read tiers, assuming 1-" + treeRows, left, top - 11, 0xFFFF9955, true);
		}
		drawPanel(g, font, screen, left, top, d, steps.size(), nextIndex, next, nextVisible, nextLevelNow,
				topTier, hovered, hoveredMismatch, mismatches);
	}

	private static TooltipBounds tooltipBounds(AbstractContainerScreen<?> screen, Font font, int mouseX, int mouseY) {
		AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) screen;
		var slot = accessor.skysurveyor$getHoveredSlot();
		if (slot == null || !slot.hasItem()) return null;

		ItemStack stack = slot.getItem();
		List<ClientTooltipComponent> components = new ArrayList<>();
		for (Component line : accessor.skysurveyor$getTooltipFromContainerItem(stack)) {
			components.add(ClientTooltipComponent.create(line.getVisualOrderText()));
		}
		stack.getTooltipImage().ifPresent(image -> components.add(ClientTooltipComponent.create(image)));
		if (components.isEmpty()) return null;

		int tooltipWidth = 0, tooltipHeight = 0;
		for (ClientTooltipComponent component : components) {
			tooltipWidth = Math.max(tooltipWidth, component.getWidth(font));
			tooltipHeight += component.getHeight(font);
		}
		tooltipWidth += 8;
		tooltipHeight += 8 + (components.size() > 1 ? 2 : 0);
		Vector2ic position = DefaultTooltipPositioner.INSTANCE.positionTooltip(
				screen.width, screen.height, mouseX, mouseY, tooltipWidth, tooltipHeight);
		return new TooltipBounds(position.x() - 2, position.y() - 2, tooltipWidth + 4, tooltipHeight + 4);
	}

	private static Icons.Kind draftKind(HotmData d, Perk p) {
		int l = d.level(p);
		if (p.core) return Icons.Kind.REDSTONE_BLOCK;
		if (p.ability) return d.active == p.id ? Icons.Kind.EMERALD_BLOCK : Icons.Kind.REDSTONE_BLOCK;
		if (d.isOff(p)) return Icons.Kind.REDSTONE;
		if (l < 1) return Icons.Kind.COAL;
		return l >= p.max ? Icons.Kind.DIAMOND : Icons.Kind.EMERALD;
	}

	private static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int t, int color) {
		g.fill(x, y, x + w, y + t, color);
		g.fill(x, y + h - t, x + w, y + h, color);
		g.fill(x, y, x + t, y + h, color);
		g.fill(x + w - t, y, x + w, y + h, color);
	}

	private static int para(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color, int w) {
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String t = line.length() == 0 ? word : line + " " + word;
			if (font.width(t) > w && line.length() > 0) {
				g.text(font, line.toString(), x, y, color, false);
				y += font.lineHeight + 1;
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(t);
			}
		}
		if (line.length() > 0) {
			g.text(font, line.toString(), x, y, color, false);
			y += font.lineHeight + 1;
		}
		return y;
	}

	private static int lineCount(Font font, String text, int width) {
		int lines = 0;
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			if (font.width(word) > width) word = font.plainSubstrByWidth(word, width);
			String candidate = line.length() == 0 ? word : line + " " + word;
			if (font.width(candidate) > width && line.length() > 0) {
				lines++;
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(candidate);
			}
		}
		return lines + (line.length() == 0 ? 0 : 1);
	}

	private static String costText(HotmData d, Perk p, int levelNow) {
		int nextLevel = Math.max(0, levelNow) + 1;
		Cost c = d.cost(p, nextLevel);
		int tk = d.tokensNeeded(p, Math.max(0, levelNow));
		StringBuilder sb = new StringBuilder();
		if (tk > 0) sb.append(tk).append(tk > 1 ? " tokens" : " token");
		if (c.amount() > 0) {
			if (sb.length() > 0) sb.append(" + ");
			String kind = c.kind() == 'm' ? "Mithril" : c.kind() == 'g' ? "Gemstone" : "Glacite";
			sb.append(String.format(Locale.ROOT, "%,d", c.amount())).append(' ').append(kind).append(" powder");
		}
		return sb.length() == 0 ? "Free" : sb.toString();
	}

	private static void drawPanel(GuiGraphicsExtractor g, Font font, Screen screen, int left, int top, HotmData d,
								  int total, int nextIndex, Step next, boolean nextVisible, int levelNow,
								  int topTier, Perk hovered, boolean hoveredMismatch, int mismatches) {
		int w = Math.max(1, Math.min(150, screen.width - 8));
		int x = left + 176 + 6;
		if (x + w > screen.width - 2) x = Math.max(2, left - w - 6);
		x = Math.max(2, Math.min(screen.width - w - 2, x));
		int tw = w - 12;
		int bodyLines = 0;
		if (total == 0) {
			bodyLines = lineCount(font, "Your draft is empty. Build a tree with H first.", tw);
		} else if (next == null) {
			bodyLines = lineCount(font, "Done! Your real tree matches your draft.", tw);
		} else {
			Perk p = next.perk();
			bodyLines += lineCount(font, "Step " + (nextIndex + 1) + " of " + total, tw);
			bodyLines += lineCount(font, p.name, tw);
			bodyLines += lineCount(font, "Tier " + p.tier + ", column " + (p.col - 1), tw);
			switch (next.kind()) {
				case LEVEL -> {
					String what = (p.ability || p.max == 1) ? "Unlock it." : "Upgrade to level " + next.target() + " (now " + levelNow + ").";
					bodyLines += lineCount(font, what, tw);
					bodyLines += lineCount(font, "Cost: " + costText(d, p, levelNow), tw);
				}
				case OFF -> bodyLines += lineCount(font, "Right-click it to switch it off.", tw);
				case ACTIVE -> bodyLines += lineCount(font, "Click it to make it your active ability.", tw);
			}
			if (!nextVisible) {
				String dir = p.tier > topTier ? "up" : "down";
				bodyLines += lineCount(font, "Scroll " + dir + " to tier " + p.tier + " (the arrow is highlighted).", tw);
			}
			if (mismatches > 0) bodyLines += lineCount(font, mismatches + " visible perks differ from the draft.", tw);
			if (hovered != null && hoveredMismatch) {
				bodyLines += lineCount(font, "Draft: " + hovered.name + " to level " + d.level(hovered), tw);
			}
			bodyLines += lineCount(font, "Yellow frame = to do, green dot = done, purple ? = no perk in that slot, red = extra or too high.", tw);
		}
		int extraSpacing = total == 0 || next == null ? 0 : 18;
		int desiredHeight = Math.max(175, 60 + bodyLines * (font.lineHeight + 1) + extraSpacing);
		int h = Math.min(desiredHeight, Math.max(1, screen.height - 12));
		int panelTop = Math.max(2, Math.min(top, screen.height - h - 2));
		HotmStyle.panel(g, x, panelTop, w, h);
		g.enableScissor(x + 2, panelTop + 2, x + w - 2, panelTop + h - 2);
		int tx = x + 6, y = panelTop + 6;

		g.text(font, "HOTM guide", tx, y, 0xFFFFFF55, true);
		g.text(font, "[O] hide", x + w - 6 - font.width("[O] hide"), y, 0xFF888888, false);
		y += font.lineHeight + 3;

		int controlY = panelTop + h - 14;
		previousW = 28;
		previousX = x + 6;
		previousY = controlY;
		previousH = 10;
		g.fill(previousX, previousY, previousX + previousW, previousY + previousH, 0xFF4A4A56);
		g.text(font, "< Prev", previousX + 3, previousY + 1, 0xFFFFFFFF, false);

		nextW = 28;
		nextX = previousX + previousW + 4;
		nextY = controlY;
		nextH = 10;
		g.fill(nextX, nextY, nextX + nextW, nextY + nextH, 0xFF4A4A56);
		g.text(font, "Next >", nextX + 2, nextY + 1, 0xFFFFFFFF, false);

		captureW = 76;
		captureX = nextX + nextW + 4;
		captureY = controlY;
		captureH = 10;
		g.fill(captureX, captureY, captureX + captureW, captureY + captureH, 0xFF365A36);
		g.text(font, "Capture actual", captureX + 4, captureY + 1, 0xFFFFFFFF, false);

		if (total == 0) {
			para(g, font, "Your draft is empty. Build a tree with H first.", tx, y, 0xFFAAAAAA, tw);
			g.disableScissor();
			return;
		}
		int pct = total == 0 ? 100 : (int) Math.round(100.0 * nextIndex / total);
		if (next == null) {
			para(g, font, "Done! Your real tree matches your draft.", tx, y, 0xFF55FF55, tw);
			g.disableScissor();
			return;
		}
		g.fill(tx, y, tx + tw, y + 4, 0xFF333333);
		g.fill(tx, y, tx + tw * pct / 100, y + 4, 0xFF55FF55);
		y += 8;
		y = para(g, font, "Step " + (nextIndex + 1) + " of " + total, tx, y, 0xFFAAAAAA, tw);

		Perk p = next.perk();
		y = para(g, font, p.name, tx, y, 0xFFFFFFFF, tw);
		y = para(g, font, "Tier " + p.tier + ", column " + (p.col - 1), tx, y, 0xFF888888, tw);
		y += 2;
		switch (next.kind()) {
			case LEVEL -> {
				String what = (p.ability || p.max == 1) ? "Unlock it." : "Upgrade to level " + next.target() + " (now " + levelNow + ").";
				y = para(g, font, what, tx, y, 0xFFFFFF55, tw);
				y = para(g, font, "Cost: " + costText(d, p, levelNow), tx, y, 0xFFDDDDDD, tw);
			}
			case OFF -> y = para(g, font, "Right-click it to switch it off.", tx, y, 0xFFFF9955, tw);
			case ACTIVE -> y = para(g, font, "Click it to make it your active ability.", tx, y, 0xFF55FF55, tw);
		}
		if (!nextVisible) {
			String dir = p.tier > topTier ? "up" : "down";
			y = para(g, font, "Scroll " + dir + " to tier " + p.tier + " (the arrow is highlighted).", tx, y + 2, 0xFFFF9955, tw);
		}
		if (mismatches > 0) {
			y = para(g, font, mismatches + " visible perks differ from the draft.", tx, y + 3, 0xFF999999, tw);
		}
		if (hovered != null && hoveredMismatch) {
			y = para(g, font, "Draft: " + hovered.name + " to level " + d.level(hovered), tx, y + 3, 0xFFB8E6B8, tw);
		}
		para(g, font, "Yellow frame = to do, green dot = done, purple ? = no perk in that slot, red = extra or too high.", tx, y + 5, 0xFF777777, tw);
		g.disableScissor();
	}
}
