package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.restclient.vpx.NixieTableLayout;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

public class NixieTableLayoutTest {
  private static final String SCREEN = "- ScoreView\n\tWidth: 16\n\tHeight: 9\n\tFit: Contain\n\n\tVisuals:\n\t\t- Screen:\n\t\t\tRect: [0,0,16,9]\n\t\t\tStyle: LCD\n\t\t\tSize: [1366, 768]\n";
  private static final String DMD = "- ScoreView\n\tWidth: 128\n\tHeight: 32\n\tVisuals:\n\t\t- DMD:\n\t\t\tRect: [0,0,128,32]\n\t\t\tSize: [128, 32]\n";

  @TempDir
  Path tempDir;

  private NixieLayoutService service;
  private GameEmulator emulator;
  private Game game;

  @BeforeEach
  void setUp() throws Exception {
    VpxSettingsService settingsService = new VpxSettingsService() {
      @Override
      File appData() {
        return tempDir.resolve("appdata").toFile();
      }

      @Override
      public boolean isVpxRunning() {
        return false;
      }
    };
    service = new NixieLayoutService();
    ReflectionTestUtils.setField(service, "vpxSettingsService", settingsService);
    emulator = mock(GameEmulator.class);
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7468");
    lenient().when(emulator.getInstallationFolder()).thenReturn(tempDir.resolve("vpx").toFile());
    write("vpx/plugins/nixie/layouts/a.nix", DMD);
    write("appdata/VPinballX/10.9/VPinballX.ini", "[ScoreView]\r\nScoreViewOutput = 1\r\nPriority.B2S = 30\r\nPriority.Nixie = 20\r\n");
    game = new Game();
    game.setGameFile(write("tables/Godzilla/G.vpx", "vpx"));
    game.setGameFileName("G.vpx");
  }

  private File write(String relative, String text) throws Exception {
    Path file = tempDir.resolve(relative);
    Files.createDirectories(file.getParent());
    Files.writeString(file, text);
    return file.toFile();
  }

  private Path table(String name) {
    return tempDir.resolve("tables/Godzilla").resolve(name);
  }

  @Test
  void displaysOfTheRoms() {
    assertThat(VideoDisplays.getAspectRatio(null)).isEqualTo(4f);
    assertThat(VideoDisplays.getAspectRatio(game)).isEqualTo(4f);
    game.setRom("Jetsons_004");
    assertThat(VideoDisplays.getAspectRatio(game)).isEqualTo(2f);
    game.setRom("rfm_160");
    assertThat(VideoDisplays.getAspectRatio(game)).isCloseTo(4f / 3f, within(0.001f));
    game.setRom("mtl_180h");
    assertThat(VideoDisplays.getAspectRatio(game)).isEqualTo(4f);
    game.setRomAlias("smancp_101");
    assertThat(VideoDisplays.getAspectRatio(game)).isEqualTo(2f);
  }

  @Test
  void lcdTables() throws Exception {
    assertThat(VideoDisplays.isLcdTable(game)).isFalse();
    game.setLcdTable(true);
    assertThat(VideoDisplays.isLcdTable(game)).isTrue();
    assertThat(VideoDisplays.getAspectRatio(game)).isCloseTo(16f / 9f, within(0.001f));
    game.setLcdTable(false);

    write("tables/Godzilla/G.nix", SCREEN);
    assertThat(VideoDisplays.isLcdTable(game)).isTrue();
    assertThat(VideoDisplays.hasOwnLayout(game)).isTrue();
    assertThat(VideoDisplays.getAspectRatio(game)).isCloseTo(1366f / 768f, within(0.0001f));

    // a panel, the layout is its own one
    game.setRom("jetsons_004");
    assertThat(VideoDisplays.isLcdTable(game)).isFalse();
    assertThat(VideoDisplays.hasOwnLayout(game)).isTrue();
    game.setRom(null);

    // all layouts of the plugin, written by the Studio if the look is changed
    write("tables/Godzilla/G.nix", DMD + "\n" + SCREEN);
    assertThat(VideoDisplays.isLcdTable(game)).isFalse();
    assertThat(VideoDisplays.hasOwnLayout(game)).isFalse();
    assertThat(VideoDisplays.hasScoreViewLayout(game)).isTrue();

    write("tables/Godzilla/G.nix", SCREEN.replace("ScoreView", "Backglass"));
    assertThat(VideoDisplays.isLcdTable(game)).isFalse();
    assertThat(VideoDisplays.hasScoreViewLayout(game)).isFalse();
  }

  @Test
  void onlySimpleFilesAreEditable() {
    assertThat(NixieLayoutFile.readTableLayout(SCREEN)).isNotNull();
    assertThat(NixieLayoutFile.readTableLayout(DMD).getStyle()).isEqualTo("Auto");
    assertThat(NixieLayoutFile.readTableLayout("# mine\n\n" + SCREEN)).isNotNull();
    assertThat(NixieLayoutFile.readTableLayout(SCREEN + DMD)).isNull();
    assertThat(NixieLayoutFile.readTableLayout(SCREEN + "\t\t\tTint: [1,0,0]\n")).isNull();
    assertThat(NixieLayoutFile.readTableLayout(SCREEN + "\t\t\t# note\n")).isNull();
    assertThat(NixieLayoutFile.readTableLayout(SCREEN + "\t\t- Picture:\n\t\t\tRect: [0,0,16,9]\n\t\t\tImage: ./a.png\n")).isNull();
    assertThat(NixieLayoutFile.readTableLayout(SCREEN.replace("[0,0,16,9]", "[0,0.5,16,9]"))).isNull();
    assertThat(NixieLayoutFile.readTableLayout("")).isNull();
  }

  @Test
  void saveWithBackgroundImage() throws Exception {
    NixieSettings settings = service.getSettings(emulator, game);
    assertThat(settings.isTableLayoutCustom()).isFalse();
    assertThat(settings.isTableLayoutEditable()).isTrue();
    NixieTableLayout layout = settings.getTableLayout();
    assertThat(layout.getSourceWidth()).isEqualTo(1920);

    layout.setDisplayX(100);
    layout.setDisplayWidth(1720);
    layout.setBackgroundImage("C:\\art\\back.PNG");
    layout.setBackgroundImageData(Base64.getEncoder().encodeToString(new byte[]{1, 2}));
    service.saveTableLayout(emulator, game, layout);
    assertThat(Files.readString(table("G.nix"))).isEqualTo(String.join("\r\n", "# Created by VPin Studio", "", "- ScoreView",
        "\tWidth: 1920", "\tHeight: 1080", "\tFit: Contain", "\tVisuals:", "\t\t- Picture:", "\t\t\tRect: [0,0,1920,1080]", "\t\t\tImage: ./G.nix.png",
        "\t\t- Screen:", "\t\t\tRect: [100,0,1720,1080]", "\t\t\tStyle: LCD", "\t\t\tSize: [1920,1080]", ""));
    assertThat(table("G.nix.png")).hasBinaryContent(new byte[]{1, 2});

    // unchanged image, then a copy, a rename and no image
    settings = service.getSettings(emulator, game);
    assertThat(settings.isTableLayoutCustom()).isTrue();
    service.saveTableLayout(emulator, game, settings.getTableLayout());
    assertThat(table("G.nix.png")).exists();

    File clone = table("Clone.vpx").toFile();
    Files.copy(table("G.nix"), table("Clone.nix"));
    NixiePictures.copy(game.getGameFile(), clone);
    assertThat(Files.readString(table("Clone.nix"))).contains("Image: ./Clone.nix.png");
    Files.move(table("Clone.nix"), table("New.nix"));
    NixiePictures.rename(clone.getParentFile(), "Clone", "New");
    assertThat(Files.readString(table("New.nix"))).contains("Image: ./New.nix.png");
    assertThat(table("New.nix.png")).exists();
    assertThat(table("Clone.nix.png")).doesNotExist();

    settings.getTableLayout().setBackgroundImage(null);
    service.saveTableLayout(emulator, game, settings.getTableLayout());
    assertThat(table("G.nix.png")).doesNotExist();
  }

  @Test
  void invalidLayoutsAreRejected() throws Exception {
    NixieTableLayout layout = NixieTableLayout.of(128, 64, "LCD");
    layout.setDisplayX(1);
    assertThatThrownBy(() -> service.saveTableLayout(emulator, game, layout)).isInstanceOf(IllegalArgumentException.class);
    layout.setDisplayX(0);
    layout.setBackgroundImage("../secret.png");
    assertThatThrownBy(() -> service.saveTableLayout(emulator, game, layout)).isInstanceOf(IllegalArgumentException.class);
    layout.setBackgroundImage("a.exe");
    layout.setBackgroundImageData("AQ==");
    assertThatThrownBy(() -> service.saveTableLayout(emulator, game, layout)).isInstanceOf(IllegalArgumentException.class);
    assertThat(table("G.nix")).doesNotExist();

    write("tables/Godzilla/G.nix", SCREEN + DMD);
    assertThat(service.getSettings(emulator, game).isTableLayoutEditable()).isFalse();
    assertThatThrownBy(() -> service.saveTableLayout(emulator, game, NixieTableLayout.of(16, 9, "LCD"))).isInstanceOf(IllegalStateException.class);
    assertThat(Files.readString(table("G.nix"))).isEqualTo(SCREEN + DMD);
  }

  @Test
  void suggestedLayoutOfAPanel() throws Exception {
    game.setRom("jetsons_004");
    NixieTableLayout layout = service.getSettings(emulator, game).getTableLayout();
    assertThat(layout.getSourceWidth()).isEqualTo(128);
    assertThat(layout.getSourceHeight()).isEqualTo(64);
    // Nixie ignores video sources for DMD styles
    assertThat(NixieTableLayout.SCREEN_STYLES).contains(layout.getStyle());
  }

  @Test
  void prioritizeNixieOnlyForTheTable() throws Exception {
    assertThat(service.prioritizeNixie(emulator, game)).isTrue();
    assertThat(service.prioritizeNixie(emulator, game)).isFalse();
    Map<String, String> table = VpxIni.readValues(table("G.ini").toFile()).get("scoreview");
    assertThat(Integer.parseInt(table.get("priority.nixie"))).isGreaterThan(Integer.parseInt(table.get("priority.b2s")));
    assertThat(Files.readString(tempDir.resolve("appdata/VPinballX/10.9/VPinballX.ini"))).contains("Priority.B2S = 30");
  }
}
