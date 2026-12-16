package dev.skysurveyor.money;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.detection.Corpse;
import dev.skysurveyor.detection.TextPatterns;
import dev.skysurveyor.journal.EntryBuilder;
import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.journal.JournalStats;
import dev.skysurveyor.journal.JournalStats.SessionSummary;
import dev.skysurveyor.journal.JsonLinesFile;
import dev.skysurveyor.journal.ShaftLoops;
import dev.skysurveyor.money.ShaftValue.Line;
import dev.skysurveyor.money.ShaftValue.Part;
import dev.skysurveyor.settings.LiveSettings;
import dev.skysurveyor.settings.MoneySettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// vanguard sales (design 0.32 s5). trade lines + menu from game logs 2026-11-21_16-46-12 and 2026-12-10_17-53-45
// none of nicks vanguard shafts had a trade, so the shaft is made up
class VanguardSalesTest {
	private static final TextPatterns PATTERNS = TextPatterns.defaults();
	private static final long START = 1_794_754_944_000L;
	private static final long MIN = 60_000;
	// off by default since nick 12-14
	private static final MoneySettings ON = MoneySettings.DEFAULTS.withVanguardSales(true);

	// rec 11-21 t=3827621, menu at t=3827326
	private static final String MENU_TITLE = "§rYou                  Player299";
	private static final List<VanguardSales.Item> MENU = List.of(
			new VanguardSales.Item(0, "§610M coins", List.of("§7Lump-sum amount", "", "§6Total Coins Offered:", "§710M", "§8(10,000,000)")),
			new VanguardSales.Item(4, "§7⇦ Your stuff", List.of("§7Their stuff ⇨")),
			new VanguardSales.Item(5, "§667 coins", List.of("§7Lump-sum amount", "", "§6Total Coins Offered:", "§767")),
			new VanguardSales.Item(36, "§6Coins transaction", List.of("", "§7Daily limit: §a0§7/10B", "", "§eClick to add gold!")),
			new VanguardSales.Item(41, "§ePending their confirm",
					List.of("§7Trading with §b[MVP§6+§b] Player299§7.", "§7Waiting for them to confirm...")));
	private static final String DONE = "§6Trade completed with §b[MVP§6+§b] Player299§6!";
	private static final String IN_67 = "§r §a§l+ §667 coins";
	private static final String OUT_10M = "§r §c§l- §610M coins";
	// rec 11-21 t=4744463
	private static final String OUT_6M = "§r §c§l- §66M coins";
	// rec 12-10 t=1614928 on, items only
	private static final String DONE_187 = "§6Trade completed with §b[MVP§6+§b] Player187§6!";
	private static final String OUT_HIDE = "§r §c§l- §848x §9Enchanted Rabbit Hide";
	private static final String IN_BOOK = "§r §a§l+ §81x §fEnchanted Book";

	private final Map<JournalEntry, Double> nets = new HashMap<>();

	private static JournalEntry shaft(long session, long entered, String... corpses) {
		List<Corpse> list = new ArrayList<>();
		for (String type : corpses) list.add(new Corpse(type, true));
		return EntryBuilder.entry().sessionId(session).shaftId("TUNG_1").enteredAt(entered).durationMillis(10 * MIN).corpses(list).build();
	}

	private static String clean(String legacy) {
		return TextPatterns.clean(legacy);
	}

	// screens + hud redraw on changes()
	@Test
	void aSaleMovesChanges(@TempDir Path dir) {
		LiveSettings settings = new LiveSettings();
		settings.start(dir, Runnable::run);
		settings.change(s -> s.withMoney(ON));
		LiveMoney money = new LiveMoney(settings);
		money.start(dir, "test", Set::of);
		JournalEntry vanguard = shaft(START, START, "Vanguard");
		money.onShaftLeft(vanguard);
		// the files it loads move changes() too
		CompletableFuture<Void> loaded = new CompletableFuture<>();
		money.run(() -> loaded.complete(null));
		loaded.join();
		long at = vanguard.endedAt() + MIN;
		money.onTradeChat(DONE, at);
		int before = money.changes();
		money.onTradeChat(IN_67, at + 10);
		assertEquals(1, money.sales(START).size());
		assertEquals(before + 1, money.changes());
		money.close();
	}

	@Test
	void patternsOnRealLines() {
		assertEquals("Player299", PATTERNS.match("trade.done", clean(DONE)).group("name"));
		assertEquals("Player187", PATTERNS.match("trade.done", clean(DONE_187)).group("name"));
		assertEquals("67", PATTERNS.match("trade.coins_in", clean(IN_67)).group("amount"));
		assertEquals("10M", PATTERNS.match("trade.coins_out", clean(OUT_10M)).group("amount"));
		assertEquals("6M", PATTERNS.match("trade.coins_out", clean(OUT_6M)).group("amount"));
		assertNull(PATTERNS.match("trade.coins_in", clean(OUT_10M)));
		assertNull(PATTERNS.match("trade.coins_out", clean(IN_67)));
		// items never count
		assertNull(PATTERNS.match("trade.coins_out", clean(OUT_HIDE)));
		assertNull(PATTERNS.match("trade.coins_in", clean(IN_BOOK)));
		assertEquals("Player299", PATTERNS.match("trade.menu", clean(MENU_TITLE)).group("name"));
		assertEquals("10M", PATTERNS.match("trade.menu_coins", clean("§610M coins")).group("amount"));
		assertNull(PATTERNS.match("trade.menu_coins", clean("§6Coins transaction")));
		assertEquals("10,000,000", PATTERNS.match("trade.menu_exact", clean("§8(10,000,000)")).group("coins"));
	}

	@Test
	void amounts() {
		assertEquals(67, VanguardSales.amount("67"));
		assertEquals(10_000_000, VanguardSales.amount("10M"));
		assertEquals(6_000_000, VanguardSales.amount("6M"));
		// unconfirmed, never seen in a log
		assertEquals(2_500_000, VanguardSales.amount("2.5M"));
		assertEquals(250_000, VanguardSales.amount("250k"));
		assertEquals(1_200_000_000, VanguardSales.amount("1.2B"), 1e-3);
		assertEquals(1_500, VanguardSales.amount("1,500"));
		assertEquals(1_000_000, VanguardSales.step("10M"));
		assertEquals(100_000, VanguardSales.step("2.5M"), 1e-6);
		assertEquals(1, VanguardSales.step("67"));
	}

	// the 11-21 trade after a made up vanguard shaft: +67 in, 10,000,000 out exact from the menu
	@Test
	void realTradeAfterAVanguard() {
		VanguardSales sales = new VanguardSales(PATTERNS);
		JournalEntry vanguard = shaft(START, START, "Lapis", "Vanguard");
		sales.onShaftLeft(vanguard);
		long left = vanguard.endedAt();
		assertTrue(sales.onMenu(MENU_TITLE, MENU));
		assertNull(sales.onChat(DONE, left + MIN, 3));
		assertEquals(new Sale(left + MIN + 2, START, 67, START), sales.onChat(IN_67, left + MIN + 2, 3));
		assertEquals(new Sale(left + MIN + 3, START, -10_000_000, START), sales.onChat(OUT_10M, left + MIN + 3, 3));
		// the 2nd trade that day came 15 min later, out of the window
		assertNull(sales.onChat(DONE, left + 16 * MIN, 3));
		assertNull(sales.onChat(OUT_6M, left + 16 * MIN + 1, 3));
	}

	@Test
	void itemsOnlyTradeSellsNothing() {
		VanguardSales sales = new VanguardSales(PATTERNS);
		JournalEntry vanguard = shaft(START, START, "Vanguard");
		sales.onShaftLeft(vanguard);
		long at = vanguard.endedAt() + MIN;
		assertNull(sales.onChat(DONE_187, at, 3));
		assertNull(sales.onChat(OUT_HIDE, at + 4, 3));
		assertNull(sales.onChat(IN_BOOK, at + 5, 3));
	}

	@Test
	void windowEdges() {
		JournalEntry vanguard = shaft(START, START, "Vanguard");
		long left = vanguard.endedAt();
		assertEquals(67, trade(vanguard, left + 3 * MIN, 3).coins(), "just in");
		assertNull(trade(vanguard, left + 3 * MIN + 1, 3), "just out");
		assertEquals(67, trade(vanguard, left + 9 * MIN, 10).coins(), "10 min setting");
		assertEquals(67, trade(vanguard, left, 3).coins(), "right as u leave");
		assertNull(trade(vanguard, left - 1, 3), "before leaving");
		assertNull(trade(vanguard, left + MIN, 0), "setting off");
		assertNull(trade(shaft(START, START, "Lapis", "Umber"), left + MIN, 3), "no vanguard");
		assertNull(trade(shaft(START, START), left + MIN, 3), "no corpses");
	}

	// a later shaft w/o a vanguard doesnt close the window
	@Test
	void latestVanguardWins() {
		VanguardSales sales = new VanguardSales(PATTERNS);
		JournalEntry first = shaft(START, START, "Vanguard");
		JournalEntry second = shaft(START, START + 20 * MIN, "Vanguard");
		sales.onShaftLeft(first);
		sales.onShaftLeft(second);
		sales.onShaftLeft(shaft(START, START + 31 * MIN, "Lapis"));
		sales.onChat(DONE, second.endedAt() + MIN, 3);
		assertEquals(second.enteredAt(), sales.onChat(IN_67, second.endedAt() + MIN + 2, 3).shaft());
	}

	private static Sale trade(JournalEntry shaft, long at, int minutes) {
		VanguardSales sales = new VanguardSales(PATTERNS);
		sales.onShaftLeft(shaft);
		sales.onChat(DONE, at, minutes);
		return sales.onChat(IN_67, at + 2, minutes);
	}

	@Test
	void coinLinesOnlyRightAfterTheDoneLine() {
		VanguardSales sales = new VanguardSales(PATTERNS);
		JournalEntry vanguard = shaft(START, START, "Vanguard");
		sales.onShaftLeft(vanguard);
		long at = vanguard.endedAt() + MIN;
		assertNull(sales.onChat(IN_67, at, 3), "no done line");
		sales.onChat(DONE, at, 3);
		assertNull(sales.onChat(IN_67, at + VanguardSales.LINES_MILLIS + 1, 3));
	}

	@Test
	void exactOrChatAmount() {
		JournalEntry vanguard = shaft(START, START, "Vanguard");
		long at = vanguard.endedAt() + MIN;
		// no menu seen: chat
		assertEquals(-10_000_000, sale(vanguard, null, null, OUT_10M, at).coins());
		// menu of someone else: chat
		assertEquals(-10_000_000, sale(vanguard, "§rYou                  Player187", MENU, OUT_10M, at).coins());
		// exact within the chat's rounding
		List<VanguardSales.Item> exact = List.of(new VanguardSales.Item(5, "§610M coins", List.of("§8(10,420,000)")));
		assertEquals(10_420_000, sale(vanguard, MENU_TITLE, exact, "§r §a§l+ §610M coins", at).coins());
		assertEquals(2_549_000, sale(vanguard, MENU_TITLE, List.of(new VanguardSales.Item(6, "§62.5M coins", List.of("§8(2,549,000)"))),
				"§r §a§l+ §62.5M coins", at).coins());
		// far off = a menu from before a change, chat
		List<VanguardSales.Item> off = List.of(new VanguardSales.Item(5, "§65M coins", List.of("§8(5,000,000)")));
		assertEquals(10_000_000, sale(vanguard, MENU_TITLE, off, "§r §a§l+ §610M coins", at).coins());
		// their side for coins in, ur side for out
		assertEquals(67, sale(vanguard, MENU_TITLE, MENU, IN_67, at).coins());
		assertNull(sale(vanguard, MENU_TITLE, List.of(), "§r §a§l+ §610M coins", at + 10 * MIN));
	}

	private static Sale sale(JournalEntry shaft, String title, List<VanguardSales.Item> menu, String line, long at) {
		VanguardSales sales = new VanguardSales(PATTERNS);
		sales.onShaftLeft(shaft);
		if (title != null) sales.onMenu(title, menu);
		sales.onChat(DONE, at, 3);
		return sales.onChat(line, at + 2, 3);
	}

	@Test
	void notATradeMenu() {
		VanguardSales sales = new VanguardSales(PATTERNS);
		assertFalse(sales.onMenu("Glacite Mineshaft", MENU));
		assertFalse(sales.onMenu("You", MENU));
	}

	@Test
	void fileRoundTrip(@TempDir Path tmp) throws Exception {
		Path path = tmp.resolve(Sale.FILE);
		JsonLinesFile<Sale> file = new JsonLinesFile<>(path, Sale.class, Sale::complete, Runnable::run);
		assertEquals(List.of(), file.load().join(), "no file = no sales");
		Sale in = new Sale(START + 1000, START, 10_000_000, START);
		Sale out = new Sale(START + 2000, START, -67, START);
		file.append(in);
		file.append(out);
		assertEquals("{\"at\":1794754945000,\"shaft\":1794754944000,\"coins\":1.0E7,\"session\":1794754944000}", Files.readAllLines(path).getFirst());
		Files.writeString(path, Files.readString(path) + "{\"at\":5,\"coins\":3.0}\n");
		JsonLinesFile<Sale> again = new JsonLinesFile<>(path, Sale.class, Sale::complete, Runnable::run);
		assertEquals(List.of(in, out), again.load().join());
		assertEquals(1, again.skipped());
	}

	// 2 shafts, 20M + 10M, ends at +40 min
	private SessionSummary session() {
		JournalEntry a = shaft(START, START + 5 * MIN, "Vanguard");
		JournalEntry b = shaft(START, START + 30 * MIN, "Lapis");
		nets.put(a, 20_000_000.0);
		nets.put(b, 10_000_000.0);
		return JournalStats.sessions(List.of(a, b), List.of(), List.of()).getFirst();
	}

	private Valuer valuer() {
		return Valuer.of(e -> new ShaftValue(List.of(new Line(Part.MINED, "Fine Jade Gemstone", 1, nets.get(e))), List.of()), m -> List.of());
	}

	private static Spend sold(MoneySettings settings, Sale... sales) {
		return Spend.NONE.withSales(Sales.of(List.of(sales), settings));
	}

	@Test
	void sessionSums() {
		SessionSummary session = session();
		// sold 2 min after leaving the 1st, a refund at the end
		Spend spend = sold(ON, new Sale(START + 17 * MIN, START + 5 * MIN, 12_000_000, START),
				new Sale(START + 42 * MIN, START + 5 * MIN, -2_000_000, START));
		SessionMoney money = new SessionMoney(valuer(), Excluded.NONE, spend);
		Worth plain = new SessionMoney(valuer(), Excluded.NONE).of(session);
		Worth worth = money.of(session);
		assertEquals(10_000_000, worth.sold(), 1e-6);
		assertEquals(plain.coins() + 10_000_000, worth.coins(), 1e-6);
		assertEquals(plain.perHour() * (40_000_000.0 / 30_000_000), worth.perHour(), 1e-3);
		// shaft coins stay what was mined
		assertEquals(plain.shafts(), worth.shafts());
		assertEquals(plain.perShaft(), worth.perShaft());
		// a shaft type pb leaves them out
		assertNull(money.of(session, "TUNG").sold());
		MoneyStats stats = money.breakdown(session);
		assertEquals(worth.coins(), stats.total(), 1e-6);
		// sales net, a refund just takes off
		assertEquals(30_000_000 + 10_000_000, stats.income(), 1e-6);
		assertEquals(0, stats.costs(), 1e-6);
		assertEquals(worth.coins(), money.breakdown(List.of(session), session.entries(), session.mining()).total(), 1e-6);
		// tax compares mined coins only
		assertEquals(0, MoneyStats.tax(stats, new SessionMoney(valuer(), Excluded.NONE).breakdown(session.entries(), session.mining())), 1e-6);
	}

	@Test
	void settingOffOrNoFileNothingMoves() {
		SessionSummary session = session();
		Worth plain = new SessionMoney(valuer(), Excluded.NONE).of(session);
		assertEquals(plain, new SessionMoney(valuer(), Excluded.NONE, sold(MoneySettings.DEFAULTS)).of(session));
		assertFalse(MoneySettings.DEFAULTS.vanguardSalesOn(), "off by default");
		Spend off = sold(MoneySettings.DEFAULTS, new Sale(START + 17 * MIN, START + 5 * MIN, 12_000_000, START));
		assertEquals(plain, new SessionMoney(valuer(), Excluded.NONE, off).of(session));
	}

	@Test
	void loopsAddUp() {
		SessionSummary session = session();
		Spend spend = sold(ON, new Sale(START + 17 * MIN, START + 5 * MIN, 12_000_000, START),
				new Sale(START + 50 * MIN, START + 30 * MIN, 3_000_000, START));
		SessionMoney money = new SessionMoney(valuer(), Excluded.NONE, spend);
		List<Worth> parts = money.between(session, ShaftLoops.of(session));
		Worth sum = Worth.NONE;
		for (Worth part : parts) sum = sum.plus(part);
		assertEquals(15_000_000, sum.sold(), 1e-6);
		assertEquals(money.of(session).coins(), sum.coins(), 1e-6);
	}

	@Test
	void liveAndAllTime() {
		Spend spend = sold(ON, new Sale(START + 15 * MIN, START, 8_000_000, START),
				new Sale(START - 50 * MIN, START - 2 * 3_600_000, 1_000_000, START - 2 * 3_600_000));
		SessionMoney money = new SessionMoney(valuer(), Excluded.NONE, spend);
		Worth live = money.live(START, List.of(), List.of(), List.of(), 120_000, START + 20 * MIN, null);
		assertEquals(8_000_000, live.coins(), 1e-6);
		Worth saved = new Worth(5_000_000.0, null, null, 1, 1, 0, 0, 0);
		assertEquals(14_000_000, money.allTime(saved, Set.of(START - 2 * 3_600_000), START, List.of(), List.of(), null).coins(), 1e-6);
	}

	@Test
	void hoverLine() {
		SessionSummary session = session();
		MoneyStats stats = new SessionMoney(valuer(), Excluded.NONE,
				sold(ON, new Sale(START + 17 * MIN, START + 5 * MIN, 12_000_000, START))).breakdown(session);
		String text = String.join("\n", CoinBreakdown.session(stats, null, 0, null, MoneySettings.DEFAULTS, 10_000)).replaceAll("§.", "");
		assertTrue(text.contains("Shafts +30.0M\n"), text);
		assertTrue(text.contains("Vanguard sales +12.0M\n"), text);
		assertTrue(text.contains("Earned +42.0M"), text);
		String detailed = String.join("\n", CoinBreakdown.detailed(stats, null, 0, false, null, 10_000)).replaceAll("§.", "");
		assertTrue(detailed.contains("Vanguard sales +12.0M"), detailed);
		assertTrue(CoinBreakdown.sources(stats, 10_000).stream().anyMatch(s -> s.name().equals("Vanguard sales")));
	}
}
