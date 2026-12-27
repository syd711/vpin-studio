package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.server.directb2s.StandaloneB2SServerSettings.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class StandaloneB2SServerSettingsTest {

  @TempDir
  File folder;

  private File ini(String name, String content) throws IOException {
    File file = new File(folder, name);
    Files.writeString(file.toPath(), content);
    return file;
  }

  @Test
  void save_appliesOnlyTheChangesToTheOtherInstallations() throws Exception {
    Target vpx108 = new Target(ini("108.ini", "[Standalone]\nB2SHideGrill = 0\nB2SHideB2SDMD = 0\n"), null);
    Target vpx109 = new Target(ini("109.ini", "[Standalone]\nB2SHideB2SDMD = 0\n\n[Plugin.B2S]\nShowGrill = 1\nDualMode = 2\n\n[Player]\nVolume = 50\n"), B2SPluginSettings.SECTION);

    DirectB2ServerSettings settings = StandaloneB2SServerSettings.read(vpx108);
    settings.setHideGrillBoolean(true);
    settings.setHideB2SDMD(true);
    StandaloneB2SServerSettings.save(List.of(vpx108, vpx109), settings);

    for (Target target : List.of(vpx108, vpx109)) {
      DirectB2ServerSettings saved = StandaloneB2SServerSettings.read(target);
      assertThat(saved.isHideGrill()).isTrue();
      assertThat(saved.isHideB2SDMD()).isTrue();
    }
    // different on purpose, not changed
    assertThat(StandaloneB2SServerSettings.read(vpx109).getDualMode()).isEqualTo(2);
    assertThat(Files.readString(vpx109.ini().toPath())).contains("ShowGrill = 0", "Volume = 50");
    assertThat(Files.readString(vpx108.ini().toPath())).doesNotContain("Plugin.B2S");
  }

  @Test
  void save_sharedIni() throws Exception {
    File ini = ini("VPinballX.ini", "[Standalone]\nB2SHideB2SDMD = 0\n");
    Target first = new Target(ini, null);

    DirectB2ServerSettings settings = StandaloneB2SServerSettings.read(first);
    settings.setHideB2SDMD(true);
    StandaloneB2SServerSettings.save(List.of(first, new Target(ini, B2SPluginSettings.SECTION)), settings);

    assertThat(StandaloneB2SServerSettings.read(first).isHideB2SDMD()).isTrue();
    assertThat(Files.readString(ini.toPath())).containsOnlyOnce("B2SHideB2SDMD");
  }
}
