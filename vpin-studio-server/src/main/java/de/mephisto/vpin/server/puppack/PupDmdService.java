package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.commons.utils.AtomicFileWriter;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.dmd.DMDInfoZone;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.ScreenMode;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.directb2s.B2SDmdAreaDetector;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.vpx.VideoDisplays;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.awt.Rectangle;
import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The live DMD on PUP packs that fill the DMD or FullDMD screen. Until VPX 10.8, the window of Freezy or VPinMAME is shown
 * on top of the pack. VPX 10.9 draws everything into its score view window: the PUP plugin only adds the DMD to the pack if
 * its position is in the file {@value #DISPLAYS_PUP} of the pack.
 * <p>
 * A clear cutout in the media of the pack ({@link PupDmdDetector}) wins over the position of VPX 10.8, which may belong to
 * other media. A dark area without clear edges is only used if there is no such position and the user asks for it.
 */
@Service
public class PupDmdService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final String DISPLAYS_PUP = "displays.pup";

  /**
   * A DMD that covers more of the window would hide the pack: the window has the size of the DMD, not of the screen.
   */
  private static final double MAX_COVERED_AREA = 0.8;

  /**
   * Marks an uncertain position. The PUP plugin ignores it and removes it when the displays are saved in the game.
   */
  static final String KEY_UNCERTAIN = "StudioUncertain";

  /** the measured media, empty if no area was found. Reading the frames of a video takes about a second */
  private final Map<String, Optional<B2SDmdAreaDetector.Detection>> measured = new ConcurrentHashMap<>();
  private final Set<String> measuring = ConcurrentHashMap.newKeySet();
  private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
    Thread thread = new Thread(r, "PUP DMD Detector");
    thread.setDaemon(true);
    thread.setPriority(Thread.MIN_PRIORITY);
    return thread;
  });

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Lazy
  @Autowired
  private VPinScreenService vPinScreenService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Lazy
  @Autowired
  private GameLifecycleService gameLifecycleService;

  /**
   * @return true if the PUP pack of the VPX 10.9 table hides the DMD, but the position the DMD has in VPX 10.8 is known or
   * an area for it was found on the media of the pack, see {@link #writeDmdPosition(Game)}. The media is measured in the
   * background, the table is validated again afterwards.
   */
  public boolean isDmdPositionMissing(@NonNull Game game) {
    File file = getMissingFile(game);
    if (file == null) {
      return false;
    }
    if (findArea(game, game, file) != null) {
      return true;
    }
    Media media = findMedia(game);
    if (media == null) {
      return false;
    }
    Optional<B2SDmdAreaDetector.Detection> detection = measured.get(media.key());
    if (detection == null) {
      if (measuring.add(media.key())) {
        executor.submit(() -> {
          try {
            if (measure(media) != null) {
              gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.PUP_PACK, null);
            }
          }
          catch (Exception e) {
            LOG.error("Failed to search the DMD on the PUP pack of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
          }
          finally {
            measuring.remove(media.key());
          }
        });
      }
      return false;
    }
    return detection.isPresent();
  }

  /**
   * @return true if the DMD has been placed on an area without clear edges and the user has not confirmed it yet
   */
  public boolean isDmdPositionUncertain(@NonNull Game game) {
    File file = getDisplaysFile(game);
    return file != null && file.isFile() && readDisplays(file).contains(KEY_UNCERTAIN);
  }

  /**
   * @return true if the position was uncertain
   */
  public boolean confirmDmdPosition(@NonNull Game game) {
    File file = getDisplaysFile(game);
    String json = file != null && file.isFile() ? readDisplays(file) : "";
    if (!json.contains(KEY_UNCERTAIN)) {
      return false;
    }
    try {
      ObjectMapper mapper = new ObjectMapper();
      JsonNode root = mapper.readTree(json);
      for (JsonNode display : root.path("Displays")) {
        if (display instanceof ObjectNode node) {
          node.remove(KEY_UNCERTAIN);
        }
      }
      AtomicFileWriter.write(file, mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(root));
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to confirm the DMD position in {}: {}", file.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  @NonNull
  private static String readDisplays(@NonNull File file) {
    try {
      return Files.readString(file.toPath());
    }
    catch (Exception e) {
      LOG.warn("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage());
      return "";
    }
  }

  /**
   * Requested by the user: an uncertain area is used too if there is nothing better.
   */
  public boolean writeDmdPosition(@NonNull Game game) {
    return writeDmdPosition(game, game, true);
  }

  /**
   * Writes the position of the DMD for the PUP plugin of VPX 10.9, an existing file is never changed.
   *
   * @param source the table with the DMD position of VPX 10.8, the same one if it has no original
   * @return true if the file has been written
   */
  public boolean writeDmdPosition(@NonNull Game source, @NonNull Game target) {
    return writeDmdPosition(source, target, false);
  }

  private boolean writeDmdPosition(@NonNull Game source, @NonNull Game target, boolean uncertainAllowed) {
    try {
      File file = getMissingFile(target);
      if (file == null) {
        return false;
      }
      Media media = findMedia(target);
      B2SDmdAreaDetector.Detection detection = media != null ? measure(media) : null;
      Rectangle area = detection != null && detection.isReliable() ? detection.area() : findArea(source, target, file);
      boolean uncertain = area == null && detection != null && uncertainAllowed;
      if (uncertain) {
        area = detection.area();
      }
      if (area == null) {
        return false;
      }
      AtomicFileWriter.write(file, toJson(area, uncertain).getBytes(StandardCharsets.UTF_8));
      LOG.info("Placed the DMD of \"{}\" on its PUP pack at {},{} {}x{} ({}): {}", target.getGameDisplayName(), area.x, area.y, area.width, area.height,
          uncertain ? "uncertain" : detection != null && detection.isReliable() ? "detected" : "VPX 10.8", file.getAbsolutePath());
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to place the DMD of \"{}\" on its PUP pack: {}", target.getGameDisplayName(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * The media of the pack on the score view window, as the PUP plugin shows it.
   */
  private record Media(@NonNull File file, int windowWidth, int windowHeight, float aspectRatio) {
    @NonNull
    private String key() {
      return file.getAbsolutePath() + "|" + file.length() + "|" + file.lastModified() + "|" + windowWidth + "x" + windowHeight + "|" + aspectRatio;
    }
  }

  @Nullable
  private Media findMedia(@NonNull Game game) {
    PupPack pupPack = pupPacksService.getPupPack(game);
    VPinScreen screen = pupPack != null ? getScoreViewScreen(pupPack.getScreensPup()) : null;
    File file = screen != null ? PupDmdDetector.findMedia(pupPack, screen) : null;
    FrontendPlayerDisplay window = file != null ? vPinScreenService.getScoreViewWindow(game) : null;
    return window != null ? new Media(file, window.getWidth(), window.getHeight(), VideoDisplays.getAspectRatio(game)) : null;
  }

  private B2SDmdAreaDetector.@Nullable Detection measure(@NonNull Media media) {
    return measured.computeIfAbsent(media.key(), key -> {
      B2SDmdAreaDetector.Detection detection = PupDmdDetector.detect(media.file(), media.windowWidth(), media.windowHeight(), media.aspectRatio());
      boolean covered = detection != null && (double) detection.area().width * detection.area().height > MAX_COVERED_AREA * media.windowWidth() * media.windowHeight();
      return Optional.ofNullable(covered ? null : detection);
    }).orElse(null);
  }

  /**
   * @return the displays.pup to create, null if there is one or the DMD is not hidden by the PUP pack
   */
  @Nullable
  private File getMissingFile(@NonNull Game game) {
    File file = getDisplaysFile(game);
    return file == null || file.exists() ? null : file;
  }

  /**
   * @return the displays.pup of the pack, which may not exist, null if the DMD is not hidden by the PUP pack
   */
  @Nullable
  private File getDisplaysFile(@NonNull Game game) {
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
    return vpxSettingsService.isPluginEnabled(emulator, "PUP") ? new File(pupPack.getPupPackFolder(), DISPLAYS_PUP) : null;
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
  static String toJson(@NonNull Rectangle area, boolean uncertain) {
    return """
        {
          "Displays": [
            {
              "Target": "ScoreView",
              "X": %d,
              "Y": %d,
              "W": %d,
              "H": %d%s
            }
          ]
        }
        """.formatted(area.x, area.y, area.width, area.height, uncertain ? ",\n      \"" + KEY_UNCERTAIN + "\": true" : "");
  }
}
