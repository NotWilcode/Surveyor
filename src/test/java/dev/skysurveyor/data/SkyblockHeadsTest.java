package dev.skysurveyor.data;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkyblockHeadsTest {
	@Test
	void flaskSkinIsNeusTexture() {
		SkyblockHeads.Skin skin = SkyblockHeads.defaults().get("FIESTA_FLASK");
		assertNotNull(skin);
		assertNotNull(skin.signature());
		String json = new String(Base64.getDecoder().decode(skin.value()), StandardCharsets.UTF_8);
		// texture url from NEU items/FIESTA_FLASK.json
		assertTrue(json.contains("textures.minecraft.net/texture/f2f917860f0d1065a1eacc1c803808fa938cfb8952caca16ee647c1d38ab175c"));
	}

	@Test
	void skipsCommentsAndShortLines() {
		SkyblockHeads parsed = new SkyblockHeads(List.of("# x", "", "ONLY_ID", "A_HEAD abc"));
		assertNull(parsed.get("ONLY_ID"));
		assertEquals(new SkyblockHeads.Skin("abc", null), parsed.get("A_HEAD"));
	}
}
