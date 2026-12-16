package dev.skysurveyor.progression;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.skysurveyor.progression.Owned.Answer;
import dev.skysurveyor.progression.Owned.Place;
import dev.skysurveyor.progression.Owned.State;
import dev.skysurveyor.util.Format;

// /sv debug gear: what was found per place and what was never seen. dev tool, chat lines
public final class GearListing {
	private static final List<String> MENU_SLOTS = List.of("necklace", "cloak", "belt", "gloves", "helmet", "chestplate", "leggings", "boots", "pet");

	private GearListing() {
	}

	public static List<String> lines(Gear gear, Upgrades upgrades, long now) {
		List<String> out = new ArrayList<>();
		out.add("§6[Surveyor] Owned gear");
		for (Place p : Place.values()) out.add(place(gear, p, now));
		out.add(menu(gear, now));
		// 12-14, drills in ur inventory or storage
		gear.drills(now).values().forEach(d -> out.add("§eDrill§7 in inventory or storage " + Format.ago(now - d.at()) + ": " + d.item().name()));
		gear.loose(Gear.DEPLOYABLE, now).values()
				.forEach(d -> out.add("§eDeployable§7 in inventory or storage " + Format.ago(now - d.at()) + ": " + d.item().name()));
		// slice 8, the loadout on per place + each ones set
		gear.loadouts().forEach((name, l) -> {
			if (!Gear.fresh(l.at(), now)) return;
			List<String> parts = new ArrayList<>();
			l.set().forEach((slot, item) -> parts.add(item == null ? "no " + slot : item.name()));
			out.add("§eLoadout " + name + "§7 " + Format.ago(now - l.at()) + (l.tree() == null ? "" : ", " + l.tree()) + ": " + String.join(", ", parts));
		});
		out.add(pages(gear, Gear.ACCESSORIES, "Accessory Bag", "items", now));
		out.add(pages(gear, Gear.PETS, "Pets", "pets", now));
		Map<String, Gear.Perk> perks = gear.perks(now);
		out.add("§eHeart of the Mountain§7: " + (perks.isEmpty() ? "not opened" : perks.size() + " perks, " + unlocked(perks) + " unlocked"));
		Gear.Trees trees = gear.trees(now);
		if (trees.shaft() != null) out.add("§7  tree in shafts §f" + trees.shaft() + "§7, tunnels §f" + trees.tunnels());
		long[] ends = gear.hotmEnds(now);
		out.add("§7  top " + (ends[0] > 0 ? Format.ago(now - ends[0]) : "not seen") + ", bottom " + (ends[1] > 0 ? Format.ago(now - ends[1]) : "not seen"));
		Map<String, Gear.Attribute> attributes = gear.attributes(now);
		List<Integer> attrPages = gear.pagesSeen(Gear.ATTRIBUTES, now);
		out.add("§eAttribute Menu§7: " + (attrPages.isEmpty() ? "not opened"
				: "pages " + attrPages + " of " + gear.pageCount(Gear.ATTRIBUTES) + ", " + attributes.size() + " attributes"));
		Owned owned = Owned.of(upgrades, gear);
		for (Place p : Place.values()) {
			Map<String, Answer> all = owned.all(p, now);
			List<String> has = new ArrayList<>();
			List<String> none = new ArrayList<>();
			List<String> unseen = new ArrayList<>();
			all.forEach((id, a) -> {
				Upgrades.Upgrade u = upgrades.get(id);
				if (a.state() == State.HAS) has.add(u.tiers().get(a.have().tier()).name());
				else if (a.state() == State.NONE) none.add(u.name() + (a.have().stats() != null ? " (other)" : ""));
				else unseen.add(u.name());
			});
			String name = p == Place.SHAFT ? "Shaft" : "Tunnels";
			out.add("§e" + name + " upgrades§7: " + has.size() + " have, " + none.size() + " don't, " + unseen.size() + " not seen");
			out.add("§a Have§7: " + String.join(", ", has));
			out.add("§c Don't have§7: " + String.join(", ", none));
			out.add("§8 Not seen§7: " + String.join(", ", unseen));
		}
		return out;
	}

	private static String place(Gear gear, Place p, long now) {
		List<String> parts = new ArrayList<>();
		Gear.Seen drill = gear.slot(p.key + ".drill", now);
		parts.add(drill == null ? "drill not seen" : drill.item().name() + " " + Format.ago(now - drill.at()));
		for (String slot : GearText.ARMOR) {
			Gear.Seen s = gear.slot(p.key + "." + slot, now);
			if (s != null) parts.add(s.item() == null ? "no " + slot : s.item().name());
		}
		Gear.Pet pet = gear.activePet(p.key, now);
		if (pet != null) parts.add("pet " + pet.name() + " " + pet.level());
		Gear.Placed loadout = gear.loadoutAt(p.key, now);
		if (loadout != null) parts.add("loadout " + loadout.name());
		return "§e" + (p == Place.SHAFT ? "Shaft" : "Tunnels") + "§7: " + String.join(", ", parts);
	}

	private static String menu(Gear gear, long now) {
		List<String> parts = new ArrayList<>();
		long at = -1;
		for (String slot : MENU_SLOTS) {
			Gear.Seen s = gear.slot(GearText.MENU + "." + slot, now);
			if (s == null) continue;
			at = Math.max(at, s.at());
			parts.add(s.item() == null ? "no " + slot : s.item().name());
		}
		if (parts.isEmpty()) return "§eStats & Equipment§7: not opened";
		return "§eStats & Equipment§7 " + Format.ago(now - at) + ": " + String.join(", ", parts);
	}

	private static String pages(Gear gear, String menu, String name, String what, long now) {
		List<Integer> seen = gear.pagesSeen(menu, now);
		int of = gear.pageCount(menu);
		int items = gear.pageItems(menu, now).size();
		if (seen.isEmpty() && items == 0) return "§e" + name + "§7: not opened";
		String pages = of == 0 ? "a search only" : "pages " + seen + " of " + of + (gear.whole(menu, now) ? ", all" : "");
		return "§e" + name + "§7: " + pages + ", " + items + " " + what;
	}

	private static int unlocked(Map<String, Gear.Perk> perks) {
		int n = 0;
		for (Gear.Perk p : perks.values()) {
			if (p.level() > 0) n++;
		}
		return n;
	}
}
