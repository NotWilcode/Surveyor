package dev.skysurveyor.screen;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

// made up ids
class LayoutEditTest {
	private static final List<String> CATALOGUE = List.of("a", "b", "c", "d", "e");
	private static final List<String> DEFAULTS = List.of("a", "b", "c");

	@Test
	void shownIsTheSavedOrderOfWhatWeKnow() {
		assertEquals(List.of("c", "a", "e"), LayoutEdit.shown(List.of("c", "later", "a", "c", "e"), CATALOGUE, DEFAULTS));
		assertEquals(DEFAULTS, LayoutEdit.shown(List.of("later"), CATALOGUE, DEFAULTS));
	}

	@Test
	void hiddenInCatalogueOrder() {
		assertEquals(List.of("b", "d"), LayoutEdit.hidden(List.of("e", "c", "a"), CATALOGUE));
	}

	@Test
	void showAddsAtTheEndOrAtAPlace() {
		assertEquals(List.of("a", "b", "c", "e"), LayoutEdit.show(DEFAULTS, "e"));
		assertEquals(List.of("e", "a", "b", "c"), LayoutEdit.show(DEFAULTS, "e", 0));
		assertEquals(List.of("a", "e", "b", "c"), LayoutEdit.show(DEFAULTS, "e", 1));
		assertEquals(List.of("a", "b", "c", "e"), LayoutEdit.show(DEFAULTS, "e", 99));
	}

	// to = the gap as drawn, before the move
	@Test
	void showMovesOneThatsThere() {
		assertEquals(List.of("b", "a", "c"), LayoutEdit.show(DEFAULTS, "a", 2));
		assertEquals(List.of("b", "c", "a"), LayoutEdit.show(DEFAULTS, "a", 3));
		assertEquals(List.of("c", "a", "b"), LayoutEdit.show(DEFAULTS, "c", 0));
		// its own gaps = stays
		assertEquals(DEFAULTS, LayoutEdit.show(DEFAULTS, "b", 1));
		assertEquals(DEFAULTS, LayoutEdit.show(DEFAULTS, "b", 2));
	}

	@Test
	void hideButNeverTheLastOne() {
		assertEquals(List.of("a", "c"), LayoutEdit.hide(DEFAULTS, "b"));
		List<String> one = List.of("a");
		assertSame(one, LayoutEdit.hide(one, "a"));
		assertSame(DEFAULTS, LayoutEdit.hide(DEFAULTS, "e"));
	}

	@Test
	void idsFromLaterGoToTheEndOfTheFile() {
		assertEquals(List.of("b", "a", "later", "more"), LayoutEdit.saved(List.of("b", "a"), List.of("a", "later", "b", "c", "more"), CATALOGUE));
		assertEquals(List.of("b", "a"), LayoutEdit.saved(List.of("b", "a"), DEFAULTS, CATALOGUE));
	}

	// rows at y 100, 112, 124, each 12 high
	@Test
	void gapByRowMiddles() {
		List<int[]> rows = List.of(new int[] {100, 12}, new int[] {112, 12}, new int[] {124, 12});
		assertEquals(0, LayoutEdit.gap(90, rows));
		assertEquals(0, LayoutEdit.gap(105, rows));
		assertEquals(1, LayoutEdit.gap(106, rows));
		assertEquals(2, LayoutEdit.gap(120, rows));
		assertEquals(3, LayoutEdit.gap(131, rows));
		assertEquals(3, LayoutEdit.gap(500, rows));
	}
}
