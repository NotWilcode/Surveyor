package dev.skysurveyor.sound;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.recorder.NameMask;
import dev.skysurveyor.report.Scrub;
import dev.skysurveyor.settings.Setting;
import dev.skysurveyor.settings.Settings;
import dev.skysurveyor.settings.SettingsList;
import dev.skysurveyor.settings.SoundSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SoundPickTest {
	@Test
	void savedPicksRoundTrip() {
		for (String saved : new String[] { "none", "pling", "bass", "cow_bell", "file:my-ding.ogg", "file:Air Horn.OGG" }) {
			assertEquals(saved, SoundPick.save(SoundPick.parse(saved)));
		}
		assertEquals("Cow bell", SoundPick.label(SoundPick.parse("cow_bell")));
		assertEquals("my-ding.ogg", SoundPick.label(SoundPick.parse("file:my-ding.ogg")));
		assertEquals("None", SoundPick.label(SoundPick.parse("none")));
	}

	@Test
	void unknownAndBadNamesPlayTheDefault() {
		assertNull(SoundPick.parse("trumpet"));
		assertNull(SoundPick.parse(null));
		assertNull(SoundPick.parse("file:(custom)"));
		for (String bad : new String[] { "../x.ogg", "a/b.ogg", "a\\b.ogg", ".hidden.ogg", ".ogg", "x.mp3", "C:x.ogg", "x\n.ogg" }) {
			assertFalse(SoundPick.fileName(bad), bad);
		}
		assertTrue(SoundPick.fileName("ding 2.ogg"));
	}

	// a link out, a folder, too big, not .ogg: only the plain small .ogg files list
	@Test
	void folderListsOnlyFilesThatPlay(@TempDir Path dir) throws Exception {
		assertEquals(java.util.List.of(), SoundFiles.list(dir.resolve("none yet")));
		Files.write(dir.resolve("b.ogg"), new byte[10]);
		Files.write(dir.resolve("A.ogg"), new byte[10]);
		Files.write(dir.resolve("song.mp3"), new byte[10]);
		Files.write(dir.resolve("big.ogg"), new byte[(int) SoundFiles.MAX_BYTES + 1]);
		Files.createDirectory(dir.resolve("folder.ogg"));
		Path outside = Files.createTempFile("outside", ".ogg");
		try {
			Files.createSymbolicLink(dir.resolve("link.ogg"), outside);
		} catch (UnsupportedOperationException | java.io.IOException e) {
			// no links here, rest still counts
		}
		assertEquals(java.util.List.of("A.ogg", "b.ogg"), SoundFiles.list(dir));
		assertNull(SoundFiles.resolve(dir, "link.ogg"));
		assertNull(SoundFiles.resolve(dir, "../" + outside.getFileName()));
		assertEquals(dir.resolve("b.ogg"), SoundFiles.resolve(dir, "b.ogg"));
		Files.delete(outside);
	}

	// before 0.29 every title played bass and the ready sound pling, both at 0.8
	@Test
	void defaultsAreTheOldSounds() {
		SoundSettings d = SoundSettings.DEFAULTS;
		assertEquals("pling", d.pick(AlertSound.READY));
		for (AlertSound alert : new AlertSound[] { AlertSound.HOLD, AlertSound.PITY, AlertSound.EFFECT, AlertSound.DEPLOYABLE }) {
			assertEquals("bass", d.pick(alert));
		}
		for (AlertSound alert : AlertSound.values()) assertEquals(80, d.volume(alert));
		assertEquals(1.5f, BuiltInSound.PLING.pitch());
		assertEquals(0.7f, BuiltInSound.BASS.pitch());
		SoundSettings changed = d.with(AlertSound.EFFECT, "file:x.ogg").withVolume(AlertSound.EFFECT, 250);
		assertEquals("file:x.ogg", changed.pick(AlertSound.EFFECT));
		assertEquals("bass", changed.pick(AlertSound.PITY));
		assertEquals(100, changed.volume(AlertSound.EFFECT));
	}

	// a renamed row would lose its speaker
	@Test
	void everyAlertSitsOnASettingsRow() {
		java.util.Set<String> toggles = new java.util.HashSet<>();
		for (SettingsList.Category category : SettingsList.CATEGORIES) {
			for (SettingsList.Section section : category.sections()) {
				for (Setting setting : section.settings()) {
					if (setting instanceof Setting.Toggle) toggles.add(setting.name());
				}
			}
		}
		for (AlertSound alert : AlertSound.values()) assertTrue(toggles.contains(alert.setting()), alert.setting());
		assertNull(AlertSound.ofSetting("Fossil waypoints"));
	}

	// own file names stay out of reports
	@Test
	void reportsMaskOwnFiles() {
		Scrub scrub = new Scrub(NameMask.defaults());
		String out = scrub.json("{\"sounds\":{\"ready\":\"file:nicks ding.ogg\",\"pity\":\"bell\",\"pityVolume\":40}}");
		assertTrue(out.contains("\"file:(custom)\""), out);
		assertFalse(out.contains("nicks"), out);
		assertTrue(out.contains("\"bell\""), out);
	}

	// review 12-08: reset all left them, and stayed grey w/ only a sound changed
	@Test
	void resetAllTakesTheSoundsToo() {
		Settings own = Settings.DEFAULTS.withSounds(SoundSettings.DEFAULTS.withVolume(AlertSound.READY, 40));
		assertFalse(SettingsList.allDefault(own));
		assertEquals(SoundSettings.DEFAULTS, SettingsList.resetAll(own).sounds());
		assertTrue(SettingsList.allDefault(SettingsList.resetAll(own)));
	}
}
