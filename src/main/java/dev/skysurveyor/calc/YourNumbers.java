package dev.skysurveyor.calc;

import java.util.EnumMap;
import java.util.Map;

// spawnGem = gem code u mine most in tunnels, null = none
// fiesta = numbers per state, numbers has the one in use
// layouts: id -> its efficiency, empty = one efficiency for all
// speed = mining speed the ticks w/o own shafts came from, null = not known (math screen)
// level = ur efficiency vs the routes, the presets are scaled by it. null = no layout w/ a card
public record YourNumbers(Map<NumberId, Num> numbers, String spawnGem, PerState fiesta, Map<String, LayoutNum> layouts, Speed speed, Num level) {
	public enum Source {
		TRACKED(Mark.TRACKED),
		// typed
		SET(Mark.SET),
		// calculator.txt, nothing tracked yet
		START(Mark.START),
		CALCULATED(Mark.CALCULATED);

		private final Mark mark;

		Source(Mark mark) {
			this.mark = mark;
		}

		public Mark mark() {
			return mark;
		}
	}

	// tracked kept when typed over. basis = shafts, spawns or corpses
	// detail = how it was worked out, null = nothing more to say
	public record Num(double value, Source source, Double tracked, int basis, String basisText, Detail detail) {
		public Num(double value, Source source, Double tracked, int basis, String basisText) {
			this(value, source, tracked, basis, basisText, null);
		}

		public Num withDetail(Detail value) {
			return new Num(this.value, source, tracked, basis, basisText, value);
		}

		// "1 shaft"
		public String unit() {
			String unit = basisText == null ? "" : basisText;
			return basis == 1 && unit.endsWith("s") ? unit.substring(0, unit.length() - 1) : unit;
		}

		// null = not mixed (any more)
		public Mixed mixed() {
			return detail instanceof Mixed m ? m : null;
		}

		// null = no shafts cold enough, or not freeze after
		public FreezeClock.Prior cold() {
			return detail instanceof Cold c ? c.prior() : null;
		}
	}

	public sealed interface Detail permits Mixed, Open, Cold {
	}

	// own count (basis) of full, start fills the rest (your-numbers-design.md 4.5). kept when typed over
	public record Mixed(double start, int full) implements Detail {
		// the mix, also when typed over = what undo gives
		public double value(Num num) {
			return Learner.mix(num.tracked(), num.basis(), full, start);
		}
	}

	// the shafts behind freeze after
	public record Cold(FreezeClock.Prior prior) implements Detail {
	}

	// efficiency on the layouts own gem ticks, like the hud shows in it
	// weight = share of that gems shafts. seen of gemShafts, every shaft u have
	// route = own blocks till the route is done, 0 = no limit
	// preset = the routes simulated efficiency at ur ticks, null = no card
	public record LayoutNum(Num efficiency, Num route, double weight, int seen, int gemShafts, Double preset) {
		public LayoutNum(Num efficiency, Num route, double weight, int seen, int gemShafts) {
			this(efficiency, route, weight, seen, gemShafts, null);
		}

		public LayoutNum(Num efficiency, double weight, int seen, int gemShafts) {
			this(efficiency, new Num(0, Source.CALCULATED, null, 0, null), weight, seen, gemShafts);
		}
	}

	// num = the middle. low..high = what ur ticks allow (low not in it), high infinite = no top (4 ticks)
	public record Speed(Num num, double low, double high) {
		// starting value, no range
		public Speed(Num num) {
			this(num, num.value(), num.value());
		}
	}

	// calculated ticks that differ at the 2 ends of ur speed (your-numbers-design.md 4.4)
	// fast = count at the top of ur speed, slow = at the bottom
	public record Open(int fast, int slow) implements Detail {
		// "9 or 10"
		public String text() {
			return slow - fast == 1 ? fast + " or " + slow : fast + " to " + slow;
		}

		// "Mine one Topaz shaft to know"
		public static String gems(NumberId id) {
			return switch (id) {
				case TICKS_4000 -> "Jasper or BP9";
				case TICKS_3000 -> "BP7";
				case TICKS_3500 -> "Topaz";
				default -> "Ruby";
			};
		}
	}

	// from = scaled from (calculated). pool = pre-fiesta shafts (tracked)
	public record StateNum(Num num, Fiesta.State from, boolean pool) {
	}

	// now null = fiesta unknown, all shafts together
	public record PerState(Fiesta.State now, Map<NumberId, Map<Fiesta.State, StateNum>> states) {
		public static final PerState NONE = new PerState(null, Map.of());

		// null = not per state
		public Map<Fiesta.State, StateNum> of(NumberId id) {
			return states.get(id);
		}

		// in use + scaled from another of the players states
		boolean scaled(NumberId id) {
			Map<Fiesta.State, StateNum> byState = states.get(id);
			return now != null && byState != null && byState.get(now) != null && byState.get(now).from() != null;
		}
	}

	public YourNumbers {
		numbers = Map.copyOf(new EnumMap<>(numbers));
		if (fiesta == null) fiesta = PerState.NONE;
		layouts = layouts == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(layouts));
	}

	public YourNumbers(Map<NumberId, Num> numbers, String spawnGem, PerState fiesta, Map<String, LayoutNum> layouts, Speed speed) {
		this(numbers, spawnGem, fiesta, layouts, speed, null);
	}

	public YourNumbers(Map<NumberId, Num> numbers, String spawnGem) {
		this(numbers, spawnGem, PerState.NONE, Map.of(), null);
	}

	public YourNumbers(Map<NumberId, Num> numbers, String spawnGem, PerState fiesta) {
		this(numbers, spawnGem, fiesta, Map.of(), null);
	}

	public YourNumbers withLayouts(Map<String, LayoutNum> value, Num level) {
		return new YourNumbers(numbers, spawnGem, fiesta, value, speed, level);
	}

	public YourNumbers withLayouts(Map<String, LayoutNum> value) {
		return withLayouts(value, level);
	}

	public YourNumbers withSpeed(Speed value) {
		return new YourNumbers(numbers, spawnGem, fiesta, layouts, value, level);
	}

	public YourNumbers withNum(NumberId id, Num num) {
		Map<NumberId, Num> map = new EnumMap<>(numbers);
		map.put(id, num);
		return new YourNumbers(map, spawnGem, fiesta, layouts, speed, level);
	}

	public Num num(NumberId id) {
		return numbers.get(id);
	}

	// null = settled, typed or tracked
	public Open open(NumberId id) {
		Num num = num(id);
		return speed == null || num.source() != Source.CALCULATED || !(num.detail() instanceof Open open) ? null : open;
	}

	// the level for this layout, null = no card
	public Num level(LayoutNum layout) {
		return layout.preset() == null ? null : level;
	}

	// the route as it counts for u, null = no card
	public Double scaled(LayoutNum layout) {
		return Layouts.scaled(layout.preset(), level(layout));
	}

	public double get(NumberId id) {
		return numbers.get(id).value();
	}

	// own pace, so a verdict means something (calculator-design.md)
	// any gems ticks, rest scale from them like on the guide tab
	public boolean ownPace() {
		return own(NumberId.EFFICIENCY) && (own(NumberId.GEMS_PER_BLOCK) || fiesta.scaled(NumberId.GEMS_PER_BLOCK))
				&& (own(NumberId.TICKS_4000) || own(NumberId.TICKS_3500) || own(NumberId.TICKS_3000) || own(NumberId.TICKS_2500));
	}

	private boolean own(NumberId id) {
		Source source = num(id).source();
		return source == Source.TRACKED || source == Source.SET;
	}

	public static NumberId ticksOf(int strength) {
		return switch (strength) {
			case 4000 -> NumberId.TICKS_4000;
			case 3500 -> NumberId.TICKS_3500;
			case 3000 -> NumberId.TICKS_3000;
			case 2500 -> NumberId.TICKS_2500;
			default -> throw new IllegalArgumentException("No ticks number for strength " + strength);
		};
	}
}
