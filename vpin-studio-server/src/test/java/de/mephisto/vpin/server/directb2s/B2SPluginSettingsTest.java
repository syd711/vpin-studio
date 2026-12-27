package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class B2SPluginSettingsTest {

  @TempDir
  File folder;

  private DirectB2STableSettings settings(int hideGrill, int dualMode, int usedLEDType) {
    DirectB2STableSettings settings = new DirectB2STableSettings();
    settings.setHideGrill(hideGrill);
    settings.setDualMode(dualMode);
    settings.setUsedLEDType(usedLEDType);
    return settings;
  }

  @Test
  void toValues_mapsTheB2SServerValues() {
    Map<String, String> values = B2SPluginSettings.toValues(settings(1, 2, 2), B2SPluginSettings.SECTION, false);

    // HideGrill = 1 is ShowGrill = 0, the enums are stored as numbers
    assertThat(values).containsEntry("ShowGrill", "0").containsEntry("DualMode", "2").containsEntry("UsedLEDType", "2");
    assertThat(B2SPluginSettings.toValues(settings(0, 1, 1), B2SPluginSettings.SECTION, false)).containsEntry("ShowGrill", "1")
        .containsEntry("DualMode", "1").containsEntry("UsedLEDType", "1");
  }

  @Test
  void toValues_table_standardValuesAreRemoved() {
    Map<String, String> values = B2SPluginSettings.toValues(settings(2, 0, 0), B2SPluginSettings.SECTION, false);

    assertThat(values).containsKeys("ShowGrill", "DualMode", "UsedLEDType");
    assertThat(values.values()).containsOnlyNulls();
  }

  @Test
  void toValues_global_keepsTheAutoLedType() {
    assertThat(B2SPluginSettings.toValues(settings(1, 0, 0), B2SPluginSettings.SECTION, true)).containsEntry("UsedLEDType", "0").containsEntry("DualMode", null);
  }

  @Test
  void apply_table_missingValuesAreStandard() {
    DirectB2STableSettings settings = settings(1, 2, 2);

    B2SPluginSettings.apply(Map.of(), B2SPluginSettings.SECTION, settings, false);

    assertThat(settings.getHideGrill()).isEqualTo(2);
    assertThat(settings.getDualMode()).isEqualTo(0);
    assertThat(settings.getUsedLEDType()).isEqualTo(0);
  }

  @Test
  void apply_global_missingValuesAreThePluginDefaults() {
    DirectB2STableSettings settings = settings(0, 2, 2);

    B2SPluginSettings.apply(Map.of(), B2SPluginSettings.SECTION, settings, true);

    // the plugin crops the grill by default
    assertThat(settings.getHideGrill()).isEqualTo(1);
    assertThat(settings.getDualMode()).isEqualTo(1);
    assertThat(settings.getUsedLEDType()).isEqualTo(0);
  }

  @Test
  void apply_readsVpxValuesAndIgnoresInvalidOnes() {
    DirectB2STableSettings settings = new DirectB2STableSettings();

    B2SPluginSettings.apply(Map.of("showgrill", "true", "dualmode", "2", "usedledtype", "7"), B2SPluginSettings.SECTION, settings, false);

    assertThat(settings.getHideGrill()).isEqualTo(0);
    assertThat(settings.getDualMode()).isEqualTo(2);
    assertThat(settings.getUsedLEDType()).isEqualTo(0);
  }

  @Test
  void write_table_updatesThePluginSectionAndKeepsTheRest() throws IOException {
    File ini = new File(folder, "Twister.ini");
    Files.writeString(ini.toPath(), "[Standalone]\nB2SHideGrill = 1\n\n[Plugin.B2S]\nShowGrill = 1\nDualMode = 2\n\n[Player]\nVolume = 50\n");

    assertThat(B2SPluginSettings.write(ini, B2SPluginSettings.SECTION, settings(1, 0, 2), false)).isTrue();

    DirectB2STableSettings read = new DirectB2STableSettings();
    B2SPluginSettings.read(ini, B2SPluginSettings.SECTION, read, false);
    assertThat(read.getHideGrill()).isEqualTo(1);
    // "not set" removes the table value, the one of the VPinballX.ini applies
    assertThat(read.getDualMode()).isEqualTo(0);
    assertThat(read.getUsedLEDType()).isEqualTo(2);

    String text = Files.readString(ini.toPath());
    assertThat(text).contains("B2SHideGrill = 1", "[Player]", "Volume = 50").doesNotContain("DualMode");
  }

  @Test
  void theLegacyPluginHasItsOwnKeys() throws IOException {
    File ini = new File(folder, "legacy.ini");
    assertThat(B2SPluginSettings.write(ini, B2SPluginSettings.LEGACY_SECTION, settings(2, 0, 1), false)).isFalse();
    assertThat(B2SPluginSettings.write(ini, B2SPluginSettings.LEGACY_SECTION, settings(1, 2, 1), false)).isTrue();
    assertThat(Files.readString(ini.toPath())).contains("[Plugin.B2SLegacy]", "B2SHideGrill = 1", "B2SDualMode = 2").doesNotContain("LEDType");

    DirectB2STableSettings read = new DirectB2STableSettings();
    B2SPluginSettings.read(ini, B2SPluginSettings.LEGACY_SECTION, read, false);
    assertThat(read.getHideGrill()).isEqualTo(1);
    assertThat(read.getDualMode()).isEqualTo(2);
    assertThat(read.isLedTypeSupported()).isFalse();

    // unlike the B2S plugin, the grill is shown by default
    B2SPluginSettings.apply(Map.of(), B2SPluginSettings.LEGACY_SECTION, read, true);
    assertThat(read.getHideGrill()).isEqualTo(0);
    assertThat(read.getDualMode()).isEqualTo(1);
    B2SPluginSettings.apply(Map.of(), B2SPluginSettings.LEGACY_SECTION, read, false);
    assertThat(read.getHideGrill()).isEqualTo(2);
  }

  @Test
  void write_table_createsNoIniForStandardValues() throws IOException {
    File ini = new File(folder, "Twister.ini");

    assertThat(B2SPluginSettings.write(ini, B2SPluginSettings.SECTION, settings(2, 0, 0), false)).isFalse();
    assertThat(ini).doesNotExist();

    assertThat(B2SPluginSettings.write(ini, B2SPluginSettings.SECTION, settings(0, 0, 0), false)).isTrue();
    assertThat(Files.readString(ini.toPath())).contains("[Plugin.B2S]", "ShowGrill = 1");
  }

  @Test
  void write_global_fillsTheBlankValuesVpxWrites() throws IOException {
    File ini = new File(folder, "VPinballX.ini");
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = \nUsedLEDType = \nShowGrill = \nDualMode = \n\n[Standalone]\nHaptics = \n");

    B2SPluginSettings.write(ini, B2SPluginSettings.SECTION, settings(0, 2, 0), true);

    String text = Files.readString(ini.toPath());
    assertThat(text).contains("ShowGrill = 1", "DualMode = 2", "UsedLEDType = 0", "Enable = ", "[Standalone]");
  }
}
