package dev.skysurveyor.screen;

import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.Size;
import io.wispforest.owo.ui.core.Sizing;

// owo has no offset getter
final class KeptScroll extends ScrollContainer<FlowLayout> {
	static final int BAR = 2;
	// so text doesnt run under the bar
	static final int GUTTER = BAR + 1;
	// null = match by position
	private String tag;
	// -1 = none, size unknown till 1st draw
	private int revealTop = -1;
	private int revealBottom;
	private int revealContext;
	// -1 = none
	private int pinTop = -1;
	private boolean laidOut;

	KeptScroll(Sizing horizontalSizing, Sizing verticalSizing, FlowLayout child) {
		super(ScrollDirection.VERTICAL, horizontalSizing, verticalSizing, child);
		scrollbarThiccness(BAR);
		// owos fades out, cut row looked like the end
		scrollbar((graphics, x, y, w, h, trackX, trackY, trackW, trackH, lastInteract, direction, active) -> {
			if (active) graphics.fill(x, y, x + w, y + h, 0x80FFFFFF);
		});
	}

	void paddedWithBar(int padding) {
		padding(Insets.of(padding, padding, padding, padding - GUTTER));
		child().padding(Insets.right(GUTTER));
	}

	double offset() {
		return scrollOffset;
	}

	void offset(double offset) {
		scrollOffset = offset;
		currentScrollPosition = offset;
	}

	String tag() {
		return tag;
	}

	void tag(String tag) {
		this.tag = tag;
	}

	// childs pixels, no move if in view
	void reveal(int top, int bottom, int context) {
		revealTop = top;
		revealBottom = bottom;
		revealContext = context;
		if (laidOut) applyReveal();
	}

	// childs pixels to the top, now or once laid out
	void scrollToChild(int top) {
		pinTop = top;
		if (laidOut) applyPin();
	}

	@Override
	public void layout(Size space) {
		super.layout(space);
		laidOut = true;
		if (revealTop >= 0) applyReveal();
		if (pinTop >= 0) applyPin();
	}

	// screen y into the shown part
	double clampY(double mouseY) {
		int top = y + padding.get().top();
		int bottom = y + height - padding.get().bottom();
		return bottom <= top ? mouseY : Math.clamp(mouseY, top, bottom - 1);
	}

	// mouse past an edge while picking, faster further out (display choice)
	boolean nudge(double mouseY) {
		int top = y + padding.get().top();
		int bottom = y + height - padding.get().bottom();
		double past = mouseY < top ? mouseY - top : mouseY > bottom ? mouseY - bottom : 0;
		if (past == 0) return false;
		double step = Math.copySign(Math.clamp(Math.abs(past), 4, 40), past);
		double next = Math.clamp(scrollOffset + step, 0, maxScroll);
		if (next == scrollOffset) return false;
		offset(next);
		return true;
	}

	private void applyPin() {
		offset(Math.clamp(pinTop, 0, maxScroll));
	}

	@Override
	public void draw(OwoUIGraphics graphics, int mouseX, int mouseY, float partialTicks, float delta) {
		revealTop = -1;
		pinTop = -1;
		super.draw(graphics, mouseX, mouseY, partialTicks, delta);
	}

	private void applyReveal() {
		int view = height - padding.get().vertical();
		if (view <= 0) return;
		int top = revealTop - revealContext;
		int bottom = revealBottom + revealContext;
		if (bottom - top > view) {
			top = revealTop;
			bottom = revealBottom;
		}
		double offset = scrollOffset;
		if (top < offset) offset = top;
		else if (bottom > offset + view) offset = bottom - view;
		offset(Math.clamp(offset, 0, maxScroll));
	}
}
