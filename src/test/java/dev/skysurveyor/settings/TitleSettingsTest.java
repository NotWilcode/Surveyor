package dev.skysurveyor.settings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.skysurveyor.deployable.DeployableAlert;
import dev.skysurveyor.effects.Consumable;
import dev.skysurveyor.effects.RanOutAlert;
import dev.skysurveyor.hud.AlertText;
import dev.skysurveyor.hud.EntryTitle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TitleSettingsTest {
	@Test
	void ownTextWithCodesAndName() {
		TitleSettings titles = TitleSettings.DEFAULTS.with(AlertText.READY, false, "&l&b{ability}&r&b up!").with(AlertText.READY, true, "&7go go");
		assertEquals(new EntryTitle.Text("§l§bPickobulus§r§b up!", List.of("§7go go"), 1), titles.text(AlertText.READY, "Pickobulus"));
	}

	@Test
	void blankTitleOrTheDefaultIsTheDefaultAgain() {
		TitleSettings titles = TitleSettings.DEFAULTS.with(AlertText.PITY, false, "  ");
		assertEquals(TitleSettings.DEFAULTS, titles);
		titles = TitleSettings.DEFAULTS.with(AlertText.PITY, false, "x").with(AlertText.PITY, false, AlertText.PITY.defaultTitle());
		assertEquals(TitleSettings.DEFAULTS, titles);
	}

	@Test
	void emptyLineMeansNoLine() {
		TitleSettings titles = TitleSettings.DEFAULTS.with(AlertText.PITY, true, "");
		assertFalse(titles.isDefault(AlertText.PITY));
		assertEquals(List.of(), titles.text(AlertText.PITY, null).lines());
		assertTrue(titles.reset(AlertText.PITY).isDefault(AlertText.PITY));
	}

	@Test
	void onlyRealCodesTurnIntoColours() {
		assertEquals("§cRock & roll &z", AlertText.colors("&cRock & roll &z"));
	}

	@Test
	void severalEffectsKeepTheirListUntilTheTextIsOwn() {
		List<Consumable> two = List.of(Consumable.PRISTINE_POTATO, Consumable.FILET_O_FORTUNE);
		assertEquals(RanOutAlert.text(two), RanOutAlert.text(two, TitleSettings.DEFAULTS));
		TitleSettings own = TitleSettings.DEFAULTS.with(AlertText.EFFECT, false, "&e{effect} gone");
		assertEquals("§ePristine Potato, Filet O' Fortune gone", RanOutAlert.text(two, own).title());
	}

	@Test
	void deployableTitlesAreApart() {
		TitleSettings own = TitleSettings.DEFAULTS.with(AlertText.DEPLOYABLE_NONE, false, "&cPlace a {deployable}");
		assertEquals("§cPlace a Will-o'-wisp", DeployableAlert.text(new DeployableAlert.Alert(DeployableAlert.Type.NONE, "Will-o'-wisp"), own).title());
		assertEquals("§cWill-o'-wisp ran out", DeployableAlert.text(new DeployableAlert.Alert(DeployableAlert.Type.RAN_OUT, "Will-o'-wisp"), own).title());
	}

	// whole section: only in the file once one differs, gone again at default
	@Test
	void savedOnlyOnceOneDiffers(@TempDir Path tmp) throws Exception {
		ConfigFile config = new ConfigFile(tmp);
		config.reloadIfChanged();
		assertFalse(Files.readString(tmp.resolve("config.json")).contains("titles"));
		TitleSettings own = TitleSettings.DEFAULTS.with(AlertText.HOLD, false, "&6Save it");
		config.save(ConfigSection.TITLES, TitleSettings.DEFAULTS, own);
		ConfigFile reloaded = new ConfigFile(tmp);
		reloaded.reloadIfChanged();
		assertEquals(own, reloaded.get().titles());
		config.save(ConfigSection.TITLES, own, TitleSettings.DEFAULTS);
		assertFalse(Files.readString(tmp.resolve("config.json")).contains("titles"));
	}

	@Test
	void resetAllTakesTheTitlesToo() {
		Settings own = Settings.DEFAULTS.withTitles(TitleSettings.DEFAULTS.with(AlertText.PITY, false, "x"));
		assertFalse(SettingsList.allDefault(own));
		assertEquals(TitleSettings.DEFAULTS, SettingsList.resetAll(own).titles());
	}
}
