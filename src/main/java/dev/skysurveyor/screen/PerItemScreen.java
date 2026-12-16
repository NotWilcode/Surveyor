package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.base.BaseUIComponent;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.ItemComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import io.wispforest.owo.ui.util.UISounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.data.ShaftNames;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalRun;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.MiningEntry;
import dev.skysurveyor.journal.StatsRange;
import dev.skysurveyor.money.CoinBreakdown;
import dev.skysurveyor.money.Coins;
import dev.skysurveyor.money.ItemPanel;
import dev.skysurveyor.money.ItemRules;
import dev.skysurveyor.money.ItemRules.Rule;
import dev.skysurveyor.money.ItemRules.Sell;
import dev.skysurveyor.money.MoneyStats;
import dev.skysurveyor.money.PriceRules;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.settings.MoneySettings;

import static dev.skysurveyor.screen.ScreenParts.label;

// per item prices + counting (design 0.31 s5). portal panels look, saves on every click
public final class PerItemScreen extends BaseOwoScreen<FlowLayout> implements ModScreen {
	private static final Identifier RESET_ICON = Identifier.fromNamespaceAndPath("skysurveyor", "textures/gui/reset_icon.png");
	// display choices, the portal panels sizes
	private static final int PAD = 4;
	private static final int INNER_PAD = 6;
	private static final int ROW = 16;
	private static final int PART_GAP = 3;
	private static final int FOLD = 9;
	// item icons line up under a parts name
	private static final int INDENT = 12;
	private static final int ICON_GAP = 3;
	private static final int CHIP_HEIGHT = 12;
	private static final int CHIP_PAD = 8;
	private static final int RESET = 12;
	private static final int RESET_GAP = 3;
	private static final int NAME_MIN = 90;
	private static final int NAME_MAX = 150;
	private static final List<Sell> SELLS = List.of(Sell.INSTA_SELL, Sell.SELL_OFFER, Sell.NPC, Sell.BEST);
	private static final List<String> CHIPS = List.of("Insta", "Offer", "NPC", "Best");

	private final Screen parent;
	private final ItemIcons icons = new ItemIcons();
	// all folded at open
	private final Set<Part> open = EnumSet.noneOf(Part.class);
	private FlowLayout content;
	private KeptScroll scroll;
	private LabelComponent total;
	private ButtonComponent resetAll;
	private int chipWidth;
	private int nameWidth;
	private int inner;
	private List<ItemPanel.Row> rows = List.of();
	// kept while open, a switched off row stays put
	private List<String> order = List.of();
	// at open, the diff shows what ur picks did. null = no prices yet
	private Double before;
	// null = none or no prices
	private Double allTime;
	private MoneySettings seen;
	private int seenChanges = -1;
	private int seenEntries = -1;

	public PerItemScreen(Screen parent) {
		super(Component.literal("Per item"));
		this.parent = parent;
	}

	@Override
	protected OwoUIAdapter<FlowLayout> createAdapter() {
		return OwoUIAdapter.create(this, UIContainers::horizontalFlow);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void build(FlowLayout root) {
		root.surface(Surface.VANILLA_TRANSLUCENT);
		root.padding(Insets.of(PAD));
		root.gap(PAD);
		chipWidth = 0;
		for (String chip : CHIPS) chipWidth = Math.max(chipWidth, font.width(chip) + CHIP_PAD);
		load(false);
		int longest = 0;
		for (ItemPanel.Row row : rows) {
			longest = Math.max(longest, font.width(row.name()) + (row.folds() ? 0 : ItemSprite.SIZE + ICON_GAP) + countWidth(row));
			for (ItemPanel.Item item : row.items()) longest = Math.max(longest, INDENT - FOLD - ICON_GAP + ItemSprite.SIZE + ICON_GAP + font.width(item.name()));
		}
		int room = width - 2 * PAD - 2 * INNER_PAD - KeptScroll.GUTTER - FOLD - ICON_GAP - cluster();
		nameWidth = Math.min(room, Math.clamp(longest, NAME_MIN, NAME_MAX));
		inner = FOLD + ICON_GAP + nameWidth + cluster();
		int panelWidth = inner + KeptScroll.GUTTER + 2 * INNER_PAD;
		root.child(UIContainers.horizontalFlow(Sizing.fixed(Math.max(1, width - panelWidth - 3 * PAD)), Sizing.fill(100)));

		FlowLayout panel = UIContainers.verticalFlow(Sizing.fixed(panelWidth), Sizing.fill(100));
		panel.surface(ScreenParts.PANEL);
		panel.padding(Insets.of(INNER_PAD));
		panel.gap(4);
		FlowLayout head = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		head.verticalAlignment(VerticalAlignment.CENTER);
		head.child(label("§fPer item"));
		head.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		head.child(ScreenParts.closeX("§7x", Insets.horizontal(3), "close per item panel", this::onClose));
		panel.child(head);

		FlowLayout all = UIContainers.horizontalFlow(Sizing.fixed(inner), Sizing.content());
		all.verticalAlignment(VerticalAlignment.CENTER);
		all.child(label("§7All time"));
		all.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		total = label("");
		all.child(total);
		panel.child(all);
		FlowLayout line = UIContainers.horizontalFlow(Sizing.fixed(inner), Sizing.fixed(1));
		line.surface(Surface.flat(0x1CFFFFFF));
		line.margins(Insets.vertical(1));
		panel.child(line);

		content = UIContainers.verticalFlow(Sizing.fixed(inner), Sizing.content());
		scroll = new KeptScroll(Sizing.fixed(inner + KeptScroll.GUTTER), Sizing.expand(), content);
		panel.child(scroll);

		FlowLayout bottom = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		bottom.gap(4);
		int half = (panelWidth - 2 * INNER_PAD - 4) / 2;
		resetAll = PackButton.button(Component.literal("Reset all"), b -> change(r -> ItemRules.NONE));
		resetAll.horizontalSizing(Sizing.fixed(half));
		resetAll.verticalSizing(Sizing.fixed(16));
		ButtonComponent done = PackButton.button(Component.literal("Done"), b -> onClose());
		done.horizontalSizing(Sizing.fixed(half));
		done.verticalSizing(Sizing.fixed(16));
		bottom.child(resetAll);
		bottom.child(done);
		panel.child(bottom);
		root.child(panel);
		fill();
	}

	// chips + reset + switch
	private int cluster() {
		int chips = SELLS.size() * chipWidth - (SELLS.size() - 1) + 2 * RESET_GAP;
		return chips + RESET + RESET_GAP + Switch.TRACK_WIDTH;
	}

	private int countWidth(ItemPanel.Row row) {
		return row.folds() && !row.items().isEmpty() ? font.width(" " + row.items().size()) : 0;
	}

	@Override
	public void tick() {
		super.tick();
		// prices, a hand edit or a new shaft
		MoneySettings now = Surveyor.SETTINGS.get().money();
		boolean picks = !now.equals(seen);
		if (picks || Surveyor.MONEY.changes() != seenChanges || Surveyor.JOURNAL.entryCount() != seenEntries) {
			// new prices or a shaft arent ur picks, no diff from those
			load(!picks);
			fill();
		}
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	// same breakdown as the stats tab's all time, so the numbers match
	private void load(boolean rebase) {
		seen = Surveyor.SETTINGS.get().money();
		seenChanges = Surveyor.MONEY.changes();
		JournalRun journal = Surveyor.JOURNAL;
		seenEntries = journal.entryCount();
		List<JournalEntry> entries = journal.entries();
		List<SessionSummary> sessions = JournalStats.sessions(entries, journal.mining(0), journal.breaks(),
				Surveyor.SETTINGS.get().journal().tracking().breakMillis());
		List<MiningEntry> mining = StatsRange.flat(sessions, SessionSummary::mining);
		MoneyStats money = entries.isEmpty() && mining.isEmpty() ? null
				: Surveyor.MONEY.sessionMoney().breakdown(sessions, entries, mining);
		// ids + patterns only, no prices needed
		PriceRules keys = new PriceRules(id -> null, seen, Surveyor.MONEY.ids(), TextPatterns.defaults());
		rows = ItemPanel.rows(money, keys::ruleKey, order);
		if (order.isEmpty()) order = ItemPanel.order(rows);
		else {
			List<String> more = new ArrayList<>(order);
			for (String key : ItemPanel.order(rows)) if (!more.contains(key)) more.add(key);
			order = more;
		}
		allTime = money == null ? null : money.total();
		if (rebase || before == null) before = allTime;
	}

	private String totalText(Double now) {
		if (now == null) return TableColumns.NONE;
		String text = CoinBreakdown.coins(now);
		if (before == null) return text;
		double diff = now - before;
		return Math.abs(diff) < 0.5 ? text : text + " §7" + Coins.signed(diff);
	}

	private void fill() {
		if (content == null) return;
		total.text(Component.literal(totalText(allTime)));
		double offset = scroll.offset();
		content.clearChildren();
		ItemRules rules = seen.rules();
		boolean ironman = seen.isIronman();
		Sell base = Sell.of(seen.sellPrice());
		boolean first = true;
		for (ItemPanel.Row row : rows) {
			Rule own = rules.get(row.key());
			FlowLayout part = row(row.key(), own, own.sell() != null ? own.sell() : base, own.count() == null || own.count(), ironman);
			if (!first) part.margins(Insets.top(PART_GAP));
			first = false;
			fillLeft((FlowLayout) part.children().getFirst(), row, own.count() == null || own.count());
			content.child(part);
			if (!row.folds() || !open.contains(row.part())) continue;
			for (ItemPanel.Item item : row.items()) {
				Rule mine = rules.get(item.key());
				Sell follows = rules.sell(row.part(), item.key());
				boolean on = rules.counts(row.part(), item.key());
				FlowLayout itemRow = row(item.key(), mine, follows != null ? follows : base, on, ironman);
				fillItem((FlowLayout) itemRow.children().getFirst(), row.part(), item, on);
				content.child(itemRow);
			}
		}
		resetAll.active(!rules.isEmpty());
		scroll.offset(offset);
	}

	// name area first, then chips, reset, switch
	private FlowLayout row(String key, Rule own, Sell shown, boolean on, boolean ironman) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fixed(inner), Sizing.fixed(ROW));
		row.verticalAlignment(VerticalAlignment.CENTER);
		FlowLayout left = UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(ROW));
		left.verticalAlignment(VerticalAlignment.CENTER);
		row.child(left);
		if (!ironman) {
			int picked = own.sell() == null ? -1 : SELLS.indexOf(own.sell());
			int followed = own.sell() == null ? SELLS.indexOf(shown) : -1;
			SellChips chips = new SellChips(picked, followed, on, i -> change(r -> r.withSell(key, SELLS.get(i))));
			chips.margins(Insets.horizontal(RESET_GAP));
			row.child(chips);
		}
		FlowLayout slot = UIContainers.horizontalFlow(Sizing.fixed(RESET), Sizing.fixed(RESET));
		slot.margins(Insets.right(RESET_GAP));
		if (!own.follows()) {
			IconButton reset = new IconButton(Component.empty(), RESET_ICON, 8, 8, b -> change(r -> r.with(key, Rule.FOLLOW)));
			reset.horizontalSizing(Sizing.fixed(RESET));
			reset.verticalSizing(Sizing.fixed(RESET));
			reset.tooltip(Component.literal("Reset"));
			slot.child(reset);
		}
		row.child(slot);
		// back to following when it matches, so on, off, on leaves no rule
		boolean follows = own.count() == null ? on : !on;
		row.child(new Switch(on, false, value -> change(r -> r.withCount(key, value == follows ? null : value))));
		return row;
	}

	// fold arrow, icon (one item parts), name + item count
	private void fillLeft(FlowLayout left, ItemPanel.Row row, boolean on) {
		List<String> tip = new ArrayList<>(List.of("§f" + row.name(), allTime(row.coins(), on)));
		if (!row.folds()) row.drops().forEach((item, count) -> tip.add(dropLine(row.part(), item, count, row.drops().size() == 1 && item.equals(row.name()))));
		boolean folds = row.folds() && !row.items().isEmpty();
		FlowLayout hit = folds ? new HoverFlow(Sizing.fixed(FOLD + ICON_GAP + nameWidth), Sizing.fixed(ROW), HoverFlow.ROW)
				: UIContainers.horizontalFlow(Sizing.fixed(FOLD + ICON_GAP + nameWidth), Sizing.fixed(ROW));
		hit.verticalAlignment(VerticalAlignment.CENTER);
		boolean opened = open.contains(row.part());
		LabelComponent arrow = label(folds ? "§7" + (opened ? "▼" : "▶") : "");
		arrow.horizontalSizing(Sizing.fixed(FOLD));
		arrow.margins(Insets.left(1));
		hit.child(arrow);
		int nameRoom = nameWidth;
		if (row.icon() != null) {
			hit.child(icon(row.icon(), Insets.of(0, 0, ICON_GAP - 1, ICON_GAP)));
			nameRoom -= ItemSprite.SIZE + ICON_GAP;
		} else {
			hit.child(UIContainers.horizontalFlow(Sizing.fixed(ICON_GAP - 1), Sizing.fixed(1)));
		}
		String count = countWidth(row) > 0 ? " §8" + row.items().size() : "";
		String name = ScreenParts.clip(font, row.name(), nameRoom - countWidth(row));
		hit.child(label((on ? "§f" : "§8") + name + count));
		if (folds) {
			ScreenParts.clickable(hit, "fold " + row.name(), () -> {
				if (!open.remove(row.part())) open.add(row.part());
				fill();
			});
		}
		ScreenParts.tip(hit, tip);
		left.child(hit);
	}

	private void fillItem(FlowLayout left, Part part, ItemPanel.Item item, boolean on) {
		FlowLayout hit = UIContainers.horizontalFlow(Sizing.fixed(FOLD + ICON_GAP + nameWidth), Sizing.fixed(ROW));
		hit.verticalAlignment(VerticalAlignment.CENTER);
		hit.child(UIContainers.horizontalFlow(Sizing.fixed(INDENT), Sizing.fixed(1)));
		hit.child(icon(item.icon(), Insets.right(ICON_GAP)));
		int nameRoom = FOLD + ICON_GAP + nameWidth - INDENT - ItemSprite.SIZE - ICON_GAP;
		String color = "§" + ShaftNames.defaults().minedColor(item.name());
		hit.child(label((on ? color : "§8") + ScreenParts.clip(font, item.name(), nameRoom)));
		List<String> tip = new ArrayList<>(List.of(color + item.name(), allTime(item.coins(), item.counted())));
		// "Dropped" only when the name says what it is, gems show their tier
		boolean one = item.drops().size() == 1 && item.drops().containsKey(item.name());
		item.drops().forEach((name, count) -> tip.add(dropLine(part, name, count, one)));
		ScreenParts.tip(hit, tip);
		left.child(hit);
	}

	private String allTime(Double coins, boolean counted) {
		if (!counted) return "§7All time §8not counted";
		return "§7All time " + (coins == null ? CoinBreakdown.noPrice(seen.isIronman()) : CoinBreakdown.coins(coins));
	}

	private static String dropLine(Part part, String item, double count, boolean one) {
		String n = CoinBreakdown.count(part, item, count);
		return one ? "§7Dropped §f" + n : "§7" + item + " §f" + n;
	}

	// title screen cant make item stacks, an empty slot then
	private UIComponent icon(String name, Insets margins) {
		UIComponent icon;
		if (minecraft.level == null) icon = UIContainers.horizontalFlow(Sizing.fixed(ItemSprite.SIZE), Sizing.fixed(ItemSprite.SIZE));
		else {
			ItemComponent item = UIComponents.item(icons.stack(name));
			item.setTooltipFromStack(false);
			icon = item;
		}
		icon.margins(margins);
		return icon;
	}

	static String chip(Sell sell) {
		return CHIPS.get(SELLS.indexOf(sell));
	}

	private void change(UnaryOperator<ItemRules> edit) {
		Surveyor.SETTINGS.change(s -> s.withMoney(s.money().withItemRules(edit.apply(s.money().rules()))));
		load(false);
		fill();
	}

	// 4 joined chips. own pick yellow, followed white, off grey
	private final class SellChips extends BaseUIComponent {
		private static final int FILL = 0x12FFFFFF;
		private static final int FILL_HOVER = 0x26FFFFFF;
		private static final int EDGE = 0x22FFFFFF;
		private static final int EDGE_FOLLOWED = 0x70FFFFFF;
		private static final int EDGE_PICKED = 0xFFFFFF55;
		private static final int EDGE_OFF = 0xFF555555;
		private static final List<String> TIPS = List.of("Insta-sell", "Sell offer", "NPC", "Insta-sell or NPC");

		private final int picked;
		private final int followed;
		private final boolean on;
		private final Consumer<Integer> pick;
		private int tipFor = -1;

		SellChips(int picked, int followed, boolean on, Consumer<Integer> pick) {
			this.picked = picked;
			this.followed = followed;
			this.on = on;
			this.pick = pick;
			cursorStyle(CursorStyle.HAND);
			horizontalSizing(Sizing.fixed(SELLS.size() * chipWidth - (SELLS.size() - 1)));
			verticalSizing(Sizing.fixed(CHIP_HEIGHT));
		}

		private int at(double relX) {
			return Math.clamp((int) (relX / (chipWidth - 1)), 0, SELLS.size() - 1);
		}

		@Override
		public boolean onMouseDown(MouseButtonEvent click, boolean doubled) {
			if (click.button() != 0) return super.onMouseDown(click, doubled);
			int i = at(click.x());
			UISounds.playButtonSound();
			pick.accept(i);
			super.onMouseDown(click, doubled);
			return true;
		}

		@Override
		public void draw(OwoUIGraphics graphics, int mouseX, int mouseY, float partialTicks, float delta) {
			Font font = Minecraft.getInstance().font;
			int hover = hovered ? at(mouseX - x) : -1;
			if (hover != tipFor) {
				tipFor = hover;
				tooltip = hover < 0 ? null : ScreenParts.tips(List.of(Component.literal(TIPS.get(hover))));
			}
			for (int i = 0; i < SELLS.size(); i++) {
				int cx = x + i * (chipWidth - 1);
				graphics.fill(cx + 1, y + 1, cx + chipWidth - 1, y + height - 1, i == hover ? FILL_HOVER : FILL);
				outline(graphics, cx, EDGE);
			}
			// marked edge drawn last, over its neighbours
			int mark = picked >= 0 ? picked : followed;
			if (mark >= 0) outline(graphics, x + mark * (chipWidth - 1), !on ? EDGE_OFF : picked >= 0 ? EDGE_PICKED : EDGE_FOLLOWED);
			for (int i = 0; i < SELLS.size(); i++) {
				int cx = x + i * (chipWidth - 1);
				String text = CHIPS.get(i);
				int color = !on ? (i == mark ? 0xFF777777 : 0xFF555555) : i == picked ? 0xFFFFFF55 : i == followed ? 0xFFFFFFFF : 0xFFAAAAAA;
				graphics.text(font, text, cx + (chipWidth - font.width(text) + 1) / 2, y + (height - 8) / 2, color, true);
			}
		}

		private void outline(OwoUIGraphics graphics, int cx, int color) {
			graphics.fill(cx, y, cx + chipWidth, y + 1, color);
			graphics.fill(cx, y + height - 1, cx + chipWidth, y + height, color);
			graphics.fill(cx, y + 1, cx + 1, y + height - 1, color);
			graphics.fill(cx + chipWidth - 1, y + 1, cx + chipWidth, y + height - 1, color);
		}
	}
}
