package dev.skysurveyor.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.ColorPickerComponent;
import io.wispforest.owo.ui.component.DiscreteSliderComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import dev.skysurveyor.Surveyor;
import dev.skysurveyor.portal.PortalLabel;
import dev.skysurveyor.settings.PortalSettings;
import dev.skysurveyor.settings.PortalSettings.Edit;
import dev.skysurveyor.settings.PortalSettings.LabelSize;
import dev.skysurveyor.settings.PortalSettings.LineStyle;
import dev.skysurveyor.settings.PortalSettings.Whose;

import static dev.skysurveyor.screen.ScreenParts.label;

// panel on the right, the world (or a flat one on the title screen) shows every change. saves as u go
public final class PortalScreen extends BaseOwoScreen<FlowLayout> implements ModScreen {
	private static final PortalSettings D = PortalSettings.DEFAULTS;
	private static final Identifier RESET_ICON = Identifier.fromNamespaceAndPath("skysurveyor", "textures/gui/reset_icon.png");
	// one column of controls, all the same width. display choices
	private static final int PAD = 4;
	private static final int INNER_PAD = 6;
	private static final int CONTROL = 132;
	private static final int KEY_GAP = 6;
	private static final int ROW = 14;
	private static final int ROW_GAP = 3;
	private static final int SECTION_GAP = 7;
	private static final int CHIP_GAP = 2;
	private static final int RESET = 12;
	private static final int RESET_GAP = 3;
	private static final int PICKER_HEIGHT = 50;
	private static final int CHECKER = 4;
	// ticks w/o a change before a drag or typing saves
	private static final int SAVE_DELAY = 10;
	private static final String[] KEYS = {"Portal", "Colour", "Width", "Style", "Outline", "Fill", "Height", "Text", "Size", "Backing"};

	private record Reset(FlowLayout slot, Predicate<PortalSettings> changed, ButtonComponent button) {
	}

	private final Screen parent;
	private final List<Reset> resets = new ArrayList<>();
	private PortalSettings current = Surveyor.SETTINGS.get().portal();
	private FlowLayout content;
	private KeptScroll scroll;
	private ButtonComponent resetAll;
	private int keyWidth;
	private TextBoxComponent text;
	private String lastText;
	// open colour picker by its key, null = none
	private String picking;
	private boolean unsaved;
	private int changedAt;
	private int ticks;

	public PortalScreen(Screen parent) {
		super(Component.literal("Portal waypoint"));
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
		Surveyor.PORTAL.preview(() -> current);
		keyWidth = 0;
		for (String key : KEYS) keyWidth = Math.max(keyWidth, font.width(key));
		boolean flat = minecraft.level == null;
		if (flat) root.surface(Surface.VANILLA_TRANSLUCENT);
		root.padding(Insets.of(PAD));
		root.gap(PAD);
		int panelWidth = inner() + KeptScroll.GUTTER + 2 * INNER_PAD;
		int leftWidth = width - panelWidth - 3 * PAD;
		FlowLayout left = UIContainers.horizontalFlow(Sizing.fixed(Math.max(1, leftWidth)), Sizing.fill(100));
		left.verticalAlignment(VerticalAlignment.CENTER);
		if (flat && leftWidth > 40) {
			int h = Math.min(height - 2 * PAD, leftWidth * 6 / 10);
			left.child(new SettingsPreviews.Drawn(leftWidth, h,
					(graphics, x, y) -> PortalPreview.paint(graphics, font, current, x, y, leftWidth, h)));
		}
		root.child(left);

		FlowLayout panel = UIContainers.verticalFlow(Sizing.fixed(panelWidth), Sizing.fill(100));
		panel.surface(ScreenParts.PANEL);
		panel.padding(Insets.of(INNER_PAD));
		panel.gap(4);
		FlowLayout head = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		head.verticalAlignment(VerticalAlignment.CENTER);
		head.child(label("§fPortal waypoint"));
		head.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		head.child(ScreenParts.closeX("§7x", Insets.horizontal(3), "close portal panel", this::onClose));
		panel.child(head);

		content = UIContainers.verticalFlow(Sizing.fixed(inner()), Sizing.content());
		content.gap(ROW_GAP);
		scroll = new KeptScroll(Sizing.fixed(inner() + KeptScroll.GUTTER), Sizing.expand(), content);
		panel.child(scroll);

		FlowLayout bottom = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
		bottom.gap(4);
		int half = (panelWidth - 2 * INNER_PAD - 4) / 2;
		resetAll = PackButton.button(Component.literal("Reset all"), b -> reset());
		resetAll.horizontalSizing(Sizing.fixed(half));
		resetAll.verticalSizing(Sizing.fixed(16));
		ButtonComponent done = PackButton.button(Component.literal("Done"), b -> onClose());
		done.horizontalSizing(Sizing.fixed(half));
		done.verticalSizing(Sizing.fixed(16));
		bottom.child(resetAll);
		bottom.child(done);
		panel.child(bottom);
		root.child(panel);
		fillContent();
	}

	// key column + control column + reset slot
	private int inner() {
		return keyWidth + KEY_GAP + CONTROL + RESET_GAP + RESET;
	}

	@Override
	public void tick() {
		super.tick();
		ticks++;
		// polled bc caxton cancels onValueChange
		if (text != null && !text.getValue().equals(lastText)) {
			lastText = text.getValue();
			edit(e -> e.labelText = lastText, false);
		}
		if (unsaved && ticks - changedAt >= SAVE_DELAY) save();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		if (text != null && !text.isFocused()) ScreenParts.rehome(text);
		super.extractRenderState(graphics, mouseX, mouseY, delta);
	}

	@Override
	public void onClose() {
		save();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		super.removed();
		save();
		Surveyor.PORTAL.preview(null);
	}

	// the switch on the settings row isnt ours, its saved value stays
	private void save() {
		if (!unsaved) return;
		unsaved = false;
		PortalSettings shown = current;
		Surveyor.SETTINGS.change(s -> s.withPortal(shown.withShow(s.portal().isShow())));
	}

	// rebuild = a switch, chip or reset, not a drag or typing
	private void edit(Consumer<Edit> change, boolean rebuild) {
		PortalSettings next = current.edit(change);
		if (next.equals(current)) return;
		current = next;
		unsaved = true;
		changedAt = ticks;
		if (rebuild) {
			save();
			fillContent();
		} else refreshResets();
	}

	private void reset() {
		current = D.withShow(current.isShow());
		unsaved = true;
		picking = null;
		save();
		fillContent();
	}

	private void fillContent() {
		double offset = scroll.offset();
		content.clearChildren();
		resets.clear();
		text = null;
		PortalSettings s = current;
		content.child(chips("Portal", List.of(Whose.values()), s.whose(), o -> o.label, o -> edit(e -> e.whose = o, true),
				p -> p.whose() != D.whose(), e -> e.whose = D.whose()));

		heading("Line", s.line(), on -> edit(e -> e.line = on, true), p -> p.line() != D.line(), e -> e.line = D.line());
		if (s.line()) {
			swatch("Colour", "line", true, PortalSettings::lineArgb, v -> edit(e -> e.lineColor = v, false),
					p -> !p.lineColor().equals(D.lineColor()), e -> e.lineColor = D.lineArgb());
			content.child(slider("Width", PortalSettings.MIN_WIDTH, PortalSettings.MAX_WIDTH, s.lineWidth(), v -> edit(e -> e.lineWidth = v, true),
					p -> p.lineWidth().intValue() != D.lineWidth(), e -> e.lineWidth = D.lineWidth()));
			content.child(chips("Style", List.of(LineStyle.values()), s.lineStyle(), o -> o.label, o -> edit(e -> e.lineStyle = o, true),
					p -> p.lineStyle() != D.lineStyle(), e -> e.lineStyle = D.lineStyle()));
		}

		heading("Box", s.box(), on -> edit(e -> e.box = on, true), p -> p.box() != D.box(), e -> e.box = D.box());
		if (s.box()) {
			swatch("Outline", "outline", false, p -> 0xFF000000 | p.boxRgb(), v -> edit(e -> e.boxColor = v & 0xFFFFFF, false),
					p -> !p.boxColor().equals(D.boxColor()), e -> e.boxColor = D.boxRgb());
			swatch("Fill", "fill", true, PortalSettings::fillArgb, v -> edit(e -> e.boxFill = v, false), p -> !p.boxFill().equals(D.boxFill()),
					e -> e.boxFill = D.fillArgb());
			content.child(slider("Width", PortalSettings.MIN_WIDTH, PortalSettings.MAX_WIDTH, s.boxWidth(), v -> edit(e -> e.boxWidth = v, true),
					p -> p.boxWidth().intValue() != D.boxWidth(), e -> e.boxWidth = D.boxWidth()));
		}

		heading("Beam", s.beam(), on -> edit(e -> e.beam = on, true), p -> p.beam() != D.beam(), e -> e.beam = D.beam());
		if (s.beam()) {
			swatch("Colour", "beam", true, PortalSettings::beamArgb, v -> edit(e -> e.beamColor = v, false),
					p -> !p.beamColor().equals(D.beamColor()), e -> e.beamColor = D.beamArgb());
			content.child(slider("Height", PortalSettings.MIN_BEAM, PortalSettings.MAX_BEAM, s.beamHeight(), v -> edit(e -> e.beamHeight = v, true),
					p -> p.beamHeight().intValue() != D.beamHeight(), e -> e.beamHeight = D.beamHeight()));
		}

		heading("Label", s.label(), on -> edit(e -> e.label = on, true), p -> p.label() != D.label(), e -> e.label = D.label());
		if (s.label()) {
			// owo draws the box 1 px right of its spot, so 2 px narrower in a holder
			text = UIComponents.textBox(Sizing.fixed(CONTROL - 2));
			text.verticalSizing(Sizing.fixed(ROW));
			text.setMaxLength(PortalSettings.MAX_TEXT);
			text.text(s.labelText());
			text.tooltip(Component.literal(PortalLabel.TAGS));
			lastText = text.getValue();
			FlowLayout holder = UIContainers.horizontalFlow(Sizing.fixed(CONTROL), Sizing.fixed(ROW));
			holder.child(text);
			content.child(row("Text", holder, p -> !p.labelText().equals(D.labelText()), e -> e.labelText = D.labelText()));
			content.child(chips("Size", List.of(LabelSize.values()), s.labelSize(), o -> o.label, o -> edit(e -> e.labelSize = o, true),
					p -> p.labelSize() != D.labelSize(), e -> e.labelSize = D.labelSize()));
			swatch("Backing", "backing", true, PortalSettings::backingArgb, v -> edit(e -> e.labelBacking = v, false),
					p -> !p.labelBacking().equals(D.labelBacking()), e -> e.labelBacking = D.backingArgb());
		}
		refreshResets();
		scroll.offset(offset);
	}

	// a reset shows only while its control differs from the default
	private void refreshResets() {
		for (Reset reset : resets) {
			boolean changed = reset.changed.test(current);
			boolean shown = !reset.slot.children().isEmpty();
			if (changed && !shown) reset.slot.child(reset.button);
			else if (!changed && shown) reset.slot.clearChildren();
		}
		resetAll.active(!current.withShow(D.isShow()).equals(D));
	}

	private FlowLayout resetSlot(Predicate<PortalSettings> changed, Consumer<Edit> toDefault) {
		FlowLayout slot = UIContainers.horizontalFlow(Sizing.fixed(RESET), Sizing.fixed(RESET));
		slot.margins(Insets.left(RESET_GAP));
		IconButton button = new IconButton(Component.empty(), RESET_ICON, 8, 8, b -> {
			picking = null;
			edit(toDefault, true);
		});
		button.horizontalSizing(Sizing.fixed(RESET));
		button.verticalSizing(Sizing.fixed(RESET));
		button.tooltip(Component.literal("Reset"));
		resets.add(new Reset(slot, changed, button));
		return slot;
	}

	// switch lines up w/ the controls right edge
	private void heading(String name, boolean on, Consumer<Boolean> set, Predicate<PortalSettings> changed, Consumer<Edit> toDefault) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW));
		row.verticalAlignment(VerticalAlignment.CENTER);
		row.margins(Insets.top(SECTION_GAP - ROW_GAP));
		FlowLayout title = UIContainers.horizontalFlow(Sizing.fixed(keyWidth + KEY_GAP + CONTROL), Sizing.fixed(ROW));
		title.verticalAlignment(VerticalAlignment.CENTER);
		title.child(label("§f" + name));
		title.child(UIContainers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
		title.child(new Switch(on, false, set));
		row.child(title);
		row.child(resetSlot(changed, toDefault));
		content.child(row);
	}

	private FlowLayout row(String key, UIComponent control, Predicate<PortalSettings> changed, Consumer<Edit> toDefault) {
		FlowLayout row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.fixed(ROW));
		row.verticalAlignment(VerticalAlignment.CENTER);
		LabelComponent name = label("§7" + key);
		name.horizontalSizing(Sizing.fixed(keyWidth + KEY_GAP));
		row.child(name);
		row.child(control);
		row.child(resetSlot(changed, toDefault));
		return row;
	}

	// one segmented row, as wide as a slider
	private <T> FlowLayout chips(String key, List<T> options, T picked, Function<T, String> name, Consumer<T> pick,
			Predicate<PortalSettings> changed, Consumer<Edit> toDefault) {
		FlowLayout group = UIContainers.horizontalFlow(Sizing.fixed(CONTROL), Sizing.fixed(ROW));
		group.gap(CHIP_GAP);
		int n = options.size();
		int each = (CONTROL - (n - 1) * CHIP_GAP) / n;
		for (int i = 0; i < n; i++) {
			T option = options.get(i);
			boolean on = option == picked;
			ButtonComponent chip = PackButton.button(Component.literal((on ? "§e" : "§f") + name.apply(option)), b -> {
				if (option != picked) pick.accept(option);
			});
			// last one takes the leftover px
			chip.horizontalSizing(Sizing.fixed(i == n - 1 ? CONTROL - (n - 1) * (each + CHIP_GAP) : each));
			chip.verticalSizing(Sizing.fixed(ROW));
			group.child(chip);
		}
		return row(key, group, changed, toDefault);
	}

	private FlowLayout slider(String key, int min, int max, int value, Consumer<Integer> set, Predicate<PortalSettings> changed,
			Consumer<Edit> toDefault) {
		DiscreteSliderComponent slider = UIComponents.discreteSlider(Sizing.fixed(CONTROL), min, max);
		slider.verticalSizing(Sizing.fixed(ROW));
		slider.snap(true);
		slider.setFromDiscreteValue(value);
		// saved once the drag ends, not every step
		slider.slideEnd().subscribe(() -> set.accept((int) Math.round(slider.discreteValue())));
		return row(key, slider, changed, toDefault);
	}

	// a bar the width of a slider, click opens its picker under the row
	private void swatch(String key, String id, boolean alpha, ToIntFunction<PortalSettings> color, Consumer<Integer> set,
			Predicate<PortalSettings> changed, Consumer<Edit> toDefault) {
		boolean open = id.equals(picking);
		FlowLayout bar = UIContainers.horizontalFlow(Sizing.fixed(CONTROL), Sizing.fixed(ROW));
		bar.cursorStyle(CursorStyle.HAND);
		bar.surface((graphics, c) -> {
			// checks under it, so see-through shows
			for (int cx = 0; cx < c.width(); cx += CHECKER) {
				for (int cy = 0; cy < c.height(); cy += CHECKER) {
					int shade = ((cx + cy) / CHECKER) % 2 == 0 ? 0xFF9A9A9A : 0xFF5A5A5A;
					graphics.fill(c.x() + cx, c.y() + cy, c.x() + Math.min(c.width(), cx + CHECKER), c.y() + Math.min(c.height(), cy + CHECKER), shade);
				}
			}
			graphics.fill(c.x(), c.y(), c.x() + c.width(), c.y() + c.height(), color.applyAsInt(current));
			graphics.drawRectOutline(c.x(), c.y(), c.width(), c.height(), open ? 0xFFFFFFFF : 0xFF000000);
		});
		bar.mouseDown().subscribe((event, doubled) -> {
			picking = open ? null : id;
			fillContent();
			return true;
		});
		content.child(row(key, bar, changed, toDefault));
		if (!open) return;
		ColorPickerComponent picker = new ColorPickerComponent();
		picker.horizontalSizing(Sizing.fixed(CONTROL));
		picker.verticalSizing(Sizing.fixed(PICKER_HEIGHT));
		picker.margins(Insets.left(keyWidth + KEY_GAP));
		picker.showAlpha(alpha);
		int argb = color.applyAsInt(current);
		picker.selectedColor(alpha ? Color.ofArgb(argb) : Color.ofRgb(argb & 0xFFFFFF));
		picker.onChanged().subscribe(c -> set.accept(alpha ? c.argb() : 0xFF000000 | c.rgb()));
		content.child(picker);
	}
}
