package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieLayout;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

public class NixieLayoutServiceTest {
  private static final String DMD = """
      # Default layout for 128x32 DMD

      - ScoreView
      \tWidth: 128
      \tHeight: 32
      \tFit: Contain

      \tVisuals:
      \t\t- DMD:
      \t\t\tRect: [0,0,128,32]
      \t\t\tStyle: Auto
      \t\t\tSize: [128, 32]
      \t\t\tGlass:
      \t\t\t\tRoughness: 0.24
      \t\t\t\tImage:     ./Glass-Dirty-1.webp
      \t\t\t\tArea:      [0,0,1024,256]
      """;
  /** indented with spaces */
  private static final String SEGMENTS = """
      - ScoreView
          Width: 320
          Height: 64
          Visuals:
              - SegDisplay:
                  Rect: [0,0,140,32]
                  NElements: 7
                  Glass:
                      #Tint: [0,0,1]
                      Tint: [0.5,0.5,0.5]
                      Image: ./Glass-Dirty-1.webp

              - SegDisplay:
                  Rect: [0,32,140,32]
                  NElements: 7
      """;
  private static final String CRT = """
      - ScoreView
      \tWidth: 16
      \tHeight: 9
      \tVisuals:
      \t\t- Screen:
      \t\t\tStyle: LCD
      \t\t\tSize: [16, 9]
      """;

  @TempDir
  Path tempDir;

  private boolean vpxRunning;
  private NixieLayoutService service;
  private VpxSettingsService settingsService;
  private GameEmulator emulator;
  private Game game;
  private File ini;

  @BeforeEach
  void setUp() throws Exception {
    settingsService = new VpxSettingsService() {
      @Override
      File appData() {
        return tempDir.resolve("appdata").toFile();
      }

      @Override
      public boolean isVpxRunning() {
        return vpxRunning;
      }
    };
    service = new NixieLayoutService();
    ReflectionTestUtils.setField(service, "vpxSettingsService", settingsService);
    emulator = mock(GameEmulator.class);
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.9.0.7468");
    lenient().when(emulator.getInstallationFolder()).thenReturn(tempDir.resolve("vpx").toFile());

    write("vpx/plugins/nixie/layouts/a-dmd.nix", DMD);
    write("vpx/plugins/nixie/layouts/b-seg.nix", SEGMENTS);
    write("vpx/plugins/nixie/layouts/c-crt.nix", CRT);
    write("vpx/plugins/nixie/layouts/Glass-Dirty-1.webp", "1");
    write("vpx/plugins/nixie/layouts/Glass-Cracked-1.webp", "2");
    ini = write("appdata/VPinballX/10.9/VPinballX.ini", "[ScoreView]\r\nScoreViewOutput = 1\r\nPriority.B2S = 30\r\nPriority.Nixie = 20\r\nPriority.PUP = 10\r\n");
    File table = write("tables/AFM 1.2/AFM.vpx", "vpx");
    game = new Game();
    game.setGameFile(table);
    game.setGameFileName("AFM.vpx");
  }

  private File write(String relative, String text) throws Exception {
    Path file = tempDir.resolve(relative);
    Files.createDirectories(file.getParent());
    Files.writeString(file, text);
    return file.toFile();
  }

  private String read(String relative) throws Exception {
    return Files.readString(tempDir.resolve(relative));
  }

  private static NixieLayout layout(String dmdStyle, String segmentStyle, String tint, String glass, String renderer) {
    NixieLayout layout = new NixieLayout();
    layout.setDmdStyle(dmdStyle);
    layout.setSegmentStyle(segmentStyle);
    layout.setTint(tint);
    layout.setGlassImage(glass);
    layout.setRenderer(renderer);
    return layout;
  }

  @Test
  void tableIniValues() throws Exception {
    assertThat(settingsService.getTableIniValue(game, "ScoreView", "ScoreViewOutput")).isNull();
    settingsService.setTableIniValue(game, "ScoreView", "ScoreViewOutput", null);
    assertThat(tempDir.resolve("tables/AFM 1.2/AFM.ini")).doesNotExist();

    vpxRunning = true;
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> settingsService.setTableIniValue(game, "ScoreView", "ScoreViewOutput", "0"))
        .isInstanceOf(IllegalStateException.class);
    vpxRunning = false;

    settingsService.setTableIniValue(game, "ScoreView", "ScoreViewOutput", "0");
    assertThat(read("tables/AFM 1.2/AFM.ini")).isEqualTo("[ScoreView]\r\nScoreViewOutput = 0\r\n");
    assertThat(settingsService.getTableIniValue(game, "ScoreView", "ScoreViewOutput")).isEqualTo("0");

    settingsService.setTableIniValue(game, "ScoreView", "ScoreViewOutput", null);
    assertThat(settingsService.getTableIniValue(game, "ScoreView", "ScoreViewOutput")).isNull();
  }

  @Test
  void readsDefaults() throws Exception {
    NixieSettings settings = service.getSettings(emulator, game);
    assertThat(settings.isPluginEnabled()).isTrue();
    assertThat(settings.isScoreViewEnabled()).isTrue();
    assertThat(settings.isLayoutsAvailable()).isTrue();
    assertThat(settings.getGlassImages()).containsExactlyInAnyOrder("Glass-Dirty-1.webp", "Glass-Cracked-1.webp");
    assertThat(settings.getGlobal().getRenderer()).isEqualTo("B2S");
    assertThat(settings.getTable().getRenderer()).isNull();
    assertThat(settings.getTable().isCustom()).isFalse();
    assertThat(settings.getTable().getDmdStyle()).isEqualTo("Auto");
    assertThat(settings.getTable().getSegmentStyle()).isEqualTo("Auto");
    // the tint of the glass is not the one of the display
    assertThat(settings.getTable().getTint()).isEqualTo("#FFFFFF");
    assertThat(settings.getTable().getGlassImage()).isEqualTo("Glass-Dirty-1.webp");
  }

  @Test
  void savesAndResetsTable() throws Exception {
    String iniBefore = Files.readString(ini.toPath());
    service.save(emulator, game, layout("Red LED", "Blue VFD", "#FF8000", "Glass-Cracked-1.webp", "Nixie"));

    String text = read("tables/AFM 1.2/AFM.nix");
    // a table file hides the layouts of the plugin, so it needs all of them
    assertThat(text.split("- ScoreView", -1)).hasSize(4);
    String folder = tempDir.resolve("vpx/plugins/nixie/layouts").toFile().getAbsolutePath().replace('\\', '/');
    assertThat(text).contains("\t\t- DMD:\r\n\t\t\tStyle: Red LED\r\n\t\t\tTint: [1.000,0.502,0.000]\r\n")
        .contains("\t\t- SegDisplay:\r\n\t\t\tStyle: Blue VFD\r\n")
        .contains("\t\t\t\tImage: " + folder + "/Glass-Cracked-1.webp\r\n")
        .contains("\t\t\t\tTint: [0.5,0.5,0.5]\r\n")
        .contains("\t\t\tStyle: LCD\r\n")
        .doesNotContain("Style: Auto").doesNotContain("Glass-Dirty").doesNotContainPattern("(?m)^\t* ");

    NixieLayout saved = service.getSettings(emulator, game).getTable();
    assertThat(saved.isCustom()).isTrue();
    assertThat(saved.getDmdStyle()).isEqualTo("Red LED");
    assertThat(saved.getSegmentStyle()).isEqualTo("Blue VFD");
    assertThat(saved.getTint()).isEqualTo("#FF8000");
    assertThat(saved.getGlassImage()).isEqualTo("Glass-Cracked-1.webp");
    assertThat(saved.getRenderer()).isEqualTo("Nixie");
    assertThat(VpxIni.readValues(tempDir.resolve("tables/AFM 1.2/AFM.ini").toFile()).get("scoreview"))
        .isEqualTo(Map.of("priority.nixie", "31", "priority.b2s", "30", "priority.pup", "10"));

    // saving again replaces the values
    service.save(emulator, game, layout("Auto", null, "#FFFFFF", null, "Nixie"));
    assertThat(read("tables/AFM 1.2/AFM.nix")).doesNotContain("Red LED").doesNotContain("0.502").contains("Blue VFD").contains("Glass-Cracked-1");

    service.reset(emulator, game);
    assertThat(tempDir.resolve("tables/AFM 1.2/AFM.nix")).doesNotExist();
    assertThat(service.getSettings(emulator, game).getTable().getRenderer()).isNull();
    assertThat(Files.readString(ini.toPath())).isEqualTo(iniBefore);
  }

  @Test
  void theTablePrioritiesWin() throws Exception {
    assertThat(service.isTableRendererSet(emulator, game)).isFalse();
    assertThat(service.prioritizeB2S(emulator, game)).isFalse();

    service.save(emulator, game, layout(null, null, null, null, "Nixie"));
    assertThat(service.isTableRendererSet(emulator, game)).isTrue();
    assertThat(checkScoreView(null).hasB2SBeforeNixie()).isTrue();
    assertThat(checkScoreView(game).hasB2SBeforeNixie()).isFalse();

    String global = Files.readString(ini.toPath());
    vpxRunning = true;
    assertThatThrownBy(() -> service.prioritizeB2S(emulator, game)).isInstanceOf(IllegalStateException.class);
    vpxRunning = false;
    assertThat(service.prioritizeB2S(emulator, game)).isTrue();
    assertThat(checkScoreView(game).hasB2SBeforeNixie()).isTrue();
    assertThat(Files.readString(ini.toPath())).isEqualTo(global);
  }

  @Test
  void pupPackForTheTableOnly() throws Exception {
    String global = Files.readString(ini.toPath());
    NixieSettings settings = service.getSettings(emulator, game);
    assertThat(settings.isPupPluginEnabled()).isTrue();
    assertThat(settings.isPupFirst()).isFalse();

    service.save(emulator, game, layout(null, null, null, null, "PUP"));
    assertThat(VpxIni.readValues(tempDir.resolve("tables/AFM 1.2/AFM.ini").toFile()).get("scoreview"))
        .isEqualTo(Map.of("priority.pup", "31", "priority.b2s", "30", "priority.nixie", "20"));
    assertThat(service.getSettings(emulator, game).getTable().getRenderer()).isEqualTo("PUP");
    assertThat(Files.readString(ini.toPath())).isEqualTo(global);

    // only the order of the other two is changed
    assertThat(service.prioritizeNixie(emulator, game)).isTrue();
    assertThat(checkScoreView(game).isPupFirst()).isTrue();
    assertThat(checkScoreView(game).hasB2SBeforeNixie()).isFalse();

    service.save(emulator, game, layout(null, null, null, null, "B2S"));
    assertThat(checkScoreView(game).isPupFirst()).isFalse();
    assertThat(service.getSettings(emulator, game).getTable().getRenderer()).isEqualTo("B2S");

    service.reset(emulator, game);
    assertThat(service.getSettings(emulator, game).getTable().getRenderer()).isNull();
    assertThatThrownBy(() -> service.save(emulator, null, layout(null, null, null, null, "PUP"))).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void allTablesKeepPupFirst() throws Exception {
    Files.writeString(ini.toPath(), "[ScoreView]\r\nScoreViewOutput = 1\r\nPriority.PUP = 30\r\nPriority.B2S = 20\r\nPriority.Nixie = 10\r\n");
    service.save(emulator, null, layout(null, null, null, null, "Nixie"));
    NixieSettings settings = service.getSettings(emulator, game);
    assertThat(settings.isPupFirst()).isTrue();
    assertThat(settings.getGlobal().getRenderer()).isEqualTo("Nixie");

    // a table can still show its DMD image instead of the PUP pack
    service.save(emulator, game, layout(null, null, null, null, "B2S"));
    assertThat(service.getSettings(emulator, game).getTable().getRenderer()).isEqualTo("B2S");
  }

  private VpxSettingsCheck.DisplayCheck checkScoreView(Game table) {
    return VpxSettingsCheckService.checkScoreView(settingsService.getIniValues(emulator), emulator, table);
  }

  @Test
  void unchangedLookWritesNoLayout() throws Exception {
    service.save(emulator, game, layout("Auto", "Auto", "#ffffff", "Glass-Dirty-1.webp", null));
    assertThat(tempDir.resolve("tables/AFM 1.2").toFile().list()).containsExactly("AFM.vpx");
  }

  @Test
  void folderLayoutIsUsedAndKept() throws Exception {
    File folderLayout = write("tables/AFM 1.2/AFM 1.2.nix", DMD);
    assertThat(service.getSettings(emulator, game).getTable().getPath()).isEqualTo(folderLayout.getAbsolutePath());
    service.save(emulator, game, layout("Green LED", null, null, null, null));
    assertThat(Files.readString(folderLayout.toPath())).isEqualTo(DMD);
    assertThat(read("tables/AFM 1.2/AFM.nix")).contains("# Default layout").contains("Style: Green LED").contains("./Glass-Dirty-1.webp");
  }

  @Test
  void savesAndResetsAllTables() throws Exception {
    service.save(emulator, null, layout("Generic LED", null, "#00FF00", null, "Nixie"));

    File folder = tempDir.resolve("appdata/VPinballX/10.9/NixieLayouts").toFile();
    assertThat(VpxIni.readValues(ini).get("plugin.nixie")).containsEntry("layoutfolder", folder.getAbsolutePath());
    assertThat(VpxIni.readValues(ini).get("scoreview")).containsEntry("priority.nixie", "31").containsEntry("priority.b2s", "30");
    assertThat(new File(folder, "Glass-Dirty-1.webp")).exists();
    assertThat(read("vpx/plugins/nixie/layouts/a-dmd.nix")).isEqualTo(DMD);
    // the table inherits it
    NixieSettings settings = service.getSettings(emulator, game);
    assertThat(settings.getGlobal().isCustom()).isTrue();
    assertThat(settings.getTable().isCustom()).isFalse();
    assertThat(settings.getTable().getDmdStyle()).isEqualTo("Generic LED");

    service.reset(emulator, null);
    assertThat(folder).doesNotExist();
    assertThat(service.getSettings(emulator, null).getGlobal().getDmdStyle()).isEqualTo("Auto");
  }

  @Test
  void ownLayoutFolderIsNotDeleted() throws Exception {
    File own = write("own/dmd.nix", DMD);
    VpxIni.setValues(ini, "Plugin.Nixie", Map.of("LayoutFolder", own.getParent()));
    service.save(emulator, null, layout("Red LED", null, null, null, null));
    assertThat(Files.readString(own.toPath())).isEqualTo(DMD.replace("\t\t\tStyle: Auto\n", "").replace("- DMD:\n", "- DMD:\n\t\t\tStyle: Red LED\n"));
    service.reset(emulator, null);
    assertThat(own).exists();
    assertThat(service.getSettings(emulator, null).getGlobal().isCustom()).isFalse();
  }

  @Test
  void relativeLayoutFolderOfPortableInstallation() throws Exception {
    write("vpx/own/dmd.nix", DMD);
    VpxIni.setValues(ini, "Plugin.Nixie", Map.of("LayoutFolder", "own"));
    assertThat(service.getSettings(emulator, null).getGlobal().isCustom()).isTrue();

    service.save(emulator, null, layout("Red LED", null, null, null, null));
    assertThat(read("vpx/own/dmd.nix")).contains("Style: Red LED");
    assertThat(VpxIni.readValues(ini).get("plugin.nixie")).containsEntry("layoutfolder", "own");
    assertThat(tempDir.resolve("appdata/VPinballX/10.9/NixieLayouts")).doesNotExist();
  }

  @Test
  void rejectsInvalidRequests() {
    assertThatThrownBy(() -> service.save(emulator, game, layout("Pink", null, null, null, null))).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.save(emulator, game, layout(null, null, null, "../x.webp", null))).isInstanceOf(IllegalArgumentException.class);
    vpxRunning = true;
    assertThatThrownBy(() -> service.save(emulator, null, layout("Red LED", null, null, null, null))).isInstanceOf(IllegalStateException.class);
    lenient().when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThatThrownBy(() -> service.getSettings(emulator, game)).isInstanceOf(IllegalStateException.class);
  }
}
