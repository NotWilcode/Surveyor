package dev.skysurveyor.money;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.progression.ProgressionList;
import dev.skysurveyor.progression.UpgradePrices;
import dev.skysurveyor.progression.Upgrades;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

// the progression tab and the session costs price a consumable the same way (progression-design.md 8.2)
class ConsumablePricesAgreeTest {
	// made up
	private static final Map<String, ItemPrice> BOOK = Map.of("CHILLED_PRISTINE_POTATO", new ItemPrice(null, null, 234375.0), "FILET_O_FORTUNE",
			new ItemPrice(null, null, 140625.0), "ENCHANTED_GLACITE", new ItemPrice(1753.8, 1947.9, null), "ENCHANTED_REDSTONE", new ItemPrice(197.5, 269.4, null),
			"ENCHANTED_GLOWSTONE", new ItemPrice(105091.9, 130279.6, null), "ENCHANTED_GUNPOWDER", new ItemPrice(3333.5, 4099.7, null));

	@Test
	void sameSourceAsTheSessionCosts() {
		Upgrades all = Upgrades.defaults();
		UpgradePrices prices = UpgradePrices.of(all, BOOK::get, UpgradePrices.Side.INSTA_BUY);
		for (Upgrades.Use u : all.uses()) {
			Consumable c = Consumable.byId(u.effect());
			assertNotNull(c, u.id());
			if (c == Consumable.COLD_RESISTANCE) {
				List<String> parts = new ArrayList<>(PriceRules.COLD_POTION);
				parts.add(PriceRules.SPLASH);
				assertEquals(parts, u.buy().stream().map(Upgrades.Part::id).toList());
				// a splash at insta-buy, no npc
				assertEquals(PriceRules.market(c, true, BOOK::get), ProgressionList.usePrice(u, prices.prices()));
				continue;
			}
			// npc only, no market price (nick 12-14)
			assertEquals(List.of(), u.buy(), u.id());
			assertNotNull(u.shop(), u.id());
			assertEquals(u.shop(), ProgressionList.usePrice(u, prices.prices()));
		}
	}
}
