package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieLayout;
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

  /** like lay4x1-alpha2x16.nix */
  private static final String SEGMENTS = "- ScoreView\n\tWidth: 301.5\n\tHeight: 75\n\tFit: Contain\n\n\tVisuals:\n" + segments(0, 6) + segments(1, 38);

  private static String segments(int id, int top) {
    return "\t\t- SegDisplay:\n\t\t\tRect: [0," + top + ",310,32]\n\t\t\tSrc: ctrl://default/seg?id=" + id
        + "\n\t\t\tXPos: [0.00, 18.5, 37, 55.5, 74, 92.5, 111, 129.5, 148, 166.5, 185, 203.5, 222, 240.5, 259, 277.5]\n"
        + "\t\t\tGlass:\n\t\t\t\tRoughness: 0.15\n\t\t\t\tImage:     ./Glass-1.webp\n";
  }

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

  /** a layout that selects the DMD of a ROM with a second display, e.g. Ghostbusters */
  @Test
  void selectedDisplayIsKept() throws Exception {
    File file = write("tables/Godzilla/G.nix", "# comment\n\n" + DMD.replace("\t\t\tSize", "\t\t\tSrc: ctrl://PinMAME/display?id=0\n\t\t\tStyle: Neon Plasma\n\t\t\tSize"));
    NixieSettings settings = service.getSettings(emulator, game);
    assertThat(settings.isTableLayoutEditable()).isTrue();
    assertThat(settings.isTableLayoutMismatch()).isFalse();
    NixieTableLayout layout = settings.getTableLayout();
    assertThat(layout.getStyle()).isEqualTo("Neon Plasma");
    layout.setStyle("Red LED");
    service.saveTableLayout(emulator, game, layout);
    assertThat(Files.readString(file.toPath())).contains("# comment", "Src: ctrl://PinMAME/display?id=0", "Style: Red LED");
  }

  /** the 16:9 layout of VPX does not match the LCD of SPIKE 2 games */
  @Test
  void vpmuGamesNeedTheirOwnLayout() throws Exception {
    write("vpx/plugins/nixie/layouts/b.nix", SCREEN.replace("1366, 768", "16, 9"));
    game.setRom("godzilla_117h");
    assertThat(VideoDisplays.isLcdTable(game)).isTrue();
    assertThat(VideoDisplays.getAspectRatio(game)).isEqualTo(1360f / 768);
    assertThat(service.getDisplayWithoutLayout(emulator, game)).isEqualTo(new VideoDisplays.VideoDisplay(1360, 768, false));
    NixieTableLayout layout = service.getSettings(emulator, game).getTableLayout();
    assertThat(layout.getStyle()).isEqualTo(NixieTableLayout.STYLE_LCD);
    assertThat(layout.getSourceWidth() * 768).isEqualTo(layout.getSourceHeight() * 1360);
    service.saveTableLayout(emulator, game, layout);
    assertThat(service.getDisplayWithoutLayout(emulator, game)).isNull();
    Files.delete(table("G.nix"));

    // exactly 16:9
    game.setRom("evildead_261030");
    assertThat(service.getDisplayWithoutLayout(emulator, game)).isNull();
    assertThat(VideoDisplays.isLcdTable(game)).isTrue();
    // segment displays, a game of PinMAME and a table without ROM
    for (String rom : new String[]{"pulpf_104", "gbust_117h", "godzilla", null}) {
      game.setRom(rom);
      assertThat(service.getDisplayWithoutLayout(emulator, game)).isNull();
      assertThat(VideoDisplays.isLcdTable(game)).isFalse();
    }
    game.setRom("godzilla_117h");
    write("appdata/VPinballX/10.9/VPinballX.ini", "[ScoreView]\r\nScoreViewOutput = 0\r\n");
    assertThat(service.getDisplayWithoutLayout(emulator, game)).isNull();
  }

  @Test
  void pathOfTheInfoFile() throws Exception {
    assertThat(game.getInfoPath()).isNull();
    game.setEmulator(emulator);
    assertThat(game.getInfoPath()).isNull();
    File folderFile = write("tables/Godzilla/Godzilla.info", "{}");
    assertThat(game.getInfoPath()).isEqualTo(folderFile.getAbsolutePath());
    File tableFile = write("tables/Godzilla/G.info", "{}");
    assertThat(game.getInfoPath()).isEqualTo(tableFile.getAbsolutePath());
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.8.0.2052");
    assertThat(game.getInfoPath()).isNull();
  }

  @Test
  void pathOfTheLayoutFile() throws Exception {
    assertThat(game.getNixPath()).isNull();
    game.setEmulator(emulator);
    assertThat(game.getNixPath()).isNull();
    File folderFile = write("tables/Godzilla/Godzilla.nix", DMD);
    assertThat(game.getNixPath()).isEqualTo(folderFile.getAbsolutePath());
    File tableFile = write("tables/Godzilla/G.nix", DMD);
    assertThat(game.getNixPath()).isEqualTo(tableFile.getAbsolutePath());
    // the plugin does not exist there
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.8.0.2052");
    assertThat(game.getNixPath()).isNull();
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
    assertThat(NixieLayoutFile.readTableLayout(SCREEN + "\t\t\tTint: [1,0,0]\n")).isNotNull();
    assertThat(NixieLayoutFile.readTableLayout(SCREEN + "\t\t\tUnknown: 1\n")).isNull();
    assertThat(NixieLayoutFile.readTableLayout(SCREEN + SEGMENTS.substring(SEGMENTS.indexOf("\t\t- Seg")))).isNull();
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

    assertThat(service.getBackgroundImage(game)).isEqualTo(table("G.nix.png").toFile());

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
    assertThat(service.getBackgroundImage(game)).isNull();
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
  void displaysOfPinmame() {
    assertThat(PinmameDisplays.getDisplays(game)).isNull();
    game.setRom("BCATS_l5");
    assertThat(PinmameDisplays.getDisplays(game).getSegments()).containsExactly(16, 16);
    assertThat(PinmameDisplays.getDisplays(game).getWidth()).isZero();
    game.setRom("afm_113b");
    assertThat(PinmameDisplays.getDisplays(game).isDmd()).isTrue();
    assertThat(PinmameDisplays.getDisplays(game).isScreen()).isFalse();
    assertThat(PinmameDisplays.getDisplays(game).getHeight()).isEqualTo(32);
    game.setRom("babypac");
    assertThat(PinmameDisplays.getDisplays(game).isScreen()).isTrue();
    assertThat(PinmameDisplays.getDisplays(game).getWidth()).isEqualTo(192);
  }

  @Test
  void layoutsThatDoNotMatchTheRom() throws Exception {
    game.setRom("bcats_l5");
    write("tables/Godzilla/G.nix", DMD);
    assertThat(service.getSettings(emulator, game).isTableLayoutMismatch()).isTrue();
    // one matching layout is enough, other ones are not judged
    write("tables/Godzilla/G.nix", DMD + SEGMENTS);
    assertThat(service.getSettings(emulator, game).isTableLayoutMismatch()).isFalse();
    write("tables/Godzilla/G.nix", DMD + "\t\t\tSrc: ctrl://flexdmd/display\n");
    assertThat(service.getSettings(emulator, game).isTableLayoutMismatch()).isFalse();
    write("tables/Godzilla/G.nix", DMD);
    game.setRom("afm_113b");
    assertThat(service.getSettings(emulator, game).isTableLayoutMismatch()).isFalse();
    write("tables/Godzilla/G.nix", SCREEN);
    assertThat(service.getSettings(emulator, game).isTableLayoutMismatch()).isTrue();
    game.setLcdTable(true);
    assertThat(service.getSettings(emulator, game).isTableLayoutMismatch()).isFalse();
  }

  @Test
  void segmentDisplaysWithBackground() throws Exception {
    write("vpx/plugins/nixie/layouts/seg.nix", SEGMENTS);
    game.setRom("bcats_l5");
    NixieSettings settings = service.getSettings(emulator, game);
    NixieTableLayout layout = settings.getTableLayout();
    assertThat(layout.getTemplate()).isEqualTo("seg.nix");
    assertThat(layout.getSegmentDisplays()).extracting("elements").containsExactly(16, 16);
    assertThat(settings.getTableLayouts()).extracting("template").containsExactly("seg.nix", "a.nix");
    assertThat(settings.getRomDisplays().matches(layout)).isTrue();
    assertThat(settings.getRomDisplays().matches(settings.getTableLayouts().get(1))).isFalse();

    layout.setWidth(1920);
    layout.setHeight(1080);
    layout.setDisplayX(100);
    layout.setDisplayY(700);
    layout.setDisplayWidth(1206);
    layout.setDisplayHeight(300);
    layout.setStyle("Blue VFD");
    layout.setBackgroundImage("back.png");
    layout.setBackgroundImageData("AQ==");
    service.saveTableLayout(emulator, game, layout);
    String text = Files.readString(table("G.nix"));
    assertThat(text).contains("- Picture:", "Src: ctrl://default/seg?id=1", "Style: Blue VFD", "Roughness: 0.15",
        "Image: " + tempDir.resolve("vpx/plugins/nixie/layouts/Glass-1.webp").toFile().getAbsolutePath().replace('\\', '/'));

    // the area keeps its ratio of 301.5 x 64 and is centered
    settings = service.getSettings(emulator, game);
    assertThat(settings.isTableLayoutMismatch()).isFalse();
    NixieTableLayout saved = settings.getTableLayout();
    assertThat(saved.getTemplate()).isNull();
    assertThat(saved.getStyle()).isEqualTo("Blue VFD");
    assertThat(saved.getDisplayX()).isEqualTo(100);
    assertThat(saved.getDisplayWidth()).isEqualTo(1206);
    assertThat(saved.getDisplayHeight()).isEqualTo(256);
    assertThat(saved.getDisplayY()).isEqualTo(722);
    saved.setStyle("Auto");
    service.saveTableLayout(emulator, game, saved);
    saved = service.getSettings(emulator, game).getTableLayout();
    assertThat(saved.getStyle()).isEqualTo("Auto");
    assertThat(saved.getDisplayWidth()).isEqualTo(1206);
    assertThat(Files.readString(table("G.nix"))).contains("Roughness: 0.15").doesNotContain("Style:");
  }

  @Test
  void matchingLayoutOfAFileWithSeveralLayouts() throws Exception {
    // the look is changed first, the file has all layouts of the plugin then
    write("vpx/plugins/nixie/layouts/seg.nix", SEGMENTS);
    write("vpx/plugins/nixie/layouts/lcd.nix", SCREEN);
    write("vpx/plugins/nixie/layouts/Glass-1.webp", "image");
    game.setRom("bcats_l5");
    NixieLayout look = service.getSettings(emulator, game).getTable();
    look.setSegmentStyle("Blue VFD");
    look.setTint("#FF0000");
    service.save(emulator, game, look);
    assertThat(Files.readString(table("G.nix"))).contains("- DMD:", "- Screen:", "- SegDisplay:");

    NixieSettings settings = service.getSettings(emulator, game);
    assertThat(settings.isTableLayoutEditable()).isTrue();
    assertThat(settings.getTableLayout().getTemplate()).isNull();
    assertThat(settings.getTableLayout().getStyle()).isEqualTo("Blue VFD");
    assertThat(settings.getTableLayout().getSegmentDisplays()).hasSize(2);
    service.saveTableLayout(emulator, game, settings.getTableLayout());
    assertThat(Files.readString(table("G.nix"))).contains("Style: Blue VFD", "Tint: [1.000,0.000,0.000]", "Roughness: 0.15")
        .doesNotContain("- DMD:", "- Screen:");
    assertThat(service.getSettings(emulator, game).isTableLayoutMismatch()).isFalse();

    // a small DMD layout is scaled
    game.setRom("afm_113b");
    write("tables/Godzilla/G.nix", DMD + SEGMENTS);
    assertThat(service.getSettings(emulator, game).getTableLayout().getWidth()).isEqualTo(1920);
    assertThat(service.getSettings(emulator, game).getTableLayout().getSourceWidth()).isEqualTo(128);

    // nothing else gets lost
    for (String text : new String[]{DMD + DMD, DMD + SCREEN.replace("ScoreView", "Topper"), DMD + SEGMENTS + "\t\t\t# note\n", SEGMENTS + SCREEN}) {
      write("tables/Godzilla/G.nix", text);
      assertThat(service.getSettings(emulator, game).isTableLayoutEditable()).isFalse();
      assertThatThrownBy(() -> service.saveTableLayout(emulator, game, NixieTableLayout.of(128, 32, "Auto"))).isInstanceOf(IllegalStateException.class);
      assertThat(Files.readString(table("G.nix"))).isEqualTo(text);
    }
  }

  @Test
  void segmentDisplaysWithoutLayoutOfThePlugin() throws Exception {
    game.setRom("taxi_l4");
    NixieSettings settings = service.getSettings(emulator, game);
    NixieTableLayout layout = settings.getTableLayout();
    assertThat(layout.getTemplate()).isEqualTo(NixieTableLayout.TEMPLATE_ROM);
    assertThat(layout.getSegmentDisplays()).extracting("elements").containsExactly(16, 16, 7);
    service.saveTableLayout(emulator, game, layout);
    settings = service.getSettings(emulator, game);
    assertThat(settings.isTableLayoutMismatch()).isFalse();
    assertThat(settings.getTableLayout().getSegmentDisplays()).hasSize(3);

    layout.setTemplate("../secret.nix");
    assertThatThrownBy(() -> service.saveTableLayout(emulator, game, layout)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void dmdKeepsTheGlassOfThePlugin() throws Exception {
    write("vpx/plugins/nixie/layouts/a.nix", DMD + "\t\t\tGlass:\n\t\t\t\tRoughness: 0.24\n");
    game.setRom("afm_113b");
    NixieTableLayout layout = service.getSettings(emulator, game).getTableLayout();
    assertThat(layout.getTemplate()).isEqualTo("a.nix");
    assertThat(layout.getWidth()).isEqualTo(1920);
    assertThat(layout.getHeight()).isEqualTo(480);
    service.saveTableLayout(emulator, game, layout);
    assertThat(Files.readString(table("G.nix"))).contains("Size: [128,32]", "Glass:", "Roughness: 0.24");
    assertThat(service.getSettings(emulator, game).isTableLayoutEditable()).isTrue();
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
