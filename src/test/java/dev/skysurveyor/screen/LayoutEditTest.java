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

	// 0.30 sides: "right" marks where the right side starts
	private static final List<String> SIDED = LayoutEdit.withSide(CATALOGUE);

	@Test
	void savedListWithoutMarkerIsAllLeft() {
		List<String> shown = LayoutEdit.sided(LayoutEdit.shown(List.of("c", "a"), SIDED, DEFAULTS));
		assertEquals(List.of("c", "a", "right"), shown);
		// nothing moved = file stays as it was
		assertEquals(List.of("c", "a"), LayoutEdit.saved(shown, List.of("c", "a"), SIDED));
	}

	@Test
	void savedListWithMarkerKeepsItsSides() {
		List<String> shown = LayoutEdit.sided(LayoutEdit.shown(List.of("a", "right", "c", "b"), SIDED, DEFAULTS));
		assertEquals(List.of("a", "right", "c", "b"), shown);
		assertEquals(List.of("a", "right", "c", "b"), LayoutEdit.saved(shown, List.of("a", "right", "c", "b"), SIDED));
		// only the marker known = defaults
		assertEquals(DEFAULTS, LayoutEdit.shown(List.of("right", "later"), SIDED, DEFAULTS));
	}

	@Test
	void unknownIdsKeepWithSides() {
		List<String> before = List.of("a", "later", "right", "c");
		List<String> shown = LayoutEdit.sided(LayoutEdit.shown(before, SIDED, DEFAULTS));
		assertEquals(List.of("a", "right", "c"), shown);
		assertEquals(List.of("a", "right", "c", "later"), LayoutEdit.saved(LayoutEdit.show(shown, "e"), before, SIDED).stream()
				.filter(id -> !id.equals("e")).toList());
		assertEquals(List.of("a", "e", "right", "c", "later"), LayoutEdit.saved(LayoutEdit.show(shown, "e"), before, SIDED));
	}

	// an older jar: marker unknown, kept at the end = all left there
	@Test
	void olderJarKeepsTheMarker() {
		List<String> before = List.of("a", "right", "c");
		List<String> shown = LayoutEdit.shown(before, CATALOGUE, DEFAULTS);
		assertEquals(List.of("a", "c"), shown);
		assertEquals(List.of("c", "a", "right"), LayoutEdit.saved(List.of("c", "a"), before, CATALOGUE));
	}

	@Test
	void markerAtTheEndIsNotSaved() {
		assertEquals(List.of("a", "c"), LayoutEdit.saved(List.of("a", "c", "right"), List.of("a", "c"), SIDED));
		// the right side moved back left
		assertEquals(List.of("a", "c"), LayoutEdit.saved(LayoutEdit.show(List.of("a", "right", "c"), "c", 1), List.of("a", "right", "c"), SIDED));
	}

	@Test
	void showGoesToTheEndOfTheLeft() {
		assertEquals(List.of("a", "e", "right", "c"), LayoutEdit.show(List.of("a", "right", "c"), "e"));
		assertEquals(List.of("a", "right", "c", "e"), LayoutEdit.show(List.of("a", "right", "c"), "e", 3));
	}

	@Test
	void markerNeverHidesAndDoesntCountAsAColumn() {
		List<String> one = List.of("a", "right");
		assertSame(one, LayoutEdit.hide(one, "a"));
		List<String> two = List.of("a", "right", "c");
		assertSame(two, LayoutEdit.hide(two, "right"));
		assertEquals(List.of("right", "c"), LayoutEdit.hide(two, "a"));
		assertEquals(List.of("b", "d", "e"), LayoutEdit.hidden(two, SIDED));
	}

	// shown a b | c d, titles drawn a b c d
	@Test
	void titleDragLandsBySide() {
		List<String> shown = List.of("a", "b", "right", "c", "d");
		List<String> titles = List.of("a", "b", "c", "d");
		assertEquals(0, LayoutEdit.titleTo(shown, titles, 0, 2, false));
		assertEquals(1, LayoutEdit.titleTo(shown, titles, 1, 2, false));
		// between the sides: the free rooms middle
		assertEquals(2, LayoutEdit.titleTo(shown, titles, 2, 2, false));
		assertEquals(3, LayoutEdit.titleTo(shown, titles, 2, 2, true));
		assertEquals(4, LayoutEdit.titleTo(shown, titles, 3, 2, true));
		assertEquals(5, LayoutEdit.titleTo(shown, titles, 4, 2, true));
		// a over to the right, d over to the left
		assertEquals(List.of("b", "right", "a", "c", "d"), LayoutEdit.show(shown, "a", LayoutEdit.titleTo(shown, titles, 2, 2, true)));
		assertEquals(List.of("a", "b", "d", "right", "c"), LayoutEdit.show(shown, "d", LayoutEdit.titleTo(shown, titles, 2, 2, false)));
		// nothing on the right yet: past the middle = right
		List<String> left = List.of("a", "b", "right");
		assertEquals(List.of("b", "right", "a"), LayoutEdit.show(left, "a", LayoutEdit.titleTo(left, List.of("a", "b"), 2, 2, true)));
		assertEquals(List.of("b", "a", "right"), LayoutEdit.show(left, "a", LayoutEdit.titleTo(left, List.of("a", "b"), 2, 2, false)));
	}
}
