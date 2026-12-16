package dev.skysurveyor.money;

import java.util.Set;

import dev.skysurveyor.journal.JournalEntry;
import dev.skysurveyor.util.KeptIds;

// shafts left out of the money (excluded.json), immutable so any thread reads it
// key = enteredAt: set once on entry, never rewritten, 2 shafts cant share a ms
// money sums leave them out in SessionMoney only, a shafts own coins (row, detail, toast) dont
public final class Excluded {
	public static final String FILE = "excluded.json";
	private static final String KEY = "shafts";
	public static final Excluded NONE = new Excluded(KeptIds.none(KEY));

	private final KeptIds shafts;

	private Excluded(KeptIds shafts) {
		this.shafts = shafts;
	}

	public static Excluded of(Set<Long> enteredAt) {
		return new Excluded(KeptIds.none(KEY).with(enteredAt));
	}

	public boolean has(JournalEntry entry) {
		return shafts.has(entry.enteredAt());
	}

	public boolean isEmpty() {
		return shafts.isEmpty();
	}

	public Set<Long> shafts() {
		return shafts.ids();
	}

	// exit null = still inside, outside mining isnt a JournalEntry at all
	public static boolean canExclude(JournalEntry entry) {
		return entry != null && entry.exit() != null;
	}

	// same if it cant be excluded
	public Excluded toggle(JournalEntry entry) {
		if (!canExclude(entry)) return this;
		return new Excluded(shafts.toggle(entry.enteredAt()));
	}

	// throws on a broken file
	public static Excluded fromJson(String text) {
		KeptIds read = KeptIds.fromJson(KEY, text);
		return read == null ? NONE : new Excluded(read);
	}

	public String toJson() {
		return shafts.toJson();
	}
}
