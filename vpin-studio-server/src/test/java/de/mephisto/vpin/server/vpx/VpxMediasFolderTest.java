package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class VpxMediasFolderTest {

  @TempDir
  File tablesFolder;

  private File table;

  @BeforeEach
  void setUp() throws IOException {
    table = file("Twister (Sega 1996)/Twister v1.1.vpx");
  }

  private File file(String name) throws IOException {
    File file = new File(tablesFolder, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), name);
    return file;
  }

  private File media(String name) throws IOException {
    return file("Twister (Sega 1996)/medias/" + name);
  }

  private List<File> find(VPinScreen screen) {
    return VpxMediasFolder.findMedias(table).getOrDefault(screen, List.of());
  }

  @Test
  void noMediasFolder() {
    assertThat(VpxMediasFolder.findMedias(table)).isEmpty();
  }

  @Test
  void findsAllTypes() throws IOException {
    for (String type : List.of("Playfield", "Backglass", "ScoreView", "FullDMD", "Topper", "Other", "Wheel", "GameHelp", "GameInfo", "Loading", "Logo", "Audio", "AudioLaunch")) {
      media("(" + type + ") Twister (Sega 1996).mp4");
    }
    assertThat(VpxMediasFolder.findMedias(table)).containsOnlyKeys(VPinScreen.values());
  }

  @Test
  void numberedMediaAndLegacyDmdType() throws IOException {
    File first = media("(dmd) Twister (Sega 1996).mp4");
    File second = media("(DMD) Twister (Sega 1996)01.mp4");
    assertThat(find(VPinScreen.DMD)).containsExactly(first, second);
  }

  @Test
  void tableNameWinsOverFolderNameAndOtherNames() throws IOException {
    media("(Wheel) Another.png");
    media("(Wheel) Twister (Sega 1996).png");
    File wheel = media("(Wheel) Twister v1.1.apng");
    assertThat(find(VPinScreen.Wheel)).containsExactly(wheel);
  }

  @Test
  void otherNamesAreOnlyUsedForASingleTable() throws IOException {
    File wheel = media("(Wheel) Another.png");
    assertThat(find(VPinScreen.Wheel)).containsExactly(wheel);
    file("Twister (Sega 1996)/Twister v1.0.vpx");
    assertThat(find(VPinScreen.Wheel)).isEmpty();
  }

  @Test
  void ignoresOtherFiles() throws IOException {
    media("notes.txt");
    media("(Wheel) Twister (Sega 1996).txt");
    media("(Custom) Twister (Sega 1996).png");
    assertThat(VpxMediasFolder.findMedias(table)).isEmpty();
  }

  @Test
  void flyerAndHelpOfOtherToolsAreOnlyUsedWithoutTheVpxTypes() throws IOException {
    File flyer = media("(Flyer) Twister (Sega 1996).png");
    File help = media("(Help) Twister (Sega 1996).jpg");
    assertThat(find(VPinScreen.GameInfo)).containsExactly(flyer);
    assertThat(find(VPinScreen.GameHelp)).containsExactly(help);

    File info = media("(GameInfo) Twister (Sega 1996).png");
    assertThat(find(VPinScreen.GameInfo)).containsExactly(info);
    assertThat(find(VPinScreen.GameHelp)).containsExactly(help);
  }
}
