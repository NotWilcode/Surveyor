package dev.skysurveyor.api.look;

import dev.skysurveyor.looks.Buf;
import dev.skysurveyor.looks.El;

public interface LookAddon {
	long DEFAULT_ENTRY_FADE_IN_MILLIS = 250;
	long DEFAULT_ENTRY_FADE_OUT_MILLIS = 500;

	String id();

	String label();

	String description();

	int[] room(boolean ground);

	Buf paint(El element, int accent, double opacity, long time);

	default long entryFadeInMillis() {
		return DEFAULT_ENTRY_FADE_IN_MILLIS;
	}

	default long entryFadeOutMillis() {
		return DEFAULT_ENTRY_FADE_OUT_MILLIS;
	}

	default boolean drawEntryTitle(LookEntryContext context) {
		return false;
	}
}
