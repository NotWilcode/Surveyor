package dev.skysurveyor.quick;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.hud.HudExpr;
import dev.skysurveyor.hud.HudExpr.Type;
import dev.skysurveyor.hud.HudValue;
import dev.skysurveyor.money.ItemPrice;
import dev.skysurveyor.money.PriceBook;
import dev.skysurveyor.quick.QuickCalc.Answer;
import dev.skysurveyor.quick.QuickCalc.Used;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// made up prices + values, not game numbers
class QuickCalcTest {
	private static final Map<String, String> IDS = Map.of("Fine Jade Gemstone", "FINE_JADE_GEM", "Flawed Jade Gemstone", "FLAWED_JADE_GEM",
			"Rough Jade Gemstone", "ROUGH_JADE_GEM", "Glacite Jewel", "GLACITE_JEWEL", "Bejeweled Collar", "BEJEWELED_COLLAR");
	private static final PriceBook BOOK = PriceBook.EMPTY
			.withBazaar(Map.of("FINE_JADE_GEM", new ItemPrice(12_000.0, 13_500.0, null), "FLAWED_JADE_GEM", new ItemPrice(150.0, 160.0, null)), 1)
			.withBins(Map.of("BEJEWELED_COLLAR", 2_500_000.0), 1).withNpc(Map.of("FINE_JADE_GEM", 9_600.0));
	private final QuickCalc calc = new QuickCalc(IDS, BOOK);
	private final Map<HudValue, Object> now = new HashMap<>();
	private final HudExpr.Values values = (value, range, target) -> now.get(value);

	private Answer run(String src) {
		return calc.run(src, values);
	}

	@Test
	void plainMaths() {
		assertEquals("14", run("2 + 3 * 4").text());
		assertEquals("20", run("(2 + 3) * 4").text());
		assertEquals("30,000,000", run("2.5m * 12").text());
		assertEquals("", run("  ").text());
		assertNull(run("  ").error());
	}

	@Test
	void hudValuesBracesOrNot() {
		now.put(HudValue.byTag("shaft_powder"), 9_000L);
		now.put(HudValue.SESSION_SHAFTS, 12L);
		Answer a = run("shaft_powder / shafts");
		assertEquals("750", a.text());
		assertEquals(List.of(new Used("shaft_powder", "9,000"), new Used("shafts", "12")), a.used());
		assertEquals("750", run("{shaft_powder} / {shafts}").text());
	}

	@Test
	void timeMinusAClock() {
		now.put(HudValue.FREEZE_IN, 200_000L);
		Answer a = run("freeze_in - 1:30");
		assertEquals(Type.TIME, a.type());
		assertEquals("1:50", a.text());
	}

	@Test
	void missingValueIsDashAndNamed() {
		Answer a = run("freeze_in - 1:30");
		assertEquals("-", a.text());
		assertTrue(a.note().contains("freeze_in"));
	}

	@Test
	void textValueSaysSo() {
		assertEquals("shaft_type is text, not a number", run("shaft_type").error());
		assertEquals("shaft_type is text, not a number", run("shaft_type * 2").error());
	}

	@Test
	void divideByZeroIsDash() {
		Answer a = run("5 / 0");
		assertTrue(a.ok());
		assertEquals("-", a.text());
	}

	@Test
	void quotedItemsAreCoins() {
		Answer a = run("\"Fine Jade Gemstone\" * 64");
		assertEquals(Type.COINS, a.type());
		assertEquals("768,000", a.exact());
		assertEquals(List.of(new Used("Fine Jade Gemstone (insta-sell)", "12.0k")), a.used());
		assertEquals("864,000", run("\"Fine Jade Gemstone\":buy * 64").exact());
		assertEquals("614,400", run("\"fine jade gemstone\":npc * 64").exact());
	}

	@Test
	void notOnTheBazaarIsLowestBin() {
		Answer a = run("\"Bejeweled Collar\"");
		assertEquals("2,500,000", a.exact());
		assertTrue(a.note().contains("not on the Bazaar"));
		assertEquals("2,500,000", run("\"Bejeweled Collar\":bin").exact());
	}

	@Test
	void partialNamesWhenOnlyOneFits() {
		assertEquals("12,000", run("\"fine jade\"").exact());
		String why = run("\"jade\"").error();
		assertTrue(why.startsWith("\"jade\" fits 3 items: "), why);
		assertEquals("no item called \"Jadee\"", run("\"Jadee\"").error());
	}

	@Test
	void missingPriceOrNoPricesYet() {
		Answer jewel = run("\"Glacite Jewel\" * 2");
		assertEquals("-", jewel.text());
		assertTrue(jewel.note().contains("no price for Glacite Jewel"));
		Answer none = new QuickCalc(IDS, PriceBook.EMPTY).run("\"Fine Jade Gemstone\" * 64", values);
		assertEquals("-", none.text());
		assertEquals("No prices yet", none.note());
	}

	@Test
	void badQuotes() {
		assertEquals("a \" has no end", run("\"Fine Jade").error());
		assertTrue(run("\"Fine Jade Gemstone\":cheap").error().contains("Try :buy"));
		// hud lines never read prices
		assertTrue(HudExpr.parse("\"Fine Jade Gemstone\" * 2").error() != null);
	}

	@Test
	void coinsPlusTimeIsAnError() {
		now.put(HudValue.FREEZE_IN, 200_000L);
		assertEquals("can't add coins and a time", run("\"Fine Jade Gemstone\" + freeze_in").error());
	}

	@Test
	void limitsHold() {
		assertEquals("too long", run("1+".repeat(300) + "1").error());
		assertEquals("too many ( inside each other", run("(".repeat(40) + "1" + ")".repeat(40)).error());
	}
}
