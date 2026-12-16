package dev.skysurveyor.settings;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;

import dev.skysurveyor.calc.NumberId;
import dev.skysurveyor.util.Format;

public sealed interface Setting permits Setting.Choice, Setting.Number, Setting.Toggle, Setting.Action {
	String name();

	String description();

	// one line under the name, same whatever the pick
	String line(Settings settings);

	boolean isDefault(Settings settings);

	Settings reset(Settings settings);

	String defaultText();

	// null = always used
	Unused unusedWhen();

	// null = used. dimmed, still editable
	default String unused(Settings settings) {
		Unused rule = unusedWhen();
		return rule != null && rule.why() != null && rule.when().test(settings) ? rule.why() : null;
	}

	// folds away under its parent
	default boolean folded(Settings settings) {
		Unused rule = unusedWhen();
		return rule != null && rule.fold() && rule.when().test(settings);
	}

	default boolean isChild() {
		return unusedWhen() != null && unusedWhen().fold();
	}

	default List<String> searchText() {
		return List.of(name(), description());
	}

	// case + spaces dont matter, empty matches all
	default boolean matches(String query) {
		String q = query.strip().toLowerCase(Locale.ROOT);
		if (q.isEmpty()) return true;
		for (String text : searchText()) {
			if (text.toLowerCase(Locale.ROOT).contains(q)) return true;
		}
		return false;
	}

	// rgb null = no colour square
	record Option<T>(T value, String label, String tip, Integer rgb) {
		public Option(T value, String label, String tip) {
			this(value, label, tip, null);
		}
	}

	// fold = sits under its parent, hidden while when. why null = fold only, never dimmed
	record Unused(Predicate<Settings> when, String why, boolean fold) {
		public Unused(Predicate<Settings> when, String why) {
			this(when, why, false);
		}
	}

	// rgb, same row as the toggle
	record Swatch(String name, ToIntFunction<Settings> get, BiFunction<Settings, Integer, Settings> set) {
	}

	record Choice<T>(String name, String description, List<Option<T>> options, Function<Settings, T> get,
			BiFunction<Settings, T, Settings> set, Unused unusedWhen) implements Setting {
		public Choice(String name, String description, List<Option<T>> options, Function<Settings, T> get,
				BiFunction<Settings, T, Settings> set) {
			this(name, description, options, get, set, null);
		}

		public boolean isDefault(Settings settings) {
			return get.apply(settings).equals(get.apply(Settings.DEFAULTS));
		}

		public Settings reset(Settings settings) {
			return set.apply(settings, get.apply(Settings.DEFAULTS));
		}

		public boolean isDefault(Option<T> option) {
			return option.value().equals(get.apply(Settings.DEFAULTS));
		}

		public String defaultText() {
			T value = get.apply(Settings.DEFAULTS);
			return options.stream().filter(o -> o.value().equals(value)).map(Option::label).findFirst().orElse(String.valueOf(value));
		}

		// option tips are in the side panel + dropdown
		public String line(Settings settings) {
			return description;
		}

		public List<String> searchText() {
			List<String> text = new ArrayList<>(List.of(name, description));
			options.forEach(o -> text.add(o.label()));
			return text;
		}
	}

	// slider = whole steps of step, no text box
	record Number(String name, String description, String line, String unit, double min, double max, ToDoubleFunction<Settings> get,
			BiFunction<Settings, Double, Settings> set, Unused unusedWhen, double step) implements Setting {
		public static final String COINS = " coins";

		public Number(String name, String description, String line, String unit, double min, double max, ToDoubleFunction<Settings> get,
				BiFunction<Settings, Double, Settings> set, Unused unusedWhen) {
			this(name, description, line, unit, min, max, get, set, unusedWhen, 0);
		}

		public boolean slider() {
			return step > 0;
		}

		public Number(String name, String description, String line, String unit, double min, double max, ToDoubleFunction<Settings> get,
				BiFunction<Settings, Double, Settings> set) {
			this(name, description, line, unit, min, max, get, set, null);
		}

		public String line(Settings settings) {
			return line;
		}

		public List<String> searchText() {
			return List.of(name, description, line);
		}

		public boolean isDefault(Settings settings) {
			return get.applyAsDouble(settings) == get.applyAsDouble(Settings.DEFAULTS);
		}

		public Settings reset(Settings settings) {
			return set.apply(settings, get.applyAsDouble(Settings.DEFAULTS));
		}

		public String defaultText() {
			return format(get.applyAsDouble(Settings.DEFAULTS)) + unit;
		}

		// null = not a number in range. comma ok for eu keyboards
		public Double parse(String text) {
			// "750,000" is 750k here, not 750
			if (COINS.equals(unit)) {
				Double value = NumberId.coins(text);
				return value != null && Double.isFinite(value) && value >= min && value <= max ? value : null;
			}
			String t = text.strip().replace(',', '.');
			// plain digits only, parseDouble takes 1d, 1e1, 0x1p1 lol
			if (!t.matches("\\d+(\\.\\d*)?|\\.\\d+")) return null;
			try {
				double value = Double.parseDouble(t);
				return Double.isFinite(value) && value >= min && value <= max ? value : null;
			} catch (NumberFormatException e) {
				return null;
			}
		}

		public static String format(double value) {
			return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
		}
	}

	// swatch null = no colour. beside null = no number on the row (a plain Number, its name is the label). panel null = no Edit
	// pick null = no dropdown on the row
	record Toggle(String name, String description, String line, Predicate<Settings> get,
			BiFunction<Settings, Boolean, Settings> set, Unused unusedWhen, Swatch swatch, Number beside, String panel, Choice<?> pick)
			implements Setting {
		public Toggle(String name, String description, String line, Predicate<Settings> get,
				BiFunction<Settings, Boolean, Settings> set, Unused unusedWhen, Swatch swatch, Number beside, String panel) {
			this(name, description, line, get, set, unusedWhen, swatch, beside, panel, null);
		}

		public Toggle(String name, String description, String line, Predicate<Settings> get,
				BiFunction<Settings, Boolean, Settings> set, Unused unusedWhen, Swatch swatch, Number beside) {
			this(name, description, line, get, set, unusedWhen, swatch, beside, null);
		}

		public Toggle(String name, String description, String line, Predicate<Settings> get,
				BiFunction<Settings, Boolean, Settings> set) {
			this(name, description, line, get, set, null, null, null);
		}

		public Toggle(String name, String description, String line, Predicate<Settings> get,
				BiFunction<Settings, Boolean, Settings> set, Unused unusedWhen) {
			this(name, description, line, get, set, unusedWhen, null, null);
		}

		public Toggle(String name, String description, String line, Predicate<Settings> get,
				BiFunction<Settings, Boolean, Settings> set, Unused unusedWhen, Swatch swatch) {
			this(name, description, line, get, set, unusedWhen, swatch, null);
		}

		public String line(Settings settings) {
			return line;
		}

		public List<String> searchText() {
			List<String> text = new ArrayList<>(List.of(name, description, line));
			if (beside != null) text.add(beside.name());
			if (pick != null) text.addAll(pick.searchText());
			return text;
		}

		public boolean isDefault(Settings settings) {
			return get.test(settings) == get.test(Settings.DEFAULTS) && (beside == null || beside.isDefault(settings))
					&& (pick == null || pick.isDefault(settings))
					&& (swatch == null || swatch.get().applyAsInt(settings) == swatch.get().applyAsInt(Settings.DEFAULTS));
		}

		public Settings reset(Settings settings) {
			Settings reset = set.apply(settings, get.test(Settings.DEFAULTS));
			if (beside != null) reset = beside.reset(reset);
			if (pick != null) reset = pick.reset(reset);
			return swatch == null ? reset : swatch.set().apply(reset, swatch.get().applyAsInt(Settings.DEFAULTS));
		}

		public String defaultText() {
			String onOff = get.test(Settings.DEFAULTS) ? "On" : "Off";
			if (beside != null) onOff += ", " + beside.name() + " " + beside.defaultText();
			if (pick != null) onOff += ", " + pick.name() + " " + pick.defaultText();
			return swatch == null ? onOff : onOff + ", " + Format.hex(swatch.get().applyAsInt(Settings.DEFAULTS));
		}
	}

	// a button, not a saved value. id picks what it does
	record Action(String id, String name, String description, String line, String button) implements Setting {
		public String line(Settings settings) {
			return line;
		}

		public boolean isDefault(Settings settings) {
			return true;
		}

		public Settings reset(Settings settings) {
			return settings;
		}

		public String defaultText() {
			return "";
		}

		public Unused unusedWhen() {
			return null;
		}

		public List<String> searchText() {
			return List.of(name, description, line, button);
		}
	}
}
