package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B2STableSettings.xml entry to {@code [Plugin.B2S]} of the table ini, for tables moved to VPX 10.9.
 */
public class B2SPluginSettingsMigrationTest {

  @TempDir
  File folder;

  private File xml() throws IOException {
    File xml = new File(folder, "B2STableSettings.xml");
    Files.writeString(xml.toPath(), """
        <B2STableSettings>
          <ArePluginsOn>1</ArePluginsOn>
          <afm_113b>
            <HideGrill>1</HideGrill>
            <Animations>
              <AllAnimations SlowDown="1" />
              <Animation Name="Saucer" SlowDown="3" />
              <Animation Name="Lights" slowdown="1" />
              <animation name="Martians" SlowDown="2" />
            </Animations>
          </afm_113b>
          <TZ_94H>
            <Animations>
              <AllAnimations SlowDown="250" />
            </Animations>
          </TZ_94H>
        </B2STableSettings>
        """);
    return xml;
  }

  @Test
  void readAnimationSlowDowns_onlySlowDowns() throws IOException {
    Map<String, String> values = B2STableSettingsParser.readAnimationSlowDowns(xml(), "afm_113b");
    assertThat(values).containsExactly(Map.entry("AnimationSlowDowns", "Saucer=3;Martians=2"));
  }

  @Test
  void readAnimationSlowDowns_globalIsCappedAndCaseInsensitive() throws IOException {
    assertThat(B2STableSettingsParser.readAnimationSlowDowns(xml(), "tz_94h")).containsExactly(Map.entry("AllAnimationSlowDown", "100"));
    assertThat(B2STableSettingsParser.readAnimationSlowDowns(xml(), "unknown")).isEmpty();
    assertThat(B2STableSettingsParser.readAnimationSlowDowns(new File(folder, "missing.xml"), "afm_113b")).isEmpty();
  }

  @Test
  void migrate_writesNonStandardValuesAndKeepsTheIni() throws IOException {
    File ini = new File(folder, "Attack from Mars.ini");
    Files.writeString(ini.toPath(), "[TableOverride]\nBallTrail = 0\n");
    DirectB2STableSettings settings = new DirectB2STableSettings();
    settings.setRom("afm_113b");
    settings.setHideGrill(1);
    settings.setDualMode(0);
    settings.setUsedLEDType(0);

    assertThat(B2SPluginSettings.migrate(ini, B2SPluginSettings.SECTION, settings, Map.of("AnimationSlowDowns", "Saucer=3"))).isTrue();

    String content = Files.readString(ini.toPath());
    assertThat(content).contains("[TableOverride]", "BallTrail = 0", "[Plugin.B2S]", "ShowGrill = 0", "AnimationSlowDowns = Saucer=3");
    assertThat(content).doesNotContain("DualMode", "UsedLEDType");
  }

  @Test
  void addAnimationSlowDowns_restoredBackupOf108Table() throws IOException {
    File ini = new File(folder, "Attack from Mars.ini");
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nShowGrill = 0\n");

    assertThat(B2SPluginSettings.addAnimationSlowDowns(ini, B2SPluginSettings.SECTION, B2STableSettingsParser.readAnimationSlowDowns(xml(), "afm_113b"))).isTrue();
    assertThat(Files.readString(ini.toPath())).contains("ShowGrill = 0", "AnimationSlowDowns = Saucer=3;Martians=2");
  }

  @Test
  void addAnimationSlowDowns_keepsTheValuesOfA109Ini() throws IOException {
    File ini = new File(folder, "Attack from Mars.ini");
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nAllAnimationSlowDown = 4\n");

    assertThat(B2SPluginSettings.addAnimationSlowDowns(ini, B2SPluginSettings.SECTION, Map.of("AnimationSlowDowns", "Saucer=3"))).isFalse();
    assertThat(Files.readString(ini.toPath())).doesNotContain("Saucer");
    assertThat(B2SPluginSettings.addAnimationSlowDowns(new File(folder, "none.ini"), B2SPluginSettings.SECTION, Map.of())).isFalse();
  }

  @Test
  void migrate_standardValuesCreateNoIni() throws IOException {
    File ini = new File(folder, "Twister.ini");
    DirectB2STableSettings settings = new DirectB2STableSettings();
    settings.setHideGrill(2);

    assertThat(B2SPluginSettings.migrate(ini, B2SPluginSettings.SECTION, settings, Map.of())).isFalse();
    assertThat(ini).doesNotExist();
  }

  @Test
  void copiesTheSettingsFromAndToTheLegacyPlugin() throws Exception {
    File ini = new File(folder, "legacy.ini");
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 1\nShowGrill = 1\nDualMode = 2\nUsedLEDType = 1\nAnimationSlowDowns = Saucer=3\n");
    assertThat(B2SPluginSettings.copySettings(ini, B2SPluginSettings.SECTION, B2SPluginSettings.LEGACY_SECTION)).isTrue();
    var values = de.mephisto.vpin.server.achievements.scoreserver.VpxIni.readValues(ini);
    assertThat(values.get("plugin.b2slegacy")).isEqualTo(Map.of("b2shidegrill", "0", "b2sdualmode", "2"));
    assertThat(values.get("plugin.b2s")).doesNotContainKey("enable");

    assertThat(B2SPluginSettings.copySettings(ini, B2SPluginSettings.LEGACY_SECTION, B2SPluginSettings.PRO_SECTION)).isTrue();
    assertThat(de.mephisto.vpin.server.achievements.scoreserver.VpxIni.readValues(ini).get("plugin.b2spro")).isEqualTo(Map.of("showgrill", "1", "dualmode", "2"));

    // the table keeps using the B2S server
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 0\n");
    assertThat(B2SPluginSettings.copySettings(ini, B2SPluginSettings.SECTION, B2SPluginSettings.LEGACY_SECTION)).isTrue();
    assertThat(de.mephisto.vpin.server.achievements.scoreserver.VpxIni.readValues(ini).get("plugin.b2slegacy")).isEqualTo(Map.of("enable", "0"));
  }

  @Test
  void copiesTheSettingsToTheProPlugin() throws Exception {
    File ini = new File(folder, "pro.ini");
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 1\nShowGrill = 1\nDualMode = 2\nUsedLEDType = \nAnimationSlowDowns = Saucer=3\n\n"
        + "[Plugin.B2SPro]\nDualMode = 1\nShowGrill = \n");
    assertThat(B2SPluginSettings.copySettings(ini, B2SPluginSettings.SECTION, B2SPluginSettings.PRO_SECTION)).isTrue();
    var values = de.mephisto.vpin.server.achievements.scoreserver.VpxIni.readValues(ini);
    // values of B2S Pro win, and only one plugin is enabled for the table
    assertThat(values.get("plugin.b2spro")).isEqualTo(Map.of("showgrill", "1", "dualmode", "1", "animationslowdowns", "Saucer=3"));
    assertThat(values.get("plugin.b2s")).isEqualTo(Map.of("showgrill", "1", "dualmode", "2", "animationslowdowns", "Saucer=3"));
    assertThat(B2SPluginSettings.copySettings(ini, B2SPluginSettings.SECTION, B2SPluginSettings.PRO_SECTION)).isFalse();

    // the table keeps using the B2S server
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 0\n");
    assertThat(B2SPluginSettings.copySettings(ini, B2SPluginSettings.SECTION, B2SPluginSettings.PRO_SECTION)).isTrue();
    assertThat(de.mephisto.vpin.server.achievements.scoreserver.VpxIni.readValues(ini).get("plugin.b2spro")).isEqualTo(Map.of("enable", "0"));

    Files.writeString(ini.toPath(), "[Player]\nVolume = 50\n");
    assertThat(B2SPluginSettings.copySettings(ini, B2SPluginSettings.SECTION, B2SPluginSettings.PRO_SECTION)).isFalse();
    assertThat(Files.readString(ini.toPath())).isEqualTo("[Player]\nVolume = 50\n");
  }
}
