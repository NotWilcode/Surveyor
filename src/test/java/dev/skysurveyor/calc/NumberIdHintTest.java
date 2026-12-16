package dev.skysurveyor.calc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;

// the hover on a box it couldnt read shows these, so they must parse
class NumberIdHintTest {
	@Test
	void hintExamplesParse() {
		assertNotNull(NumberId.SPAWN.parse("1:44"));
		assertNotNull(NumberId.SPAWN.parse("104"));
		assertNotNull(NumberId.SPAWN.parse("1m 44s"));
		assertNotNull(NumberId.FREEZE.parse("12:40"));
		assertNotNull(NumberId.FREEZE.parse("12m 40s"));
		assertNotNull(NumberId.EFFICIENCY.parse("64%"));
		assertNotNull(NumberId.EFFICIENCY.parse("64"));
		assertNotNull(NumberId.SPREAD.parse("16%"));
		assertNotNull(NumberId.CLOSE_CALL.parse("1.4M"));
		assertNotNull(NumberId.CLOSE_CALL.parse("500k"));
		assertNotNull(NumberId.CLOSE_CALL.parse("1500"));
		assertNotNull(NumberId.REFINED_MIND.parse("5"));
		assertNotNull(NumberId.GLOSSY_FORTUNE.parse("10"));
		for (NumberId id : NumberId.values()) assertNotNull(id.hint(), id.name());
	}
}
