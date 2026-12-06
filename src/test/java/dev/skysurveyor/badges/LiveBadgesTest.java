package dev.skysurveyor.badges;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.ObjectContents;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import dev.skysurveyor.settings.BadgeSettings.Placement;
import dev.skysurveyor.util.TextUtil;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

// rec 11-08 line rebuilt as hypixel sends it, a piece per style
class LiveBadgesTest {
	private final LiveBadges badges = new LiveBadges(() -> Placement.AFTER);
	private final LiveBadges front = new LiveBadges();
	private final LiveBadges beforeName = new LiveBadges(() -> Placement.BEFORE_NAME);

	private static MutableComponent prinsesLine(String name) {
		Style card = Style.EMPTY.withHoverEvent(new HoverEvent.ShowText(Component.literal("SkyBlock Level"))).withClickEvent(new ClickEvent.RunCommand("/socialoptions " + name));
		return Component.empty()
				.append(Component.literal("[").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("338").withStyle(ChatFormatting.LIGHT_PURPLE))
				.append(Component.literal("] ").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("α ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal("[MVP").setStyle(card.withColor(ChatFormatting.AQUA)))
				.append(Component.literal("+").setStyle(card.withColor(ChatFormatting.GREEN)))
				.append(Component.literal("] " + name).setStyle(card.withColor(ChatFormatting.AQUA)))
				.append(Component.literal(": fiesta flask").withStyle(ChatFormatting.WHITE));
	}

	private static List<Component> parts(Component component) {
		List<Component> out = new ArrayList<>(List.of(component));
		for (Component sibling : component.getSiblings()) out.addAll(parts(sibling));
		return out;
	}

	@Test
	void badgeInGreyBracketsAfterTheNameAndStylesStay() {
		Component line = prinsesLine("Prinses");
		Component out = badges.decorate(line);
		// empty fallback, plain text only gains " [ ]"
		assertEquals("[338] α [MVP+] Prinses [ ]: fiesta flask", out.getString());
		assertEquals(TextUtil.toLegacy(line).replace("Prinses§f:", "Prinses§r §8[§f\uFFFC§f §8]§f:"), TextUtil.toLegacy(out));
		assertEquals(TextUtil.hoverTexts(line).getFirst(), TextUtil.hoverTexts(out).getFirst());
		List<Component> flat = parts(out);
		Component badge = flat.stream().filter(c -> c.getContents() instanceof ObjectContents).findFirst().orElseThrow();
		// "[" holds the icons as siblings
		Component open = flat.get(flat.indexOf(badge) - 1);
		assertEquals("[", ((PlainTextContents) open.getContents()).text());
		// dark grey
		assertEquals(0x555555, open.getStyle().getColor().getValue());
		assertEquals(badge.getStyle().getHoverEvent(), open.getStyle().getHoverEvent());
		Component gap = flat.get(flat.indexOf(badge) + 1);
		assertEquals("skysurveyor:gap", gap.getStyle().getFont().toString().replaceAll(".*\\[id=(.*)\\]", "$1"));
		AtlasSprite sprite = assertInstanceOf(AtlasSprite.class, ((ObjectContents) badge.getContents()).contents());
		assertEquals("minecraft:items", sprite.atlas().toString());
		assertEquals("minecraft:item/spyglass", sprite.sprite().toString());
		assertEquals(0xFFFFFF, badge.getStyle().getColor().getValue());
		HoverEvent.ShowText hover = assertInstanceOf(HoverEvent.ShowText.class, badge.getStyle().getHoverEvent());
		assertEquals("§cSurveyor Developer\n§7Makes the Surveyor mod.\n\n§8Badge from Surveyor\n\n§c§lSPECIAL BADGE", hover.value().getString());
		// players click event stays on the name, not on the badge
		assertEquals(null, badge.getStyle().getClickEvent());
	}

	@Test
	void legacyStringLineKeepsItsColourAfterTheBadge() {
		Component out = badges.decorate(Component.literal("§8[§d338§8] §7α §b[MVP§a+§b] Prinses§f: fiesta flask"));
		List<String> pieces = new ArrayList<>();
		out.visit((style, text) -> {
			pieces.add(text);
			return Optional.empty();
		}, Style.EMPTY);
		assertEquals(List.of("§8[§d338§8] §7α §b[MVP§a+§b] Prinses", " ", "[", "￼", " ", "]", "§b§f: fiesta flask"), pieces);
	}

	@Test
	void othersAndGameTextComeBackUntouched() {
		Component other = prinsesLine("TunnelRat42");
		assertSame(other, badges.decorate(other));
		Component game = Component.literal("WOW! You found a Glacite Mineshaft portal!");
		assertSame(game, badges.decorate(game));
		Component translated = Component.translatable("chat.type.text", "Prinses", "hi");
		assertSame(translated, badges.decorate(translated));
	}

	@Test
	void tabNameGetsTheBadgeAfterHypixelsSymbol() {
		// team formatted entry: prefix, name, suffix (rec 11-08)
		Component line = Component.empty().withStyle(ChatFormatting.AQUA)
				.append(Component.literal("§8[§d338§8] §b"))
				.append(Component.literal("Prinses"))
				.append(Component.literal(" §7α"));
		Component out = badges.decorateTab(line);
		assertEquals("§8[§d338§8] §bPrinses §7α [ ]", out.getString());
		assertEquals(TextUtil.toLegacy(line) + "§r §8[§f\uFFFC§f §8]", TextUtil.toLegacy(out));
		Component plain = Component.literal("§8[§d338§8] §bPrinses §6§l⸕");
		assertEquals("§8[§d338§8] §bPrinses §6§l⸕ [ ]", badges.decorateTab(plain).getString());
		// chat finder never runs on tab lines + other way round
		assertSame(plain, badges.decorate(plain));
		Component other = Component.literal("§8[§5393§8] §bTunnelRat42 §b§lᛝ§7♲");
		assertSame(other, badges.decorateTab(other));
	}

	@Test
	void nametagByUuidAndLearnsTheName() {
		UUID prinses = UUID.fromString("a50427ae-48e9-4dfa-b44e-f2814d58eda0");
		// team prefix + name, like Player.getDisplayName builds it
		Component tag = Component.empty().withStyle(ChatFormatting.AQUA).append(Component.literal("[MVP§a+§b] ")).append(Component.literal("Koningin"));
		Component out = badges.decorateNametag(tag, prinses, "Koningin");
		assertEquals("[MVP§a+§b] Koningin [ ]", out.getString());
		// learned: chat follows the new name, the old one is dropped
		assertEquals("[338] α [MVP+] Koningin [ ]: fiesta flask", badges.decorate(prinsesLine("Koningin")).getString());
		Component old = prinsesLine("Prinses");
		assertSame(old, badges.decorate(old));
		// other uuid, same text = no badge
		assertSame(tag, badges.decorateNametag(tag, UUID.randomUUID(), "Koningin"));
		// always at the end, name in the tag or not
		assertEquals("??? [ ]", badges.decorateNametag(Component.literal("???"), prinses, "Koningin").getString());
		assertNull(badges.decorateNametag(null, prinses, "Koningin"));
	}

	@Test
	void loreLinesCopied() {
		Component seller = Component.literal("§7Seller: §b[MVP§a+§b] Prinses");
		Component other = Component.literal("§7Seller: §a[VIP] TunnelRat42");
		Component name = Component.literal("§6Divan's Drill");
		List<Component> in = List.of(name, seller, other);
		List<Component> lines = badges.decorateLore(in);
		assertSame(seller, in.get(1), "game's list untouched");
		assertSame(name, lines.get(0));
		assertEquals("§7Seller: §b[MVP§a+§b] Prinses [ ]", lines.get(1).getString());
		assertSame(other, lines.get(2));
		List<Component> none = List.of(name, other);
		assertSame(none, badges.decorateLore(none));
	}

	@Test
	void sameLineTwiceIsTheSameObject() {
		Placement[] place = {Placement.AFTER};
		LiveBadges memo = new LiveBadges(() -> place[0]);
		Component tab = Component.literal("§8[§d338§8] §bPrinses §7α");
		Component first = memo.decorateTab(tab);
		assertSame(first, memo.decorateTab(Component.literal("§8[§d338§8] §bPrinses §7α")));
		Component npc = Component.literal("Goblin ");
		assertSame(npc, memo.decorateTab(npc));
		Component npcAgain = Component.literal("Goblin ");
		assertSame(npcAgain, memo.decorateTab(npcAgain), "callers own object when unchanged");
		place[0] = Placement.FRONT;
		assertEquals("[ ] §8[§d338§8] §bPrinses §7α", memo.decorateTab(tab).getString());
	}

	@Test
	void twoRolesShareOneBracketPair() {
		BadgeList.Holder gus = new BadgeList.Holder(UUID.randomUUID(), "Glacite_Gus", List.of(Role.CONTRIBUTOR, Role.RESPECTED_MINER), null);
		Component out = LiveBadges.badges(gus);
		assertEquals("[  ]", out.getString());
		assertEquals(2, parts(out).stream().filter(c -> c.getContents() instanceof ObjectContents).count());
	}

	@Test
	void frontByDefault() {
		assertEquals("[ ] [338] α [MVP+] Prinses: fiesta flask", front.decorate(prinsesLine("Prinses")).getString());
		assertEquals("[ ] §8[§d338§8] §7α §b[MVP§a+§b] Prinses§f: fiesta flask",
				front.decorate(Component.literal("§8[§d338§8] §7α §b[MVP§a+§b] Prinses§f: fiesta flask")).getString());
		// in front of the channel too (mockup v4 D)
		assertEquals("[ ] §2Guild > §b[MVP§a+§b] Prinses §3[Officer]§f: hi",
				front.decorate(Component.literal("§2Guild > §b[MVP§a+§b] Prinses §3[Officer]§f: hi")).getString());
		assertEquals("[ ] §8[§d338§8] §bPrinses §7α", front.decorateTab(Component.literal("§8[§d338§8] §bPrinses §7α")).getString());
		// menus: in front of rank + name, not the whole line
		List<Component> lines = front.decorateLore(List.of(Component.literal("§7Seller: §b[MVP§a+§b] Prinses"),
				Component.literal("§r §bPrinses§f: §eArcher§b (§e37§b)")));
		assertEquals("§7Seller: [ ] §7§b[MVP§a+§b] Prinses", lines.get(0).getString());
		assertEquals("§r [ ] §bPrinses§f: §eArcher§b (§e37§b)", lines.get(1).getString());
		UUID prinses = UUID.fromString("a50427ae-48e9-4dfa-b44e-f2814d58eda0");
		Component tag = Component.empty().withStyle(ChatFormatting.AQUA).append(Component.literal("[MVP§a+§b] ")).append(Component.literal("Prinses"));
		assertEquals("[ ] [MVP§a+§b] Prinses", front.decorateNametag(tag, prinses, "Prinses").getString());
	}

	@Test
	void beforeTheName() {
		Component out = beforeName.decorate(prinsesLine("Prinses"));
		assertEquals("[338] α [MVP+] [ ] Prinses: fiesta flask", out.getString());
		// players click event stays on the name
		assertEquals(TextUtil.hoverTexts(prinsesLine("Prinses")).getFirst(), TextUtil.hoverTexts(out).getFirst());
		assertEquals("§8[§d338§8] [ ] §8§bPrinses §7α", beforeName.decorateTab(Component.literal("§8[§d338§8] §bPrinses §7α")).getString());
		List<Component> lines = beforeName.decorateLore(List.of(Component.literal("§7Seller: §b[MVP§a+§b] Prinses")));
		assertEquals("§7Seller: §b[MVP§a+§b] [ ] §bPrinses", lines.get(0).getString());
		UUID prinses = UUID.fromString("a50427ae-48e9-4dfa-b44e-f2814d58eda0");
		Component tag = Component.empty().withStyle(ChatFormatting.AQUA).append(Component.literal("[MVP§a+§b] ")).append(Component.literal("Prinses"));
		assertEquals("[MVP§a+§b] [ ] Prinses", beforeName.decorateNametag(tag, prinses, "Prinses").getString());
		// name not in the tag = front
		assertEquals("[ ] ???", beforeName.decorateNametag(Component.literal("???"), prinses, "Prinses").getString());
	}

	// rec 12-04 on a co-op island as a guest, other names made up
	@Test
	void islandMembersOnlyUnderTheIslandHeader() {
		Component header = Component.literal("§r           §b§lIsland");
		assertSame(header, badges.decorateTab(header));
		assertEquals("§aPrinses [ ]", badges.decorateTab(Component.literal("§aPrinses")).getString());
		Component offline = Component.literal("§bMole22 §7(Offline 12d§7)");
		assertSame(offline, badges.decorateTab(offline));
		assertEquals("§bPrinses §7(Offline 35d+§7) [ ]", badges.decorateTab(Component.literal("§bPrinses §7(Offline 35d+§7)")).getString());
		badges.decorateTab(Component.literal(""));
		// real players raw entry, section ended at the blank row
		Component raw = Component.literal("§0Prinses");
		assertSame(raw, badges.decorateTab(raw));
		Component fresh = Component.literal("§rPrinses");
		assertSame(fresh, badges.decorateTab(fresh));
		front.decorateTab(header);
		assertEquals("[ ] §aPrinses", front.decorateTab(Component.literal("§aPrinses")).getString());
	}

	// a sprite another mod put in the line, made up. hypixels emblem is plain text (U+E102, event emblem)
	@Test
	void emblemThatIsntText() {
		Component emblem = Component.object(new AtlasSprite(AtlasIds.ITEMS, Identifier.parse("minecraft:item/red_banner")), Component.literal("\uE102"))
				.withStyle(ChatFormatting.RED);
		Component line = Component.empty().append(Component.literal("§8[§d342§8] ")).append(emblem)
				.append(Component.literal(" §6[MVP§5++§6] Prinses§f: now you see?"));
		Component out = badges.decorate(line);
		assertEquals(2, parts(out).stream().filter(c -> c.getContents() instanceof ObjectContents).count());
		assertSame(emblem.getContents(), parts(out).stream().filter(c -> c.getContents() instanceof ObjectContents).findFirst().orElseThrow().getContents());
		assertEquals("[342] \uFFFC [MVP++] Prinses [\uFFFC ]: now you see?", TextUtil.toLegacy(out).replaceAll("§.", ""));
		// front: badge before the level, emblem stays
		assertEquals(2, parts(front.decorate(line)).stream().filter(c -> c.getContents() instanceof ObjectContents).count());
	}

	// rec 12-06 visiting: the owner loaded w/ a level, the other members bare after it, me under Guests
	@Test
	void membersAfterALevelledOneAndGuests() {
		badges.decorateTab(Component.literal("§r           §b§lIsland"));
		assertEquals("§8[§5394§8] §bMole22 §f", badges.decorateTab(Component.literal("§8[§5394§8] §bMole22 §f")).getString());
		assertEquals("§bPrinses [ ]", badges.decorateTab(Component.literal("§bPrinses")).getString());
		badges.decorateTab(Component.literal(""));
		badges.decorateTab(Component.literal("§r          §5§lGuests §f(1)"));
		assertEquals("§8[§d342§8] §6Prinses §a[✌] [ ]", badges.decorateTab(Component.literal("§8[§d342§8] §6Prinses §a[✌]")).getString());
		// raw entry after the blank row stays bare
		Component raw = Component.literal("§0Prinses");
		assertSame(raw, badges.decorateTab(raw));
	}

	// rec 12-04 /fl as one message, other names made up
	@Test
	void friendsListLineByLine() {
		String list = "§9§m-----------------------------------------------------§9\n§9                           §6Friends (Page 1 of 4) §e§l>>§9\n"
				+ "§9§bMole22 §eis currently Busy§9\n§9§aPrinses §eis in SkyBlock - Garden§9\n§9§bTunnelRat42 §cis currently offline§9\n"
				+ "§9§aprinses §cis currently offline§9\n§9§m-----------------------------------------------------";
		Component out = badges.decorate(Component.literal(list));
		// each bit after a badge starts w/ the codes it had
		assertEquals(list.replace("§aPrinses ", "§aPrinses [ ]§a ").replace("§aprinses ", "§aprinses [ ]§a "), out.getString());
		assertEquals(2, parts(out).stream().filter(c -> c.getContents() instanceof ObjectContents).count());
		assertEquals(list.replace("§9§aPrinses", "[ ] §9§9§aPrinses").replace("§9§aprinses", "[ ] §9§9§aprinses"),
				front.decorate(Component.literal(list)).getString());
		// no header = no list
		Component loose = Component.literal("§aPrinses §eis in SkyBlock - Garden");
		assertSame(loose, badges.decorate(loose));
	}
}
