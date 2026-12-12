package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import com.mojang.blaze3d.platform.InputConstants;
import io.wispforest.owo.ui.component.BoxComponent;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.settings.JournalLayout;

import static dev.skysurveyor.screen.ScreenParts.label;
import static dev.skysurveyor.screen.ScreenParts.wrapped;

// the journals edit mode: the right panel lists what a table shows (journal-edit-design.md)
final class LayoutPanel {
	// one saved list each
	enum Which {
		CARD("Session card", JournalLayout.CARD, false), SHAFTS("Columns", JournalLayout.SHAFTS, true),
		SESSIONS("Columns", JournalLayout.SESSIONS, true);

		final String title;
		final List<String> defaults;
		// left and right, the card has no sides
		final boolean sided;

		Which(String title, List<String> defaults, boolean sided) {
			this.title = title;
			this.defaults = defaults;
			this.sided = sided;
		}

		List<String> saved(JournalLayout layout) {
			return switch (this) {
				case CARD -> layout.cardList();
				case SHAFTS -> layout.shaftList();
				case SESSIONS -> layout.sessionList();
			};
		}

		// null = default
		JournalLayout with(JournalLayout layout, List<String> list) {
			return switch (this) {
				case CARD -> layout.withCard(list);
				case SHAFTS -> layout.withShafts(list);
				case SESSIONS -> layout.withSessions(list);
			};
		}
	}

	// labels in catalogue order. notes: id -> a few words after the name. fit null = no room bar
	record Part(Which which, Map<String, String> labels, Map<String, String> samples, Map<String, String> notes, TableColumns.Fit fit) {
		// one label + sample per catalogue item
		static <T> Part of(Which which, List<T> catalogue, Function<T, String> id, Function<T, String> label, Function<T, String> sample,
				Map<String, String> notes, TableColumns.Fit fit) {
			Map<String, String> labels = new LinkedHashMap<>();
			Map<String, String> samples = new HashMap<>();
			for (T item : catalogue) {
				labels.put(id.apply(item), label.apply(item));
				samples.put(id.apply(item), sample.apply(item));
			}
			return new Part(which, labels, samples, notes, fit);
		}

		List<String> catalogue() {
			return List.copyOf(labels.keySet());
		}

		// ids this jar knows, the marker too
		List<String> known() {
			return which.sided ? LayoutEdit.withSide(catalogue()) : catalogue();
		}

		// sided: always one marker
		List<String> shown() {
			List<String> shown = LayoutEdit.shown(which.saved(layout()), known(), which.defaults);
			return which.sided ? LayoutEdit.sided(shown) : shown;
		}
	}

	private record Row(Which which, String id, boolean shown, FlowLayout view) {
	}

	// display choices
	private static final int ROW_HEIGHT = JournalTable.ROW_HEIGHT;
	private static final int PADDING = 6;
	private static final int LETTER = 6;
	private static final int DRAG_START = 3;
	private static final int OFF_TABLE = 20;
	private static final int MARK = 0xFFFFFF55;
	private static final int GREEN = 0xCC55FF55;
	private static final int RED = 0xCCFF5555;

	private final JournalScreen screen;
	private boolean editing;
	private final List<Row> rows = new ArrayList<>();
	private final Map<Which, UIComponent> notShown = new EnumMap<>(Which.class);
	// shown rows in list order, the Right heading as the markers place
	private final Map<Which, List<UIComponent>> places = new EnumMap<>(Which.class);
	private final Map<Which, Part> parts = new EnumMap<>(Which.class);
	private final Map<Which, UIComponent> partTitles = new EnumMap<>(Which.class);
	// part to scroll to once its laid out
	private Which focus;
	private KeptScroll scroll;
	// mouse down on a row, not let go yet
	private Row pressed;
	private double pressX;
	private double pressY;
	private boolean moved;
	// place among the shown rows, -1 = not shown
	private int gap;
	// the table next to the panel: its titles drag too
	private Which tableOf;
	private List<JournalTable.Title> titles = List.of();
	// null = none drawn, too narrow
	private FlowLayout freeRoom;
	// titles on the left side, past the free rooms middle
	private int leftTitles;
	private boolean pastMiddle;
	// null = a click on a title does nothing
	private Consumer<String> titleClick;
	private JournalTable.Title pressedTitle;
	// far off the title row = hide
	private boolean hide;
	private int mouseX;
	private int mouseY;

	LayoutPanel(JournalScreen screen) {
		this.screen = screen;
	}

	private static JournalLayout layout() {
		return Surveyor.SETTINGS.get().journalLayout();
	}

	private static Font font() {
		return Minecraft.getInstance().font;
	}

	boolean editing() {
		return editing;
	}

	void open(Which part) {
		editing = true;
		focus = part;
	}

	// false = wasnt open
	boolean close() {
		if (!editing) return false;
		editing = false;
		pressed = null;
		pressedTitle = null;
		return true;
	}

	// no rebuild under a held row or title
	boolean busy() {
		return pressed != null || pressedTitle != null;
	}

	// moving, not just held: no hovers under it
	boolean dragging() {
		return busy() && moved;
	}

	// after the table is built
	void table(Which which, List<JournalTable.Title> titles, FlowLayout freeRoom, Consumer<String> click) {
		tableOf = which;
		this.titles = List.copyOf(titles);
		this.freeRoom = freeRoom;
		titleClick = click;
	}

	void beforeBuild() {
		rows.clear();
		notShown.clear();
		places.clear();
		parts.clear();
		partTitles.clear();
		scroll = null;
		titles = List.of();
		freeRoom = null;
		tableOf = null;
	}

	FlowLayout build(int width, String about, List<Part> list) {
		int inner = width - 2 * PADDING;
		FlowLayout panel = UIContainers.verticalFlow(Sizing.fixed(width), Sizing.fill(100));
		panel.surface(ScreenParts.PANEL);
		panel.padding(Insets.of(PADDING));
		FlowLayout top = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		top.verticalAlignment(VerticalAlignment.CENTER);
		LabelComponent title = label("§eEdit layout");
		title.horizontalSizing(Sizing.expand());
		top.child(title);
		top.child(ScreenParts.closeX("§f×", Insets.of(1, 1, 2, 2), "layout done", this::done));
		panel.child(top);
		LabelComponent aboutLabel = wrapped("§7" + about);
		aboutLabel.margins(Insets.of(2, 4, 0, 0));
		panel.child(aboutLabel);

		FlowLayout content = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
		for (Part part : list) {
			parts.put(part.which(), part);
			part(content, part, inner - KeptScroll.GUTTER);
		}
		scroll = screen.scroll(Sizing.fill(100), Sizing.expand(), content);
		scroll.tag("layout");
		content.padding(Insets.right(KeptScroll.GUTTER));
		panel.child(scroll);

		FlowLayout buttons = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		buttons.gap(4);
		buttons.margins(Insets.top(4));
		int half = (inner - 4) / 2;
		buttons.child(button("Reset", half, list.stream().anyMatch(p -> !p.which().saved(layout()).equals(p.which().defaults)), () -> reset(list)));
		buttons.child(button("Done", inner - 4 - half, true, this::done));
		panel.child(buttons);
		return panel;
	}

	private static ButtonComponent button(String text, int width, boolean active, Runnable action) {
		ButtonComponent button = PackButton.button(Component.literal(text), b -> action.run());
		button.sizing(Sizing.fixed(width), Sizing.fixed(16));
		button.active(active);
		return button;
	}

	private void part(FlowLayout content, Part part, int inner) {
		LabelComponent title = label("§f" + part.which().title);
		title.margins(Insets.of(content.children().isEmpty() ? 0 : 6, 2, 0, 0));
		partTitles.put(part.which(), title);
		content.child(title);
		if (part.fit() != null) roomBar(content, part.fit());
		List<String> shown = part.shown();
		List<UIComponent> spots = new ArrayList<>();
		if (part.which().sided) content.child(heading("Left"));
		for (String id : shown) {
			UIComponent spot = id.equals(LayoutEdit.RIGHT) ? heading("Right") : row(part, id, true, inner);
			spots.add(spot);
			content.child(spot);
		}
		places.put(part.which(), spots);
		UIComponent header = heading("Not shown");
		notShown.put(part.which(), header);
		content.child(header);
		for (String id : LayoutEdit.hidden(shown, part.catalogue())) content.child(row(part, id, false, inner));
	}

	// grey name, a line after it
	private static FlowLayout heading(String text) {
		FlowLayout heading = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW_HEIGHT));
		heading.verticalAlignment(VerticalAlignment.CENTER);
		heading.gap(3);
		heading.margins(Insets.top(2));
		heading.child(label("§7" + text));
		FlowLayout line = UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1));
		line.surface(Surface.flat(0x1CFFFFFF));
		heading.child(line);
		return heading;
	}

	// letters at 6 px, display choice
	private static void roomBar(FlowLayout content, TableColumns.Fit fit) {
		FlowLayout track = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(3));
		track.surface(Surface.flat(0x30FFFFFF));
		int percent = fit.available() <= 0 ? 100 : (int) Math.clamp(Math.round(100.0 * fit.need() / fit.available()), 0, 100);
		BoxComponent fill = UIComponents.box(Sizing.fill(percent), Sizing.fill(100));
		fill.fill(true);
		fill.color(Color.ofArgb(fit.full() ? RED : GREEN));
		track.child(fill);
		content.child(track);
		int letters = Math.max(0, fit.available() - fit.need() - JournalTable.COLUMN_GAP) / LETTER;
		LabelComponent line = wrapped(fit.full() ? "§cFull: hide a column to make room"
				: letters == 0 ? "§8No room for more" : "§8Room for about " + letters + " more letters");
		line.margins(Insets.of(2, 2, 0, 0));
		content.child(line);
	}

	// whole row: click flips it, drag moves it. mouse comes from the screen, not owo
	private FlowLayout row(Part part, String id, boolean shown, int inner) {
		Font font = font();
		FlowLayout row = new HoverFlow(Sizing.fill(100), Sizing.fixed(ROW_HEIGHT), HoverFlow.ROW);
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.gap(3);
		FlowLayout grip = UIContainers.horizontalFlow(Sizing.fixed(7), Sizing.fixed(9));
		grip.surface(ScreenParts.GRIP);
		row.child(grip);
		String name = (shown ? "§f" : "§7") + part.labels().get(id);
		String note = part.notes().get(id);
		String action = shown ? "§8×" : "§8+";
		row.child(label(name));
		int used = 7 + 3 + font.width(name) + 3 + font.width(action);
		if (note != null && used + font.width(note) + 3 <= inner) {
			row.child(label(note));
			used += font.width(note) + 3;
		}
		// dropped if both dont fit
		String sample = part.samples().get(id);
		boolean fits = sample != null && used + 6 + font.width(sample) <= inner;
		LabelComponent value = label(fits ? sample : "");
		value.horizontalSizing(Sizing.expand());
		value.horizontalTextAlignment(HorizontalAlignment.RIGHT);
		row.child(value);
		row.child(label(action));
		rows.add(new Row(part.which(), id, shown, row));
		return row;
	}

	private void done() {
		close();
		screen.rebuild(true);
	}

	private void reset(List<Part> list) {
		Surveyor.SETTINGS.change(s -> {
			JournalLayout layout = s.journalLayout();
			for (Part part : list) layout = part.which().with(layout, null);
			return s.withJournalLayout(layout);
		});
		screen.rebuild(true);
	}

	private void save(Part part, List<String> shown) {
		Which which = part.which();
		List<String> known = part.known();
		Surveyor.SETTINGS.change(s -> s.withJournalLayout(
				which.with(s.journalLayout(), LayoutEdit.saved(shown, which.saved(s.journalLayout()), known))));
		screen.rebuild(true);
	}

	// true = a row or a title took the click
	boolean grab(MouseButtonEvent click) {
		if (!editing || click.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
		pressX = click.x();
		pressY = click.y();
		moved = false;
		for (JournalTable.Title title : titles) {
			if (!title.view().isInBoundingBox(click.x(), click.y())) continue;
			pressedTitle = title;
			return true;
		}
		if (scroll == null || !scroll.isInBoundingBox(click.x(), click.y())) return false;
		for (Row row : rows) {
			if (!row.view().isInBoundingBox(click.x(), click.y())) continue;
			pressed = row;
			return true;
		}
		return false;
	}

	void dragTo(double mouseX, double mouseY) {
		if (!busy()) return;
		if (!moved && Math.hypot(mouseX - pressX, mouseY - pressY) < DRAG_START) return;
		// owo draws tips from the real mouse, so they go. back w/ the rebuild on release
		if (!moved && pressedTitle != null) titles.forEach(title -> ScreenParts.withTips(title.view(), null));
		moved = true;
		this.mouseX = (int) mouseX;
		this.mouseY = (int) mouseY;
		if (pressedTitle != null) {
			FlowLayout row = pressedTitle.view();
			hide = mouseY < row.y() - OFF_TABLE || mouseY > row.y() + row.height() + OFF_TABLE;
			gap = LayoutEdit.gap(mouseX, titles.stream().map(title -> new int[]{title.view().x(), title.view().width()}).toList());
			Part part = tableOf == null ? null : parts.get(tableOf);
			List<String> shown = part == null ? List.of() : part.shown();
			int marker = shown.indexOf(LayoutEdit.RIGHT);
			leftTitles = (int) titles.stream().filter(title -> shown.indexOf(title.key()) < marker).count();
			pastMiddle = mouseX >= sidesMiddle();
			return;
		}
		UIComponent header = notShown.get(pressed.which());
		if (header != null && mouseY >= header.y()) {
			gap = -1;
			return;
		}
		gap = LayoutEdit.gap(mouseY, spots(pressed.which()).stream().map(spot -> new int[]{spot.y(), spot.height()}).toList());
	}

	// past it = the right side. no free room drawn: between the sides
	private double sidesMiddle() {
		if (freeRoom != null) return freeRoom.x() + freeRoom.width() / 2.0;
		if (leftTitles == 0) return Double.NEGATIVE_INFINITY;
		if (leftTitles >= titles.size()) return Double.POSITIVE_INFINITY;
		FlowLayout before = titles.get(leftTitles - 1).view();
		return (before.x() + before.width() + titles.get(leftTitles).view().x()) / 2.0;
	}

	// as drawn
	private List<UIComponent> spots(Which which) {
		return places.getOrDefault(which, List.of());
	}

	// no move = a click
	void release() {
		if (pressedTitle != null) {
			releaseTitle();
			return;
		}
		if (pressed == null) return;
		Row row = pressed;
		pressed = null;
		Part part = parts.get(row.which());
		if (part == null) return;
		List<String> shown = part.shown();
		List<String> after;
		if (!moved) after = row.shown() ? LayoutEdit.hide(shown, row.id()) : LayoutEdit.show(shown, row.id());
		else if (gap < 0) after = LayoutEdit.hide(shown, row.id());
		else after = LayoutEdit.show(shown, row.id(), gap);
		if (!after.equals(shown)) save(part, after);
	}

	// gap = between the titles on screen, the list also holds what got no room
	private void releaseTitle() {
		String key = pressedTitle.key();
		pressedTitle = null;
		if (!moved) {
			if (titleClick != null) titleClick.accept(key);
			return;
		}
		Part part = tableOf == null ? null : parts.get(tableOf);
		if (part == null || titles.isEmpty()) {
			screen.rebuild(true);
			return;
		}
		List<String> shown = part.shown();
		List<String> after;
		if (hide) {
			after = LayoutEdit.hide(shown, key);
		} else {
			List<String> keys = titles.stream().map(JournalTable.Title::key).toList();
			after = LayoutEdit.show(shown, key, LayoutEdit.titleTo(shown, keys, gap, leftTitles, pastMiddle));
		}
		if (!after.equals(shown)) save(part, after);
		else screen.rebuild(true);
	}

	private void drawTitle(GuiGraphicsExtractor graphics) {
		FlowLayout from = pressedTitle.view();
		graphics.fill(from.x(), from.y(), from.x() + from.width(), from.y() + from.height(), 0x30FFFFFF);
		if (!hide && !titles.isEmpty()) {
			int x = landingX();
			graphics.fill(x - 1, from.y() - 1, x + 1, from.y() + from.height() + 1, MARK);
		}
		Part part = tableOf == null ? null : parts.get(tableOf);
		String name = part == null ? pressedTitle.key() : part.labels().get(pressedTitle.key());
		String text = hide ? "§cHide " + name : "§f" + name;
		Font font = font();
		int x = mouseX + 6;
		int y = mouseY - 5;
		graphics.fill(x - 3, y - 3, x + font.width(text) + 3, y + 11, 0xF0141414);
		graphics.text(font, text, x, y, 0xFFFFFFFF, true);
	}

	// between the sides: end of the left or start of the right, by the free rooms middle
	private int landingX() {
		int half = JournalTable.COLUMN_GAP / 2;
		boolean sided = tableOf != null && tableOf.sided;
		if (sided && gap == leftTitles) {
			if (!pastMiddle) {
				if (leftTitles > 0) return right(titles.get(leftTitles - 1).view()) + half;
				return (freeRoom != null ? freeRoom.x() : titles.getFirst().view().x()) - half;
			}
			if (leftTitles < titles.size()) return titles.get(leftTitles).view().x() - half;
			return (freeRoom != null ? right(freeRoom) : right(titles.getLast().view())) + half;
		}
		return gap < titles.size() ? titles.get(gap).view().x() - half : right(titles.getLast().view()) + half;
	}

	private static int right(UIComponent view) {
		return view.x() + view.width();
	}

	void draw(GuiGraphicsExtractor graphics) {
		if (focus != null && scroll != null) {
			UIComponent title = partTitles.get(focus);
			if (title != null) scroll.scrollToChild(title.y() - scroll.child().y());
			focus = null;
		}
		if (pressedTitle != null && moved) {
			drawTitle(graphics);
			return;
		}
		if (pressed == null || !moved || scroll == null) return;
		FlowLayout from = pressed.view();
		if (inView(from.y()) && inView(from.y() + from.height())) {
			graphics.fill(from.x(), from.y(), from.x() + from.width(), from.y() + from.height(), 0x30FFFFFF);
		}
		int y;
		if (gap < 0) {
			UIComponent header = notShown.get(pressed.which());
			y = header.y() + header.height();
		} else {
			List<UIComponent> shown = spots(pressed.which());
			if (shown.isEmpty()) return;
			y = gap < shown.size() ? shown.get(gap).y() : shown.getLast().y() + shown.getLast().height();
		}
		if (inView(y)) graphics.fill(from.x(), y - 1, from.x() + from.width(), y + 1, MARK);
	}

	// the list scrolls, rows past its edges still have a place
	private boolean inView(int y) {
		return y >= scroll.y() && y <= scroll.y() + scroll.height();
	}
}
