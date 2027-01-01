package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.commons.utils.AtomicFileWriter;
import de.mephisto.vpin.restclient.dmd.DMDInfoZone;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.ScreenMode;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.awt.Rectangle;
import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;

/**
 * The live DMD on PUP packs that fill the DMD or FullDMD screen. Until VPX 10.8, the window of Freezy or VPinMAME is shown
 * on top of the pack. VPX 10.9 draws everything into its score view window: the PUP plugin only adds the DMD to the pack if
 * its position is in the file {@value #DISPLAYS_PUP} of the pack.
 */
@Service
public class PupDmdService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final String DISPLAYS_PUP = "displays.pup";

  /**
   * A DMD that covers more of the window would hide the pack: the window has the size of the DMD, not of the screen.
   */
  private static final double MAX_COVERED_AREA = 0.8;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Lazy
  @Autowired
  private VPinScreenService vPinScreenService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  /**
   * @return true if the PUP pack of the VPX 10.9 table hides the DMD, but the position the DMD has in VPX 10.8 is known and
   * can be used, see {@link #writeDmdPosition(Game, Game)}
   */
  public boolean isDmdPositionMissing(@NonNull Game game) {
    File file = getMissingFile(game);
    return file != null && findArea(game, game, file) != null;
  }

  public boolean writeDmdPosition(@NonNull Game game) {
    return writeDmdPosition(game, game);
  }

  /**
   * Writes the position of the DMD for the PUP plugin of VPX 10.9, an existing file is never changed.
   *
   * @param source the table with the DMD position of VPX 10.8, the same one if it has no original
   * @return true if the file has been written
   */
  public boolean writeDmdPosition(@NonNull Game source, @NonNull Game target) {
    try {
      File file = getMissingFile(target);
      Rectangle area = file != null ? findArea(source, target, file) : null;
      if (area == null) {
        return false;
      }
      AtomicFileWriter.write(file, toJson(area).getBytes(StandardCharsets.UTF_8));
      LOG.info("Placed the DMD of \"{}\" on its PUP pack at {},{} {}x{}: {}", target.getGameDisplayName(), area.x, area.y, area.width, area.height, file.getAbsolutePath());
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to place the DMD of \"{}\" on its PUP pack: {}", target.getGameDisplayName(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * @return the displays.pup to create, null if there is one or the DMD is not hidden by the PUP pack
   */
  @Nullable
  private File getMissingFile(@NonNull Game game) {
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !emulator.isVpxEmulator() || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())
        || pupPacksService.isScanActive()) {
      return null;
    }
    //without ROM and FlexDMD there is no DMD to show
    if (StringUtils.isEmpty(game.getRom()) && game.getDMDType() == null) {
      return null;
    }
    PupPack pupPack = pupPacksService.getPupPack(game);
    if (pupPack == null || pupPack.getPupPackFolder() == null || pupPack.getScreensPup() == null || getScoreViewScreen(pupPack.getScreensPup()) == null) {
      return null;
    }
    File file = new File(pupPack.getPupPackFolder(), DISPLAYS_PUP);
    return file.exists() || !vpxSettingsService.isPluginEnabled(emulator, "PUP") ? null : file;
  }

  /**
   * The screen the PUP plugin shows in the score view window: the FullDMD (5) of the pack, the DMD (1) if it has none.
   * Screens that are off, only play music or are positioned on a screen of another window do not count.
   */
  @Nullable
  static VPinScreen getScoreViewScreen(@NonNull ScreensPub screens) {
    for (VPinScreen screen : new VPinScreen[]{VPinScreen.Menu, VPinScreen.DMD}) {
      ScreenMode mode = screens.getScreenMode(screen);
      boolean positioned = screens.getEntries().stream().filter(entry -> entry.getScreenNum() == screen.getCode())
          .map(ScreenEntry::getCustomPosSource)
          .anyMatch(source -> source != null && source != VPinScreen.Menu.getCode() && source != VPinScreen.DMD.getCode());
      if (mode != ScreenMode.off && mode != ScreenMode.MusicOnly && !positioned) {
        return screen;
      }
    }
    return null;
  }

  @Nullable
  private Rectangle findArea(@NonNull Game source, @NonNull Game target, @NonNull File file) {
    DMDInfoZone zone = dmdDeviceIniService.findVirtualDmdPosition(source);
    FrontendPlayerDisplay window = zone != null ? vPinScreenService.getScoreViewWindow(target) : null;
    if (window == null) {
      LOG.debug("No DMD position or no score view window for {}", file.getAbsolutePath());
      return null;
    }
    Rectangle dmd = new Rectangle(zone.getX(), zone.getY(), zone.getWidth(), zone.getHeight());

    //the screen the DMD is placed on in VPX 10.8: the one of the pack, or the window if it is at the same place
    PupPack pupPack = pupPacksService.getPupPack(target);
    VPinScreen screen = pupPack != null ? getScoreViewScreen(pupPack.getScreensPup()) : null;
    FrontendPlayerDisplay display = screen != null ? vPinScreenService.getFrontendDisplay(screen) : null;
    Rectangle area = display != null ? toWindowArea(dmd, toRectangle(display), window.getWidth(), window.getHeight()) : null;
    return area != null ? area : toWindowArea(dmd, toRectangle(window), window.getWidth(), window.getHeight());
  }

  @NonNull
  private static Rectangle toRectangle(@NonNull FrontendPlayerDisplay display) {
    return new Rectangle(display.getX(), display.getY(), display.getWidth(), display.getHeight());
  }

  /**
   * @param dmd    the DMD on the desktop
   * @param screen the screen with the DMD
   * @return the position relative to the screen, scaled to the size of the window. Null if the DMD is not on the screen or
   * would cover it
   */
  @Nullable
  static Rectangle toWindowArea(@NonNull Rectangle dmd, @NonNull Rectangle screen, int windowWidth, int windowHeight) {
    if (screen.isEmpty() || dmd.isEmpty() || windowWidth <= 0 || windowHeight <= 0 || !screen.contains(dmd.getCenterX(), dmd.getCenterY())) {
      return null;
    }
    Rectangle visible = screen.intersection(dmd);
    if ((double) visible.width * visible.height > MAX_COVERED_AREA * screen.width * screen.height) {
      return null;
    }
    double scaleX = (double) windowWidth / screen.width;
    double scaleY = (double) windowHeight / screen.height;
    return new Rectangle((int) Math.round((visible.x - screen.x) * scaleX), (int) Math.round((visible.y - screen.y) * scaleY),
        Math.max(1, (int) Math.round(visible.width * scaleX)), Math.max(1, (int) Math.round(visible.height * scaleY)));
  }

  @NonNull
  static String toJson(@NonNull Rectangle area) {
    return """
        {
          "Displays": [
            {
              "Target": "ScoreView",
              "X": %d,
              "Y": %d,
              "W": %d,
              "H": %d
            }
          ]
        }
        """.formatted(area.x, area.y, area.width, area.height);
  }
}
