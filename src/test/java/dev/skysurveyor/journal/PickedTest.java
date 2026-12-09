package dev.skysurveyor.journal;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.journal.Picked.Click;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PickedTest {
	private static final List<String> ROWS = List.of("a", "b", "c", "d", "e");
	private final Picked<String> picked = new Picked<>();

	@Test
	void plainClickOnNothingPickedLeavesItToTheCaller() {
		picked.down("b", false, false, ROWS);
		assertEquals(Click.EMPTY, picked.up());
		assertTrue(picked.isEmpty());
		picked.pickOne("b");
		assertEquals(Set.of("b"), picked.keys());
	}

	@Test
	void plainClickClearsAPickAnywhere() {
		picked.pickAll(List.of("a", "b"), false);
		picked.down("e", false, false, ROWS);
		assertEquals(Set.of("a", "b"), picked.keys());
		assertEquals(Click.CLEARED, picked.up());
		assertTrue(picked.isEmpty());
	}

	@Test
	void dragDownAndBackUp() {
		picked.down("b", false, false, ROWS);
		picked.over("d", ROWS);
		assertEquals(Set.of("b", "c", "d"), picked.keys());
		picked.over("a", ROWS);
		assertEquals(Set.of("a", "b"), picked.keys());
		assertEquals(Click.NONE, picked.up());
	}

	@Test
	void backOnTheFirstRowStaysADrag() {
		picked.down("b", false, false, ROWS);
		picked.over("c", ROWS);
		picked.over("b", ROWS);
		assertEquals(Set.of("b"), picked.keys());
		assertEquals(Click.NONE, picked.up());
	}

	@Test
	void ctrlAddsAndTakesOne() {
		picked.down("a", false, false, ROWS);
		picked.over("b", ROWS);
		picked.up();
		picked.down("d", true, false, ROWS);
		assertEquals(Click.NONE, picked.up());
		assertEquals(Set.of("a", "b", "d"), picked.keys());
		picked.down("a", true, false, ROWS);
		picked.up();
		assertEquals(Set.of("b", "d"), picked.keys());
	}

	@Test
	void ctrlDragAddsARange() {
		picked.down("a", true, false, ROWS);
		picked.up();
		picked.down("c", true, false, ROWS);
		picked.over("e", ROWS);
		picked.up();
		assertEquals(Set.of("a", "c", "d", "e"), picked.keys());
	}

	@Test
	void ctrlDragFromAPickedRowTakesAway() {
		picked.pickAll(ROWS, false);
		picked.down("b", true, false, ROWS);
		assertEquals(Set.of("a", "c", "d", "e"), picked.keys());
		picked.over("d", ROWS);
		assertEquals(Set.of("a", "e"), picked.keys());
		picked.over("b", ROWS);
		assertEquals(Set.of("a", "c", "d", "e"), picked.keys());
		assertEquals(Click.NONE, picked.up());
	}

	@Test
	void shiftExtendsFromTheAnchor() {
		picked.down("b", true, false, ROWS);
		picked.up();
		picked.down("e", false, true, ROWS);
		assertEquals(Click.NONE, picked.up());
		assertEquals(Set.of("b", "c", "d", "e"), picked.keys());
		picked.down("c", false, true, ROWS);
		picked.up();
		assertEquals(Set.of("b", "c"), picked.keys());
	}

	@Test
	void shiftWithNoAnchorPicksOne() {
		picked.down("c", false, true, ROWS);
		assertEquals(Click.NONE, picked.up());
		assertEquals(Set.of("c"), picked.keys());
		picked.down("e", false, true, ROWS);
		picked.up();
		assertEquals(Set.of("c", "d", "e"), picked.keys());
	}

	@Test
	void aPlainDragReplacesThePick() {
		picked.pickAll(List.of("a", "b"), false);
		picked.down("d", false, false, ROWS);
		picked.over("e", ROWS);
		picked.up();
		assertEquals(Set.of("d", "e"), picked.keys());
	}

	@Test
	void dayRowsPickTheDayCtrlAdds() {
		picked.pickAll(List.of("a", "b"), false);
		picked.pickAll(List.of("d"), true);
		assertEquals(Set.of("a", "b", "d"), picked.keys());
		picked.pickAll(List.of("e"), false);
		assertEquals(Set.of("e"), picked.keys());
	}

	@Test
	void aSortBetweenPicksUsesTheNewOrder() {
		picked.down("a", true, false, ROWS);
		picked.up();
		List<String> sorted = List.of("e", "a", "d", "b", "c");
		picked.down("d", false, true, sorted);
		picked.up();
		assertEquals(Set.of("a", "d"), picked.keys());
		picked.retain(List.of("a", "b"));
		assertEquals(Set.of("a"), picked.keys());
	}

	// d + e on the folded not mined row
	private void foldDandE() {
		picked.together(Map.of("d", List.of("d", "e"), "e", List.of("d", "e")));
	}

	@Test
	void aDragOverTheFoldPicksAllOfIt() {
		foldDandE();
		picked.down("b", false, false, ROWS);
		picked.over("e", ROWS);
		assertEquals(Set.of("b", "c", "d", "e"), picked.keys());
		picked.over("c", ROWS);
		assertEquals(Set.of("b", "c"), picked.keys());
		picked.up();
	}

	@Test
	void aDragFromTheFoldUpKeepsAllOfIt() {
		foldDandE();
		picked.down("d", false, false, ROWS);
		// still on its own row
		picked.over("e", ROWS);
		assertEquals(Set.of(), picked.keys());
		picked.over("c", ROWS);
		assertEquals(Set.of("c", "d", "e"), picked.keys());
		assertEquals(Click.NONE, picked.up());
	}

	@Test
	void aPlainClickOnTheFoldIsTheCallers() {
		foldDandE();
		picked.down("d", false, false, ROWS);
		assertEquals(Click.EMPTY, picked.up());
		assertEquals(List.of("d", "e"), picked.row("d"));
		assertEquals(List.of("a"), picked.row("a"));
	}

	@Test
	void ctrlOnTheFoldTogglesAllOfIt() {
		foldDandE();
		picked.down("a", true, false, ROWS);
		picked.up();
		picked.down("e", true, false, ROWS);
		picked.up();
		assertEquals(Set.of("a", "d", "e"), picked.keys());
		picked.down("d", true, false, ROWS);
		picked.up();
		assertEquals(Set.of("a"), picked.keys());
	}

	@Test
	void shiftToTheFoldTakesAllOfIt() {
		foldDandE();
		picked.down("b", true, false, ROWS);
		picked.up();
		picked.down("d", false, true, ROWS);
		picked.up();
		assertEquals(Set.of("b", "c", "d", "e"), picked.keys());
	}
}
