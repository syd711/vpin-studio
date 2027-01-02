package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.restclient.dmd.DMDInfoZone;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.awt.Rectangle;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class PupDmdServiceTest {
  private static final String HEADER = "ScreenNum,ScreenDes,PlayList,PlayFile,Loopit,Active,Priority,CustomPos\n";

  @Mock
  private PupPacksService pupPacksService;
  @Mock
  private DMDDeviceIniService dmdDeviceIniService;
  @Mock
  private VPinScreenService vPinScreenService;
  @Mock
  private VpxSettingsService vpxSettingsService;
  @Mock
  private de.mephisto.vpin.server.games.GameLifecycleService gameLifecycleService;
  @InjectMocks
  private PupDmdService service;

  @TempDir
  File folder;

  private final Game game = new Game();

  @BeforeEach
  void setup() {
    GameEmulator emulator = new GameEmulator();
    emulator.setType(de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball);
    emulator.setEmulatorVersion("10.9.0");
    game.setEmulator(emulator);
    game.setRom("tmnt");
    game.setGameDisplayName("TMNT");
    when(vpxSettingsService.isPluginEnabled(any(), any())).thenReturn(true);
    DMDInfoZone zone = new DMDInfoZone();
    zone.setX(2660);
    zone.setY(200);
    zone.setWidth(800);
    zone.setHeight(200);
    when(dmdDeviceIniService.findVirtualDmdPosition(any())).thenReturn(zone);
    when(vPinScreenService.getScoreViewWindow(any())).thenReturn(display(2560, 0, 1000, 600));
  }

  private static FrontendPlayerDisplay display(int x, int y, int width, int height) {
    FrontendPlayerDisplay display = new FrontendPlayerDisplay(VPinScreen.DMD);
    display.setX(x);
    display.setY(y);
    display.setWidth(width);
    display.setHeight(height);
    return display;
  }

  private void pack(String rows) throws IOException {
    Files.writeString(new File(folder, "screens.pup").toPath(), HEADER + rows);
    when(pupPacksService.getPupPack(any())).thenReturn(new PupPack(folder));
  }

  @Test
  void write_fullDmdPack() throws IOException {
    pack("5,FullDMD,bg,bg.mp4,1,ForceBack,1,\n");
    assertThat(service.isDmdPositionMissing(game)).isTrue();

    assertThat(service.writeDmdPosition(game)).isTrue();
    File file = new File(folder, "displays.pup");
    assertThat(Files.readString(file.toPath()).replaceAll("\\s", ""))
        .isEqualTo("{\"Displays\":[{\"Target\":\"ScoreView\",\"X\":100,\"Y\":200,\"W\":800,\"H\":200}]}");

    //the file of the author or the user is kept
    Files.writeString(file.toPath(), "mine");
    assertThat(service.isDmdPositionMissing(game)).isFalse();
    assertThat(service.writeDmdPosition(game)).isFalse();
    assertThat(file).hasContent("mine");
  }

  @Test
  void write_isScaledFromTheScreenOfTheFrontend() throws IOException {
    pack("5,FullDMD,bg,bg.mp4,1,ForceBack,1,\n");
    when(vPinScreenService.getFrontendDisplay(VPinScreen.Menu)).thenReturn(display(2560, 0, 2000, 1200));
    assertThat(service.writeDmdPosition(game)).isTrue();
    assertThat(Files.readString(new File(folder, "displays.pup").toPath())).contains("\"X\": 50,").contains("\"Y\": 100,").contains("\"W\": 400,").contains("\"H\": 100");
  }

  @Test
  void nothingWithoutPositionOrScreen() throws IOException {
    pack("2,Backglass,bg,bg.mp4,1,ForceBack,1,\n5,FullDMD,bg,bg.mp4,1,Off,1,\n");
    assertThat(service.isDmdPositionMissing(game)).isFalse();

    pack("5,FullDMD,bg,bg.mp4,1,ForceBack,1,\n");
    when(dmdDeviceIniService.findVirtualDmdPosition(any())).thenReturn(null);
    assertThat(service.isDmdPositionMissing(game)).isFalse();
    assertThat(new File(folder, "displays.pup")).doesNotExist();
  }

  /**
   * A background image for the window of 1000x600 pixels
   */
  private void image(String name, boolean cutout) throws IOException {
    java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(1000, 600, java.awt.image.BufferedImage.TYPE_INT_RGB);
    java.awt.Graphics2D g = image.createGraphics();
    g.setColor(java.awt.Color.GRAY);
    g.fillRect(0, 0, 1000, 600);
    g.setColor(java.awt.Color.BLACK);
    if (cutout) {
      g.fillRect(200, 400, 600, 150);
    }
    else {
      g.fillRect(0, 300, 1000, 300);
    }
    g.dispose();
    File file = new File(folder, "bg/" + name);
    file.getParentFile().mkdirs();
    javax.imageio.ImageIO.write(image, "png", file);
  }

  @Test
  void aClearCutoutWinsOverThePositionOfVpx108() throws IOException {
    image("bg.png", true);
    pack("5,FullDMD,bg,bg.png,1,ForceBack,1,\n");
    assertThat(service.writeDmdPosition(game, game)).isTrue();
    tools.jackson.databind.JsonNode dmd = new tools.jackson.databind.ObjectMapper().readTree(new File(folder, "displays.pup")).path("Displays").path(0);
    assertThat(dmd.path("X").asInt()).isBetween(195, 210);
    assertThat(dmd.path("Y").asInt()).isBetween(395, 410);
    assertThat(dmd.path("W").asInt()).isBetween(580, 605);
    assertThat(dmd.path("H").asInt()).isBetween(140, 155);
    assertThat(service.isDmdPositionUncertain(game)).isFalse();
  }

  @Test
  void anUnclearAreaIsOnlyUsedWithoutThePositionOfVpx108() throws IOException {
    image("bg.png", false);
    pack("5,FullDMD,bg,bg.png,1,ForceBack,1,\n");
    assertThat(service.writeDmdPosition(game, game)).isTrue();
    File file = new File(folder, "displays.pup");
    assertThat(Files.readString(file.toPath())).contains("\"X\": 100,").contains("\"Y\": 200,").doesNotContain("StudioUncertain");

    // not without being asked for, e.g. if the table is copied
    Files.delete(file.toPath());
    when(dmdDeviceIniService.findVirtualDmdPosition(any())).thenReturn(null);
    assertThat(service.writeDmdPosition(game, game)).isFalse();
    assertThat(file).doesNotExist();

    assertThat(service.writeDmdPosition(game)).isTrue();
    assertThat(service.isDmdPositionUncertain(game)).isTrue();
    String position = Files.readString(file.toPath()).replaceAll("\\s", "").replaceAll(",\"StudioUncertain\":true", "");
    assertThat(service.confirmDmdPosition(game)).isTrue();
    assertThat(service.isDmdPositionUncertain(game)).isFalse();
    assertThat(Files.readString(file.toPath()).replaceAll("\\s", "")).isEqualTo(position);
    assertThat(service.confirmDmdPosition(game)).isFalse();
  }

  @Test
  void mediaIsMeasuredInTheBackground() throws IOException {
    game.setId(7);
    image("bg.png", true);
    Files.writeString(new File(folder, "triggers.pup").toPath(), "ID,Active,Descript,Trigger,ScreenNum,PlayList,PlayFile,Volume,Priority,Length,Counter,RestSeconds,Loop,Defaults\n"
        + "1,1,Startup,D0,5,bg,,,1,,,,SetBG,0\n");
    pack("5,FullDMD,,,1,ForceBack,1,\n");
    when(dmdDeviceIniService.findVirtualDmdPosition(any())).thenReturn(null);
    assertThat(service.isDmdPositionMissing(game)).isFalse();
    org.mockito.Mockito.verify(gameLifecycleService, org.mockito.Mockito.timeout(10000))
        .notifyGameAssetsChanged(7, de.mephisto.vpin.restclient.assets.AssetType.PUP_PACK, null);
    assertThat(service.isDmdPositionMissing(game)).isTrue();
  }

  @Test
  void scoreViewScreen() throws IOException {
    pack("5,FullDMD,,,1,MusicOnly,1,\n1,DMD,,,1,Show,1,\n");
    assertThat(PupDmdService.getScoreViewScreen(new PupPack(folder).getScreensPup())).isEqualTo(VPinScreen.DMD);
    //drawn on the backglass window
    pack("5,FullDMD,,,1,ForceOn,1,\"2,0,0,50,50\"\n");
    assertThat(PupDmdService.getScoreViewScreen(new PupPack(folder).getScreensPup())).isNull();
  }

  @Test
  void windowArea_notOnTheScreenOrCoveringIt() {
    Rectangle screen = new Rectangle(0, 0, 1000, 600);
    assertThat(PupDmdService.toWindowArea(new Rectangle(2000, 0, 400, 100), screen, 1000, 600)).isNull();
    assertThat(PupDmdService.toWindowArea(new Rectangle(0, 0, 1000, 580), screen, 1000, 600)).isNull();
    assertThat(PupDmdService.toWindowArea(new Rectangle(-10, 0, 400, 100), screen, 1000, 600)).isEqualTo(new Rectangle(0, 0, 390, 100));
  }
}
