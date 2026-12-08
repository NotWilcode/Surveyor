package dev.skysurveyor.screen;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.settings.JournalLayout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class CardNumberTest {
	private static List<String> ids(List<CardNumber> numbers) {
		return numbers.stream().map(CardNumber::id).toList();
	}

	@Test
	void defaultsAreKnown() {
		for (String id : JournalLayout.CARD) assertNotNull(CardNumber.of(id), id);
		assertEquals(15, CardNumber.ALL.size());
		assertEquals(15, CardNumber.ids().stream().distinct().count());
	}

	@Test
	void pickedFollowsTheList() {
		assertEquals(List.of("coinRate", "length", "perShaft"), ids(CardNumber.picked(List.of("coinRate", "length", "perShaft"), JournalLayout.CARD)));
	}

	// a newer jars id
	@Test
	void unknownIdsAreSkipped() {
		assertEquals(List.of("coins"), ids(CardNumber.picked(List.of("someday", "coins"), JournalLayout.CARD)));
		assertEquals(JournalLayout.CARD, ids(CardNumber.picked(List.of("someday"), JournalLayout.CARD)));
		assertNull(CardNumber.of("someday"));
	}

	// panel.1s card had its lines after Avg spawn and Efficiency
	@Test
	void defaultGroupsGiveTwoLines() {
		List<CardNumber> card = CardNumber.picked(JournalLayout.CARD, JournalLayout.CARD);
		int lines = 0;
		for (int i = 1; i < card.size(); i++) {
			if (card.get(i).group() != card.get(i - 1).group()) lines++;
		}
		assertEquals(2, lines);
		assertEquals(1, CardNumber.of("spawn").group());
		assertEquals(2, CardNumber.of("corpses").group());
		assertEquals(2, CardNumber.of("eff").group());
		assertEquals(CardNumber.COINS, CardNumber.of("coins").group());
	}
}
