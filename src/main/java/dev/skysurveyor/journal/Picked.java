package dev.skysurveyor.journal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// rows picked w/ the right button: drag, ctrl, shift. keys = session ids or shaft entry times, so a sort or rebuild keeps them
public final class Picked<K> {
	// what a plain click (no drag, no ctrl or shift) did
	public enum Click {
		// a drag or a ctrl/shift click, already applied
		NONE,
		// there was a pick, now cleared
		CLEARED,
		// nothing picked, the caller decides
		EMPTY
	}

	private Set<K> keys = new LinkedHashSet<>();
	private Set<K> base = new LinkedHashSet<>();
	private K anchor;
	private K from;
	private boolean down;
	private boolean moved;
	private boolean modified;
	// ctrl from a picked row takes away
	private boolean erase;

	public Set<K> keys() {
		return Set.copyOf(keys);
	}

	public boolean contains(K key) {
		return keys.contains(key);
	}

	public boolean isEmpty() {
		return keys.isEmpty();
	}

	public int size() {
		return keys.size();
	}

	public boolean dragging() {
		return down;
	}

	public void clear() {
		keys = new LinkedHashSet<>();
		anchor = null;
		down = false;
	}

	// order = the rows as shown
	public void down(K key, boolean ctrl, boolean shift, List<K> order) {
		down = true;
		moved = false;
		modified = ctrl || shift;
		erase = false;
		from = key;
		base = ctrl ? new LinkedHashSet<>(keys) : new LinkedHashSet<>();
		if (shift) {
			boolean anchored = anchor != null && order.contains(anchor);
			keys = with(base, anchored ? range(anchor, key, order) : List.of(key));
			if (anchored) from = anchor;
			else anchor = key;
			return;
		}
		if (ctrl) {
			erase = keys.remove(key);
			if (!erase) keys.add(key);
			base = new LinkedHashSet<>(keys);
			base.remove(key);
			anchor = key;
		}
		// plain: nothing changes till it moves, a click may clear
	}

	// mouse over another row while down
	public void over(K key, List<K> order) {
		if (!down || key == null || !moved && key.equals(from)) return;
		moved = true;
		List<K> range = range(from, key, order);
		keys = erase ? without(base, range) : with(base, range);
		anchor = from;
	}

	public Click up() {
		if (!down) return Click.NONE;
		down = false;
		if (moved || modified) return Click.NONE;
		if (keys.isEmpty()) return Click.EMPTY;
		clear();
		return Click.CLEARED;
	}

	public void pickOne(K key) {
		keys = new LinkedHashSet<>(List.of(key));
		anchor = key;
	}

	// a day row or ctrl+a: the whole lot, ctrl adds it
	public void pickAll(Collection<K> all, boolean ctrl) {
		keys = ctrl ? with(keys, all) : new LinkedHashSet<>(all);
		anchor = null;
	}

	// rows gone after a rebuild
	public void retain(Collection<K> existing) {
		keys.retainAll(existing);
		if (anchor != null && !existing.contains(anchor)) anchor = null;
	}

	private static <K> List<K> range(K a, K b, List<K> order) {
		int i = order.indexOf(a);
		int j = order.indexOf(b);
		if (i < 0 || j < 0) return j < 0 ? List.of() : List.of(b);
		return new ArrayList<>(order.subList(Math.min(i, j), Math.max(i, j) + 1));
	}

	private static <K> Set<K> with(Set<K> base, Collection<K> more) {
		Set<K> out = new LinkedHashSet<>(base);
		out.addAll(more);
		return out;
	}

	private static <K> Set<K> without(Set<K> base, Collection<K> less) {
		Set<K> out = new LinkedHashSet<>(base);
		out.removeAll(less);
		return out;
	}
}
