package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.B2SDmdDisplay;
import de.mephisto.vpin.restclient.directb2s.B2SDmdLayout;
import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDataScore;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDetail;
import de.mephisto.vpin.restclient.directb2s.ScoreViewDmdResult;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.VPinStudioException;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BackglassServiceDmdLayoutTest {
  private static final String NAME = "table.directb2s";
  private static final String ORIGINAL = "<DirectB2SData Version=\"1.27\"><Name Value=\"Test\"/></DirectB2SData>";

  @TempDir
  Path folder;

  private final BackglassService service = new BackglassService();
  private final VpxSettingsService vpxSettingsService = mock(VpxSettingsService.class);
  private final GameEmulator emulator = mock(GameEmulator.class);
  private final Game table = mock(Game.class);
  private File file;
  private File backup;

  @BeforeEach
  void setUp() throws Exception {
    file = folder.resolve(NAME).toFile();
    backup = folder.resolve(NAME + ".backup").toFile();
    Files.writeString(file.toPath(), ORIGINAL, StandardCharsets.UTF_8);

    EmulatorService emulatorService = mock(EmulatorService.class);
    when(emulatorService.getGameEmulator(anyInt())).thenReturn(emulator);
    lenient().when(emulator.getBackglassDirectory()).thenReturn(folder.toString());
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    ReflectionTestUtils.setField(service, "emulatorService", emulatorService);
    ReflectionTestUtils.setField(service, "vpxSettingsService", vpxSettingsService);
  }

  private B2SDmdLayout layout(B2SDmdDisplay... displays) {
    B2SDmdLayout layout = new B2SDmdLayout();
    layout.setEmulatorId(1);
    layout.setFileName(NAME);
    layout.setLastModified(file.lastModified());
    layout.setDisplays(List.of(displays));
    return layout;
  }

  @Test
  void theBackupKeepsTheFileWithoutDmds() throws Exception {
    // left over from another backglass
    Files.writeString(backup.toPath(), "older backup", StandardCharsets.UTF_8);

    service.saveDmdLayout(layout(new B2SDmdDisplay(B2SDmdDisplay.NEW, true, 1, 2, 128, 32)));
    assertThat(Files.readString(backup.toPath())).isEqualTo(ORIGINAL);

    service.saveDmdLayout(layout(new B2SDmdDisplay(0, true, 10, 20, 256, 64)));
    assertThat(Files.readString(backup.toPath())).isEqualTo(ORIGINAL);
    assertThat(service.getDirectB2SData(1, NAME).getDmdDisplayList()).extracting(B2SDmdDisplay::toString)
        .containsExactly("ScoreView[0: 10,20 256x64]");
  }

  @Test
  void mediaAssetsAreUsedAsDmdImage() throws Exception {
    Files.writeString(file.toPath(), "<DirectB2SData Version=\"1.27\"><Images></Images></DirectB2SData>", StandardCharsets.UTF_8);
    BufferedImage image = new BufferedImage(16, 9, BufferedImage.TYPE_INT_RGB);

    File png = folder.resolve("(ScoreView) table.png").toFile();
    ImageIO.write(image, "png", png);
    assertThat(service.setDmdImageFromMedia(1, NAME, FrontendMediaItem.forGame(1, VPinScreen.DMD, png))).isTrue();
    assertThat(Files.readString(file.toPath())).contains("(ScoreView) table.png")
        .contains(Base64.getEncoder().encodeToString(Files.readAllBytes(png.toPath())));

    // converted, the B2S server only knows the common formats
    File gif = folder.resolve("other.gif").toFile();
    ImageIO.write(image, "gif", gif);
    assertThat(service.setDmdImageFromMedia(1, NAME, FrontendMediaItem.forGame(1, VPinScreen.DMD, gif))).isTrue();
    // iVBORw0KGgo = PNG signature
    assertThat(Files.readString(file.toPath())).contains("other.png").contains("iVBORw0KGgo").doesNotContain("table.png");
  }

  @Test
  void thePlacedDmdFollowsANewDmdImage() throws Exception {
    Files.writeString(file.toPath(), "<DirectB2SData Version=\"1.27\"><Images><DMDImage Value=\"" + png(400, 200) + "\"/></Images>"
        + "<Displays><DMD Target=\"Backglass\" X=\"1\" Y=\"2\" W=\"128\" H=\"32\"/>"
        + "<DMD Target=\"ScoreView\" X=\"100\" Y=\"50\" W=\"200\" H=\"50\" Style=\"3\"/></Displays></DirectB2SData>", StandardCharsets.UTF_8);

    assertThat(service.setDmdImage(1, NAME, "same.png", png(400, 200))).isTrue();
    assertThat(displays()).containsExactly("Backglass[0: 1,2 128x32]", "ScoreView[1: 100,50 200x50]");

    assertThat(service.setDmdImage(1, NAME, "big.png", png(800, 400))).isTrue();
    assertThat(displays()).containsExactly("Backglass[0: 1,2 128x32]", "ScoreView[1: 200,100 400x100]");
    assertThat(Files.readString(file.toPath())).contains("Style=\"3\"").contains("big.png");

    // another aspect ratio: the center stays, the DMD is not distorted
    assertThat(service.setDmdImage(1, NAME, "wide.png", png(1600, 400))).isTrue();
    assertThat(displays()).containsExactly("Backglass[0: 1,2 128x32]", "ScoreView[1: 600,100 400x100]");

    assertThat(service.setDmdImage(1, NAME, null, null)).isTrue();
    assertThat(displays()).containsExactly("Backglass[0: 1,2 128x32]");
    assertThat(service.getDirectB2SData(1, NAME).isDmdImageAvailable()).isFalse();
  }

  private List<String> displays() {
    return service.getDirectB2SData(1, NAME).getDmdDisplayList().stream().map(B2SDmdDisplay::toString).toList();
  }

  private static String png(int width, int height) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
    return Base64.getEncoder().encodeToString(out.toByteArray());
  }

  @Test
  void theTableIniCanOverrideThePriorities() throws Exception {
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(any(), any())).thenReturn(true);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(false);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(false);
    when(vpxSettingsService.getCachedIniValues(emulator))
        .thenReturn(Map.of("scoreview", Map.of("scoreviewoutput", "1", "priority.nixie", "20", "priority.b2s", "30")));
    File ini = folder.resolve("table.ini").toFile();
    when(table.getEffectiveIniFile()).thenReturn(ini);

    DirectB2SDetail detail = new DirectB2SDetail();
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, new DirectB2SData(), emulator, table);
    assertThat(detail.isB2sScoreView()).isTrue();

    Files.writeString(ini.toPath(), "[ScoreView]\nPriority.B2S = 0\nPriority.Nixie = 40\n", StandardCharsets.UTF_8);
    detail = new DirectB2SDetail();
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, new DirectB2SData(), emulator, table);
    assertThat(detail.isB2sScoreView()).isFalse();
    assertThat(detail.isB2sScoreViewHidden()).isTrue();

    // the plugins too
    assertThat(service.isPluginDmd(table)).isTrue();
    Files.writeString(ini.toPath(), "[Plugin.PinMAME]\nEnable = 0\n", StandardCharsets.UTF_8);
    assertThat(service.isPluginDmd(table)).isFalse();
  }

  @Test
  void anUnusableMediaAssetKeepsTheBackglass() throws Exception {
    File webp = folder.resolve("broken.webp").toFile();
    Files.writeString(webp.toPath(), "no image");
    assertThat(service.setDmdImageFromMedia(1, NAME, FrontendMediaItem.forGame(1, VPinScreen.DMD, webp))).isFalse();
    assertThat(service.setDmdImageFromMedia(1, NAME, null)).isFalse();
    assertThat(Files.readString(file.toPath())).isEqualTo(ORIGINAL);
  }

  @Test
  void aFileChangedMeanwhileIsNotOverwritten() throws Exception {
    B2SDmdLayout layout = layout(new B2SDmdDisplay(B2SDmdDisplay.NEW, true, 1, 2, 128, 32));
    assertThat(file.setLastModified(file.lastModified() - 10_000)).isTrue();

    assertThatThrownBy(() -> service.saveDmdLayout(layout)).isInstanceOf(VPinStudioException.class);
    assertThat(Files.readString(file.toPath())).isEqualTo(ORIGINAL);
    assertThat(backup).doesNotExist();
  }

  @Test
  void theTableIniDecidesIfTheScoreViewIsChecked() {
    DirectB2SDetail detail = new DirectB2SDetail();
    DirectB2SData data = new DirectB2SData();
    data.setDmdDisplayList(List.of(new B2SDmdDisplay(0, false, 1, 2, 128, 32)));
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(true);
    when(vpxSettingsService.getCachedIniValues(emulator))
        .thenReturn(Map.of("scoreview", Map.of("scoreviewoutput", "1", "priority.nixie", "20", "priority.b2s", "10")));

    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, data, emulator, table);
    assertThat(detail.isB2sScoreViewHidden()).isTrue();
    assertThat(detail.isDmdImageUnused()).isFalse();

    detail = new DirectB2SDetail();
    when(vpxSettingsService.getTableIniValue(table, "ScoreView", "ScoreViewOutput")).thenReturn("0");
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, data, emulator, table);
    assertThat(detail.isB2sScoreViewHidden()).isFalse();
    assertThat(detail.isB2sScoreView()).isFalse();
    assertThat(detail.isDmdImageUnused()).isTrue();

    // hidden by the table: the position of the DMD does not matter
    detail = new DirectB2SDetail();
    data.setDmdDisplayList(List.of());
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, data, emulator, table);
    assertThat(detail.isDmdImageUnused()).isTrue();
  }

  @Test
  void aTableWithHiddenScoreViewNeedsADmdOnTheBackglass() {
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(any(), any())).thenReturn(true);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(false);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(false);
    when(vpxSettingsService.getTableIniValue(table, "ScoreView", "ScoreViewOutput")).thenReturn("0");
    DirectB2SData data = new DirectB2SData();
    data.setBackgroundAvailable(true);

    assertThat(isNoVisibleDmd(data)).isTrue();
    data.setDmdDisplayList(List.of(new B2SDmdDisplay(0, true, 1, 2, 128, 32)));
    assertThat(isNoVisibleDmd(data)).isTrue();

    // the windows of VPinMAME / freezy show the DMD
    when(vpxSettingsService.isPluginEnabled(emulator, "PinMAME")).thenReturn(false);
    assertThat(isNoVisibleDmd(data)).isFalse();
    when(vpxSettingsService.isPluginEnabled(emulator, "PinMAME")).thenReturn(true);

    // EM and alphanumeric games
    data.setScores(List.of(new DirectB2SDataScore()));
    assertThat(isNoVisibleDmd(data)).isFalse();
    data.setScores(List.of());

    data.setDmdDisplayList(List.of(new B2SDmdDisplay(0, false, 1, 2, 128, 32)));
    assertThat(isNoVisibleDmd(data)).isFalse();
  }

  private boolean isNoVisibleDmd(DirectB2SData data) {
    DirectB2SDetail detail = new DirectB2SDetail();
    detail.setFilename(NAME);
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, data, emulator, table);
    return detail.isNoVisibleDmd();
  }

  @Test
  void aGloballyDisabledScoreViewNeedsTheDmdOnTheBackglass() {
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(true);
    when(vpxSettingsService.getCachedIniValues(emulator)).thenReturn(Map.of("scoreview", Map.of("scoreviewoutput", "0")));
    DirectB2SData data = new DirectB2SData();

    data.setDmdDisplayList(List.of(new B2SDmdDisplay(0, true, 1, 2, 128, 32)));
    DirectB2SDetail detail = new DirectB2SDetail();
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, data, emulator, table);
    assertThat(detail.isDmdImageUnused()).isFalse();

    data.setDmdDisplayList(List.of(new B2SDmdDisplay(0, false, 1, 2, 128, 32)));
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, data, emulator, table);
    assertThat(detail.isDmdImageUnused()).isTrue();
  }

  @Test
  void pluginDmdNeedsVpx109AndBothPlugins() {
    Game game = mock(Game.class);
    when(vpxSettingsService.isPluginEnabled(any(), any())).thenReturn(true);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SPro")).thenReturn(false);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2SLegacy")).thenReturn(false);

    when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThat(service.isPluginDmd(game)).isFalse();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    assertThat(service.isPluginDmd(game)).isTrue();
    when(vpxSettingsService.isPluginEnabled(emulator, "PinMAME")).thenReturn(false);
    assertThat(service.isPluginDmd(game)).isFalse();
    assertThat(service.isPluginDmd(null)).isFalse();
  }

  @Test
  void screenResIsIgnoredByTheB2SPlugin() throws Exception {
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(true);
    when(emulator.getEmulatorVersion()).thenReturn("10.8.0");
    assertThat(service.isScreenResIgnored(1, null)).isFalse();
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    assertThat(service.isScreenResIgnored(1, null)).isTrue();

    // the table ini wins
    when(vpxSettingsService.isTablePluginEnabled(any(), any(), org.mockito.ArgumentMatchers.anyBoolean())).thenAnswer(i -> i.getArgument(2));
    Game game = mock(Game.class);
    File ini = folder.resolve("table.ini").toFile();
    when(game.getEffectiveIniFile()).thenReturn(ini);
    assertThat(service.isScreenResIgnored(1, game)).isTrue();
    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 0\n", StandardCharsets.UTF_8);
    assertThat(service.isScreenResIgnored(1, game)).isFalse();

    Files.writeString(ini.toPath(), "[Plugin.B2S]\nEnable = 1\n", StandardCharsets.UTF_8);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(false);
    assertThat(service.isScreenResIgnored(1, null)).isFalse();
    assertThat(service.isScreenResIgnored(1, game)).isTrue();
  }

  /** a table next to the backglass, with a layout of the Nixie plugin or without */
  private Game nixieTable(boolean layout, String b2s, String nixie) throws Exception {
    when(emulator.getEmulatorVersion()).thenReturn("10.9.0");
    when(vpxSettingsService.isPluginEnabled(emulator, "Nixie")).thenReturn(true);
    when(vpxSettingsService.isPluginEnabled(emulator, "B2S")).thenReturn(true);
    when(vpxSettingsService.getCachedIniValues(emulator))
        .thenReturn(Map.of("scoreview", Map.of("scoreviewoutput", "1", "priority.nixie", nixie, "priority.b2s", b2s)));
    if (layout) {
      Files.writeString(folder.resolve("table.nix"), "- ScoreView\n\tWidth: 16\n\tHeight: 9\n\tVisuals:\n\t\t- Screen:\n\t\t\tRect: [0,0,16,9]\n\t\t\tSize: [16, 9]\n");
    }
    Game game = new Game();
    game.setEmulator(emulator);
    game.setGameFile(folder.resolve("table.vpx").toFile());
    game.setGameFileName("table.vpx");
    return game;
  }

  private void writeDmdImage(int width, int height) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
    Files.writeString(file.toPath(), "<DirectB2SData Version=\"1.27\"><Name Value=\"Test\"/><Images><DMDImage Value=\""
        + Base64.getEncoder().encodeToString(out.toByteArray()) + "\"/></Images></DirectB2SData>", StandardCharsets.UTF_8);
  }

  @Test
  void tablesOfTheNixiePluginAreNotPlaced() throws Exception {
    writeDmdImage(400, 200);
    String original = Files.readString(file.toPath());
    // its own layout, whatever has the priority now
    assertThat(service.placeScoreViewDmd(1, NAME, nixieTable(true, "30", "20"))).isEqualTo(ScoreViewDmdResult.SKIPPED);
    Files.delete(folder.resolve("table.nix"));
    // marked as LCD table, drawn by Nixie
    Game lcd = nixieTable(false, "10", "20");
    lcd.setLcdTable(true);
    assertThat(service.placeScoreViewDmd(1, NAME, lcd)).isEqualTo(ScoreViewDmdResult.SKIPPED);
    assertThat(Files.readString(file.toPath())).isEqualTo(original);
    // drawn by B2S
    lcd = nixieTable(false, "30", "20");
    lcd.setLcdTable(true);
    assertThat(service.placeScoreViewDmd(1, NAME, lcd).isPlaced()).isTrue();
  }

  @Test
  void aLayoutIsOnlyHiddenByAnImageOfTheBackglassPlugin() throws Exception {
    Game game = nixieTable(true, "30", "20");
    ReflectionTestUtils.setField(game, "emulator", emulator);
    when(vpxSettingsService.getTableIniValue(any(), any(), any())).thenReturn(null);
    DirectB2SDetail detail = new DirectB2SDetail();
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, new DirectB2SData(), emulator, game);
    assertThat(detail.isB2sScoreView()).isTrue();
    assertThat(detail.isNixieLayout()).isTrue();
    assertThat(detail.isLcdTable()).isTrue();

    // without Nixie, B2S is the only one that can draw it
    when(vpxSettingsService.isPluginEnabled(emulator, "Nixie")).thenReturn(false);
    detail = new DirectB2SDetail();
    ReflectionTestUtils.invokeMethod(service, "setScoreViewState", detail, new DirectB2SData(), emulator, game);
    assertThat(detail.isNixieLayout()).isFalse();
    assertThat(service.isNixieLayoutHidden(game)).isFalse();
    writeDmdImage(400, 200);
    assertThat(service.placeScoreViewDmd(1, NAME, game).isPlaced()).isTrue();
  }

  @Test
  void anUndetectedPositionIsMarkedUntilItIsSaved() throws Exception {
    // no dark area
    BufferedImage image = new BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        image.setRGB(x, y, 0xFFFFFF);
      }
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, "png", out);
    Files.writeString(file.toPath(), "<DirectB2SData Version=\"1.27\"><Name Value=\"Test\"/><Images><DMDImage Value=\""
        + Base64.getEncoder().encodeToString(out.toByteArray()) + "\"/></Images></DirectB2SData>", StandardCharsets.UTF_8);

    assertThat(service.placeScoreViewDmd(1, NAME, null)).isEqualTo(ScoreViewDmdResult.PLACED_CENTERED);
    B2SDmdDisplay display = service.getDirectB2SData(1, NAME).getDmdDisplayList().getFirst();
    assertThat(display.isEstimated()).isTrue();
    assertThat(display).hasToString("ScoreView[0: 0,50 400x100]");

    // saved without a change: confirmed
    service.saveDmdLayout(layout(display));
    display = service.getDirectB2SData(1, NAME).getDmdDisplayList().getFirst();
    assertThat(display.isEstimated()).isFalse();
    assertThat(display).hasToString("ScoreView[0: 0,50 400x100]");
    assertThat(Files.readString(file.toPath())).doesNotContain("StudioEstimated");
  }

  @Test
  void theEdgesOfTheDetectedAreaAreChecked() {
    // a cutout with a bright frame
    BufferedImage image = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
    java.awt.Graphics2D g = image.createGraphics();
    g.setColor(java.awt.Color.GRAY);
    g.fillRect(0, 0, 640, 360);
    g.setColor(java.awt.Color.BLACK);
    g.fillRect(100, 200, 440, 110);
    B2SDmdAreaDetector.Detection detection = B2SDmdAreaDetector.detectArea(image, 4f);
    assertThat(detection.closedSides()).isEqualTo(4);
    assertThat(detection.isReliable()).isTrue();
    assertThat(detection.area().getCenterX()).isCloseTo(320, org.assertj.core.api.Assertions.within(3d));
    assertThat(detection.area().getCenterY()).isCloseTo(255, org.assertj.core.api.Assertions.within(3d));

    // the lower edge of the image is not an edge of the cutout
    g.fillRect(100, 200, 440, 160);
    assertThat(B2SDmdAreaDetector.detectArea(image, 4f).closedSides()).isEqualTo(3);

    // dark artwork: the lower half of the image
    g.fillRect(0, 200, 640, 160);
    assertThat(B2SDmdAreaDetector.detectArea(image, 4f).isReliable()).isFalse();
    g.dispose();
  }

  @Test
  void anUncertainPositionIsMarked() throws Exception {
    // only black, there is no cutout
    writeDmdImage(400, 200);
    assertThat(service.placeScoreViewDmd(1, NAME, null)).isEqualTo(ScoreViewDmdResult.PLACED_UNCERTAIN);
    B2SDmdDisplay display = service.getDirectB2SData(1, NAME).getDmdDisplayList().getFirst();
    assertThat(display.isEstimated()).isTrue();
    assertThat(display.isUncertain()).isTrue();
  }

  @Test
  void theDmdIsPlacedWithTheShapeOfTheDisplay() throws Exception {
    writeDmdImage(400, 400);
    Game game = nixieTable(false, "30", "20");
    game.setRom("jetsons_004");
    assertThat(service.placeScoreViewDmd(1, NAME, game).isPlaced()).isTrue();
    B2SDmdDisplay display = service.getDirectB2SData(1, NAME).getDmdDisplayList().getFirst();
    assertThat((double) display.getWidth() / display.getHeight()).isCloseTo(2d, org.assertj.core.api.Assertions.within(0.05));
  }
}
