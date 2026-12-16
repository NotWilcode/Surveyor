package dev.skysurveyor.screen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.hud.HudData;
import dev.skysurveyor.hud.HudValue;
import dev.skysurveyor.hud.QuickValues;
import dev.skysurveyor.money.PriceBook;
import dev.skysurveyor.quick.QuickCalc;
import dev.skysurveyor.quick.QuickCalc.Answer;

import static dev.skysurveyor.screen.ScreenParts.label;

// reads the hud's numbers + prices, types nothing into the game. clipboard on click only
public final class QuickCalcScreen extends BaseOwoScreen<FlowLayout> implements ModScreen {
	// display choices
	private static final int CALC_WIDTH = 230;
	private static final int LIST_WIDTH = 150;
	private static final int MAX_HEIGHT = 230;
	private static final int FIELD = 16;
	private static final int KEPT = 5;
	private static final int TIP_WIDTH = 200;
	private static final int COPIED_TICKS = 40;
	private static final int NOW_TICKS = 10;
	private static final int KEY_HEIGHT = 14;
	private static final int KEY_GAP = 2;
	// ops typed as the parser reads them, shown as on a real calculator
	private static final String[][] KEYS = {{"C", "(", ")", "Del", "÷"}, {"7", "8", "9", "k", "×"}, {"4", "5", "6", "m", "-"},
			{"1", "2", "3", "b", "+"}, {"0", "", ".", "=", ""}};

	// this game session only, never saved
	private static final Deque<String> HISTORY = new ArrayDeque<>();

	private FlowLayout root;
	private TextBoxComponent input;
	private TextBoxComponent search;
	private FlowLayout body;
	private FlowLayout answerPart;
	private FlowLayout listPart;
	private FlowLayout listContent;
	private FlowLayout pad;
	private String afterEquals;
	private ButtonComponent valuesButton;
	private boolean narrow;
	private int listInner;
	private boolean showList;
	private boolean focusInput = true;

	private QuickCalc calc;
	private PriceBook calcBook;
	// what the answer was worked out from
	private QuickCalc answerCalc;
	private HudData answerData;
	private String answerTyped;
	// bumps on keep(), the kept list shows
	private int keptCount;
	private int shownKept;
	private String shownFor;
	private String shownSearch;
	private Answer answer;
	private int walk = -1;
	private int copied;
	private int ticks;
	private final Map<UIComponent, List<FormattedCharSequence>> tips = new IdentityHashMap<>();
	private final Map<LabelComponent, HudValue> nowLabels = new IdentityHashMap<>();

	public QuickCalcScreen() {
		super(Component.literal("Quick calculator"));
	}

	@Override
	protected OwoUIAdapter<FlowLayout> createAdapter() {
		return OwoUIAdapter.create(this, UIContainers::verticalFlow);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void build(FlowLayout root) {
		this.root = root;
		root.horizontalAlignment(HorizontalAlignment.CENTER);
		root.verticalAlignment(VerticalAlignment.CENTER);
		Surveyor.MONEY.refresh();
		int height = Math.min(MAX_HEIGHT, this.height - 16);
		narrow = width < CALC_WIDTH + LIST_WIDTH + 4 + 16;
		int calcWidth = Math.min(CALC_WIDTH, width - 16);

		FlowLayout row = UIContainers.horizontalFlow(Sizing.content(), Sizing.content());
		row.gap(4);
		FlowLayout panel = panel(calcWidth, height);
		FlowLayout head = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		head.verticalAlignment(VerticalAlignment.CENTER);
		head.gap(4);
		head.child(label("§fQuick calculator"));
		LabelComponent keys = ScreenParts.wrapped("§7Enter keeps a sum, Up brings one back. Click a value to type it.");
		Info.Icon[] info = new Info.Icon[1];
		info[0] = Info.icon(false, () -> {
			boolean open = keys.hasParent();
			if (open) panel.removeChild(keys);
			else panel.child(panel.children().indexOf(head) + 1, keys);
			info[0].open(!open);
		});
		head.child(info[0].holder);
		head.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		if (narrow) {
			valuesButton = PackButton.sized("Values", 14, b -> toggleList());
			head.child(valuesButton);
		}
		panel.child(head);

		input = UIComponents.textBox(Sizing.fill(100));
		input.verticalSizing(Sizing.fixed(FIELD));
		input.setMaxLength(500);
		input.setHint(Component.literal("shaft_powder / shafts").setStyle(EditBox.SEARCH_HINT_STYLE));
		panel.child(input);

		answerPart = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		answerPart.gap(2);
		listInner = (narrow ? calcWidth - 12 : LIST_WIDTH - 12) - 3;
		listPart = buildList();
		pad = buildPad(calcWidth - 12);
		body = UIContainers.verticalFlow(Sizing.fill(100), Sizing.expand());
		panel.child(body);
		row.child(panel);
		if (!narrow) {
			FlowLayout side = panel(LIST_WIDTH, height);
			side.child(listPart);
			row.child(side);
		}
		root.child(row);
		showBody();
		refresh();
	}

	private static FlowLayout panel(int width, int height) {
		FlowLayout panel = UIContainers.verticalFlow(Sizing.fixed(width), Sizing.fixed(height));
		panel.surface(ScreenParts.PANEL);
		panel.padding(Insets.of(6));
		panel.gap(4);
		return panel;
	}

	private void toggleList() {
		showList = !showList;
		valuesButton.setMessage(Component.literal(showList ? "Answer" : "Values"));
		showBody();
	}

	private void showBody() {
		body.clearChildren();
		if (narrow && showList) body.child(listPart);
		else {
			body.child(scroll(answerPart));
			body.child(pad);
		}
	}

	// 0 and = take two cells, "" = the cell they took
	private FlowLayout buildPad(int width) {
		FlowLayout grid = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		grid.gap(KEY_GAP);
		grid.margins(Insets.top(4));
		int cols = KEYS[0].length;
		int cell = (width - (cols - 1) * KEY_GAP) / cols;
		for (String[] keys : KEYS) {
			FlowLayout line = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
			line.gap(KEY_GAP);
			for (int i = 0; i < keys.length; i++) {
				String key = keys[i];
				if (key.isEmpty()) continue;
				int span = i + 1 < keys.length && keys[i + 1].isEmpty() ? 2 : 1;
				ButtonComponent button = PackButton.button(Component.literal(keyColor(key) + key), b -> press(key));
				button.horizontalSizing(Sizing.fixed(cell * span + KEY_GAP * (span - 1)));
				button.verticalSizing(Sizing.fixed(KEY_HEIGHT));
				line.child(button);
			}
			grid.child(line);
		}
		return grid;
	}

	private static String keyColor(String key) {
		return switch (key) {
			case "C" -> "§c";
			case "=" -> "§a";
			case "÷", "×", "-", "+", "(", ")", "k", "m", "b", "Del" -> "§e";
			default -> "§f";
		};
	}

	// after =, an op goes on from the sum, a number starts a new one
	private void press(String key) {
		focusInput = true;
		boolean fresh = afterEquals != null && afterEquals.equals(input.getValue());
		afterEquals = null;
		switch (key) {
			case "C" -> input.setValue("");
			case "Del" -> input.deleteChars(-1);
			case "=" -> {
				keep();
				afterEquals = input.getValue();
			}
			case "÷", "×", "-", "+" -> {
				String op = key.equals("÷") ? "/" : key.equals("×") ? "*" : key;
				if (fresh && !input.getValue().isBlank()) {
					input.setValue("(" + input.getValue().strip() + ")");
					input.moveCursorToEnd(false);
				}
				input.insertText(" " + op + " ");
			}
			default -> {
				if (fresh && (Character.isDigit(key.charAt(0)) || key.equals(".") || key.equals("("))) input.setValue("");
				input.insertText(key);
			}
		}
	}

	private FlowLayout buildList() {
		FlowLayout part = UIContainers.verticalFlow(Sizing.fill(100), Sizing.fill(100));
		part.gap(3);
		part.child(label("§fValues"));
		search = UIComponents.textBox(Sizing.fill(100));
		search.verticalSizing(Sizing.fixed(14));
		search.setMaxLength(32);
		search.setHint(Component.literal("Search").setStyle(EditBox.SEARCH_HINT_STYLE));
		part.child(search);
		listContent = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		listContent.padding(Insets.right(3));
		part.child(scroll(listContent));
		return part;
	}

	private static ScrollContainer<FlowLayout> scroll(FlowLayout content) {
		ScrollContainer<FlowLayout> scroll = UIContainers.verticalScroll(Sizing.fill(100), Sizing.expand(), content);
		scroll.scrollbar(ScrollContainer.Scrollbar.flat(Color.ofArgb(0x80FFFFFF)));
		scroll.scrollbarThiccness(2);
		return scroll;
	}

	private void fillList(String query) {
		shownSearch = query;
		listContent.clearChildren();
		nowLabels.keySet().forEach(tips::remove);
		nowLabels.clear();
		HudData data = Surveyor.HUD.data();
		for (QuickValues.Group group : QuickValues.list(query)) {
			LabelComponent heading = label("§7" + group.name());
			heading.margins(Insets.top(4));
			listContent.child(heading);
			for (QuickValues.Row r : group.rows()) {
				FlowLayout row = r.text() ? UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content())
						: new HoverFlow(Sizing.fill(100), Sizing.content(), HoverFlow.ROW);
				row.gap(2);
				row.padding(Insets.vertical(1));
				String now = r.text() ? "" : "§8" + QuickValues.now(r.value(), data);
				LabelComponent nowLabel = QuickValues.row(row, font, (r.text() ? "§8" : "§f") + r.tag(), now, listInner);
				tip(row, QuickValues.tip(r.value(), r.tag(), r.text()));
				if (!r.text()) {
					nowLabels.put(nowLabel, r.value());
					row.mouseDown().subscribe((click, doubled) -> {
						type(r.tag());
						return true;
					});
				}
				listContent.child(row);
			}
		}
	}

	private void type(String text) {
		input.insertText(text);
		focusInput = true;
		if (narrow && showList) toggleList();
	}

	@Override
	public void tick() {
		super.tick();
		ticks++;
		if (copied > 0 && --copied == 0) shownFor = null;
		refresh();
	}

	private void refresh() {
		if (input == null) return;
		PriceBook book = Surveyor.MONEY.book();
		if (calc == null || book != calcBook) {
			calcBook = book;
			calc = new QuickCalc(Surveyor.MONEY.allItemIds(), book);
		}
		HudData data = Surveyor.HUD.data();
		// caxton cancels onValueChange, poll
		String typed = input.getValue();
		// hud data is a new object per hud refresh
		boolean again = answer == null || calc != answerCalc || data != answerData || !typed.equals(answerTyped);
		if (again) {
			answer = calc.run(typed, QuickValues.values(data));
			answerCalc = calc;
			answerData = data;
			answerTyped = typed;
		}
		if (again || shownFor == null || keptCount != shownKept) {
			shownKept = keptCount;
			String key = typed + "\n" + answer + "\n" + HISTORY;
			if (!key.equals(shownFor)) {
				shownFor = key;
				fillAnswer();
			}
		}
		String query = search.getValue();
		if (!query.equals(shownSearch)) fillList(query);
		else if (ticks % NOW_TICKS == 0) {
			nowLabels.forEach((label, value) -> label.text(Component.literal(QuickValues.clipNow(font, "§8" + QuickValues.now(value, data), listInner))));
		}
	}

	private void fillAnswer() {
		answerPart.clearChildren();
		tips.keySet().removeIf(c -> !c.hasParent());
		int inner = answerPart.width() > 0 ? answerPart.width() : CALC_WIDTH - 12;
		if (answer.text().isEmpty()) {
			answerPart.child(ScreenParts.wrapped("§7Type a sum, like §fcoins:per_hour * 2"));
		} else {
			LabelComponent big = label("§l§" + color(answer) + "= " + answer.text());
			ScreenParts.clickable(big, "copy answer", () -> {
				if (!answer.ok() || answer.text().equals("-")) return;
				minecraft.keyboardHandler.setClipboard(answer.exact() != null ? answer.exact() : answer.text());
				copied = COPIED_TICKS;
				shownFor = null;
			});
			tip(big, (answer.exact() != null ? "§f" + answer.exact() + " coins\n" : "") + "§7Click to copy");
			answerPart.child(big);
			if (answer.error() != null) answerPart.child(ScreenParts.wrapped("§c" + answer.error()));
			else if (answer.note() != null) answerPart.child(ScreenParts.wrapped("§7" + answer.note()));
			if (copied > 0) answerPart.child(label("§aCopied"));
		}
		if (!answer.used().isEmpty()) {
			answerPart.child(section("Values used"));
			for (QuickCalc.Used u : answer.used()) {
				String now = "§f" + u.now();
				FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
				row.child(label(ScreenParts.clip(font, "§7" + u.what(), inner - font.width(now) - 6)));
				row.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
				row.child(label(now));
				answerPart.child(row);
			}
		}
		if (!HISTORY.isEmpty()) {
			answerPart.child(section("Kept"));
			for (String kept : HISTORY) {
				HoverFlow row = new HoverFlow(Sizing.fill(100), Sizing.content(), HoverFlow.ROW);
				row.padding(Insets.vertical(1));
				row.child(label(ScreenParts.clip(font, "§7" + kept, inner)));
				row.mouseDown().subscribe((click, doubled) -> {
					input.setValue(kept);
					focusInput = true;
					return true;
				});
				answerPart.child(row);
			}
		}
	}

	// folded list keeps its parents, so up to root
	private boolean shown(UIComponent c) {
		UIComponent p = c;
		while (p.parent() != null) p = p.parent();
		return p == root;
	}

	private static LabelComponent section(String text) {
		LabelComponent label = label("§7" + text);
		label.margins(Insets.top(4));
		return label;
	}

	private static String color(Answer a) {
		if (!a.ok() || a.text().equals("-")) return "8";
		return switch (a.type()) {
			case COINS -> "6";
			case TIME -> "e";
			case COLD -> "b";
			default -> "f";
		};
	}

	@Override
	public boolean keyPressed(KeyEvent key) {
		if (input != null && input.isFocused()) {
			if (key.isConfirmation()) {
				keep();
				return true;
			}
			if (key.isUp() || key.isDown()) {
				walk(key.isUp() ? 1 : -1);
				return true;
			}
		}
		return super.keyPressed(key);
	}

	private void keep() {
		String typed = input.getValue().strip();
		if (typed.isEmpty() || answer == null || !answer.ok()) return;
		HISTORY.remove(typed);
		HISTORY.addFirst(typed);
		while (HISTORY.size() > KEPT) HISTORY.removeLast();
		keptCount++;
		walk = -1;
	}

	private void walk(int step) {
		if (HISTORY.isEmpty()) return;
		walk = Math.max(-1, Math.min(HISTORY.size() - 1, walk + step));
		List<String> kept = new ArrayList<>(HISTORY);
		input.setValue(walk < 0 ? "" : kept.get(walk));
		input.moveCursorToEnd(false);
	}

	private void tip(UIComponent c, String text) {
		tips.put(c, font.split(Component.literal(text), TIP_WIDTH));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (focusInput && input != null) {
			focusInput = false;
			root.focusHandler().focus(input, UIComponent.FocusSource.MOUSE_CLICK);
		}
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		List<FormattedCharSequence> lines = ScreenParts.pick(tips, mouseX, mouseY, this::shown);
		if (lines != null) graphics.setTooltipForNextFrame(font, lines, ScreenParts.FIT, mouseX, mouseY, true);
	}
}
