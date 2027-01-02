package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.commons.utils.AtomicFileWriter;
import de.mephisto.vpin.commons.utils.FileVersion;
import de.mephisto.vpin.restclient.directb2s.*;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.ValidationStateFactory;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.MimeTypeUtil;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.VPinStudioException;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.emulators.EmulatorChangeListener;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.BackglassNamingHelper;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.server.vpx.VideoDisplays;
import de.mephisto.vpin.server.vpx.VpxSettingsCheckService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import de.mephisto.vpin.server.system.VidUtil;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOCase;
import org.apache.commons.io.filefilter.DirectoryFileFilter;
import org.apache.commons.io.filefilter.IOFileFilter;
import org.apache.commons.io.filefilter.SuffixFileFilter;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class BackglassService implements InitializingBean, EmulatorChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassService.class);

  private final static String SCREENRES_V2 = "# V2.0.0";

  /** the output mode of a disabled VPX window */
  private static final String SCORE_VIEW_DISABLED = "0";

  @Autowired
  private SystemService systemService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private DOFLinxService dofLinxService;

  @Autowired
  private BackglassValidationService backglassValidationService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  /**
   * The default filename ScreenRes.txt can be altered by setting the registry key
   * Software\B2S\B2SScreenResFileNameOverride to a different filename.
   * Read once
   */
  private String screenresTxt;

  /**
   * Cache between filename and data
   */
  private final Map<String, DirectB2S> cacheDirectB2SVersion = new ConcurrentHashMap<>();

  /**
   * Parsed data by emulator and path. Size and date are kept along, so any rewrite of the file, by studio or not
   * (upload, restore, explorer...), invalidates the entry.
   */
  private record CachedData(long length, long lastModified, DirectB2SData data) {
  }

  private final Map<String, CachedData> cacheDirectB2SData = new ConcurrentHashMap<>();

  /**
   * The resolved backglass server folder, its lookup may walk the VPX installation folders
   */
  private volatile File backglassServerFolder;

  /**
   * Background and DMD base64 images of the most recently parsed backglasses, kept small as images are big
   */
  private static final int IMAGES_CACHE_SIZE = 2;
  private final Map<String, String[]> cacheImagesBase64 = Collections.synchronizedMap(new LinkedHashMap<>(IMAGES_CACHE_SIZE + 1, 0.75f, true) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<String, String[]> eldest) {
      return size() > IMAGES_CACHE_SIZE;
    }
  });

  /** The settings of the B2S server, not used in Standalone mode */
  private DirectB2ServerSettings serverSettings;

  /** Standalone mode: the settings by emulator, see {@link #getServerSettings(GameEmulator)} */
  private final Map<String, DirectB2ServerSettings> standaloneServerSettings = new ConcurrentHashMap<>();

  private Map<String, DirectB2STableSettings> cacheB2STableSettings = new ConcurrentHashMap<>();

  /**
   * The lines of the global screen res file, it is requested for every screen preview in Standalone mode
   */
  private volatile @Nullable CachedScreenRes cachedGlobalScreenRes;

  private record CachedScreenRes(@NonNull String path, long lastModified, long length, @NonNull List<String> lines) {
    boolean isValid(@NonNull File file) {
      return path.equals(file.getAbsolutePath()) && lastModified == file.lastModified() && length == file.length();
    }
  }


  public boolean clearCache() {
    backglassServerFolder = null;
    reloadDirectB2SAndVersions();
    try {
      reloadTableSettings();
    }
    catch (Exception e) {
      LOG.error("Failed to load the backglass server settings: {}", e.getMessage(), e);
    }
    cacheDirectB2SData.clear();
    cacheImagesBase64.clear();
    return true;
  }

  public DirectB2SData getDirectB2SData(int emuId, String filename) {
    File b2sFile = getB2sFile(emuId, filename);
    if (b2sFile == null) {
      return null;
    }
    return getDirectB2SData(b2sFile, emuId, filename);
  }

  /**
   * Manage case where no B2SFile is active for a game, then take first one
   */
  public DirectB2SData getDirectB2SData(@Nullable Game game) {
    if (game != null) {
      // for VPX 10.8.1 tables stored in a subfolder, the backglass name must be relative to the tables folder,
      // as it is resolved against it later on (e.g. for the preview images)
      String relativeFilename = BackglassNamingHelper.getRelativeBackglassFileName(game);
      String baseName = FileUtils.baseUniqueFile(relativeFilename);
      DirectB2S b2s = cacheDirectB2SVersion.get(game.getEmulatorId() + "@" + baseName.replaceAll("\\\\", "/"));
      if (b2s == null) {
        b2s = reloadDirectB2SAndVersions(game.getEmulator(), game.isZenGame() ? game.getGameFileName() : relativeFilename);
      }
      if (b2s != null) {
        if (b2s.isEnabled()) {
          File directB2SFile = game.getDirectB2SFile();
          return getDirectB2SData(directB2SFile, game.getEmulatorId(), relativeFilename);
        }
        else {
          // versions are relative to the backglass folder already
          String directB2SFileName = b2s.getVersion(0);
          File directB2SFile = getB2sFile(game.getEmulatorId(), directB2SFileName);
          if (directB2SFile != null) {
            return getDirectB2SData(directB2SFile, game.getEmulatorId(), directB2SFileName);
          }
        }
      }
    }
    //else
    return new DirectB2SData();
  }

  private DirectB2SData getDirectB2SData(@NonNull File directB2SFile, int emulatorId, String filename) {
    CachedData cached = cacheDirectB2SData.get(dataCacheKey(emulatorId, directB2SFile));
    if (cached != null && cached.length() == directB2SFile.length() && cached.lastModified() == directB2SFile.lastModified()) {
      return cached.data();
    }
    DirectB2SDataExtractor extractor = new DirectB2SDataExtractor();
    DirectB2SData data = extractor.extractData(directB2SFile, emulatorId, toRelativeName(emulatorId, directB2SFile, filename));

    // now fill images dimension
    try {
      extractBackgroundData(data, extractor.getBackgroundBase64());
    }
    catch (Exception e) {
      LOG.error("Cannot extract background dimension of {}: {}", directB2SFile.getAbsolutePath(), e.getMessage());
      data.setBackgroundAvailable(false);
    }
    try {
      exportDMDData(data, extractor.getDmdBase64());
    }
    catch (Exception e) {
      LOG.error("Cannot extract DMD dimension of {}: {}", directB2SFile.getAbsolutePath(), e.getMessage());
      data.setDmdImageAvailable(false);
    }

    cacheAdd(emulatorId, directB2SFile, data);
    // keep the images as previews are usually requested right after the data
    imagesCacheAdd(directB2SFile, extractor);
    return data;
  }

  private void extractBackgroundData(DirectB2SData data, String backgroundBase64) throws IOException {
    if (backgroundBase64 != null) {
      Dimension size = readImageSize(backgroundBase64);
      data.setBackgroundWidth(size.width);
      data.setBackgroundHeight(size.height);
    }
    else {
      data.setBackgroundWidth(0);
      data.setBackgroundHeight(0);
    }
  }

  private void exportDMDData(DirectB2SData data, String dmdBase64) throws IOException {
    if (data.isDmdImageAvailable()) {
      if (dmdBase64 != null) {
        Dimension size = readImageSize(dmdBase64);
        data.setDmdWidth(size.width);
        data.setDmdHeight(size.height);
      }
      else {
        data.setDmdWidth(0);
        data.setDmdHeight(0);
      }
    }
  }

  /**
   * Reads the dimension of a base64 encoded image from its header only. Backglass images are big, decoding the
   * whole raster just to get the size is expensive, so only the beginning of the data is decoded first.
   */
  static Dimension readImageSize(String base64) throws IOException {
    String sanitized = sanitizeBase64(base64);
    int prefixLength = 256 * 1024;
    if (sanitized.length() > prefixLength) {
      StringBuilder prefix = new StringBuilder(prefixLength);
      for (int i = 0; i < prefixLength; i++) {
        char c = sanitized.charAt(i);
        if (!Character.isWhitespace(c)) {
          prefix.append(c);
        }
      }
      prefix.setLength(prefix.length() - prefix.length() % 4);
      try {
        Dimension size = readImageSize(Base64.getDecoder().decode(prefix.toString()));
        if (size != null) {
          return size;
        }
      }
      catch (Exception e) {
        // header not in the prefix or unexpected characters, fallback to full decoding
      }
    }
    Dimension size = readImageSize(Base64.getMimeDecoder().decode(sanitized));
    if (size == null) {
      throw new IOException("Unsupported image format");
    }
    return size;
  }

  @Nullable
  private static Dimension readImageSize(byte[] bytes) throws IOException {
    try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
      if (readers.hasNext()) {
        ImageReader reader = readers.next();
        try {
          reader.setInput(iis, true, true);
          return new Dimension(reader.getWidth(0), reader.getHeight(0));
        }
        finally {
          reader.dispose();
        }
      }
    }
    return null;
  }

  private static String sanitizeBase64(String base64) {
    if (base64 != null && base64.startsWith("data:image")) {
      return base64.substring(base64.indexOf(",") + 1);
    }
    return base64;
  }

  /**
   * The folder the backglass file names of the emulator are relative to: the tables folder for VPX,
   * the DOFLinx backglass folder for Zen emulators.
   */
  @Nullable
  private File getBackglassFolder(@Nullable GameEmulator emulator) {
    if (emulator == null) {
      return null;
    }
    if (emulator.isZenEmulator()) {
      return dofLinxService.getBackglassesFolder(emulator);
    }
    String dir = emulator.getBackglassDirectory();
    return StringUtils.isEmpty(dir) ? null : new File(dir);
  }

  @NonNull
  private File requireBackglassFolder(@Nullable GameEmulator emulator) {
    File folder = getBackglassFolder(emulator);
    if (folder == null) {
      throw new IllegalStateException("No backglass folder found for emulator " + (emulator != null ? emulator.getName() : "-"));
    }
    return folder;
  }

  @Nullable
  private File getB2sFile(int emuId, String filename) {
    File folder = getBackglassFolder(emulatorService.getGameEmulator(emuId));
    return folder != null ? new File(folder, filename) : null;
  }

  /**
   * The name of the file relative to the backglass folder of the emulator, so that the data of a file always
   * carries the same name, whatever name the caller used.
   */
  private String toRelativeName(int emulatorId, File b2sFile, String fallback) {
    File folder = getBackglassFolder(emulatorService.getGameEmulator(emulatorId));
    if (folder != null) {
      try {
        Path relative = folder.toPath().toAbsolutePath().normalize().relativize(b2sFile.toPath().toAbsolutePath().normalize());
        String rel = relative.toString();
        if (!rel.isEmpty() && !relative.startsWith("..")) {
          if (fallback != null && FilenameUtils.separatorsToSystem(fallback).equalsIgnoreCase(rel)) {
            return fallback;
          }
          return rel;
        }
      }
      catch (IllegalArgumentException e) {
        // other root, keep the fallback
      }
    }
    return fallback;
  }

  @Nullable
  public String getBackgroundBase64(int emuId, String filename) {
    File b2sFile = getB2sFile(emuId, filename);
    if (b2sFile != null && b2sFile.exists()) {
      return getImagesBase64(b2sFile, emuId, filename)[0];
    }
    return null;
  }

  /**
   * Background of the backglass actually used by the game, whatever its name and type
   */
  @Nullable
  public String getBackgroundBase64(@NonNull Game game) {
    File b2sFile = game.getDirectB2SFile();
    if (b2sFile.exists()) {
      return getImagesBase64(b2sFile, game.getEmulatorId(), b2sFile.getName())[0];
    }
    return null;
  }

  @Nullable
  public String getDmdBase64(int emuId, String filename) {
    File b2sFile = getB2sFile(emuId, filename);
    if (b2sFile != null && b2sFile.exists()) {
      return getImagesBase64(b2sFile, emuId, filename)[1];
    }
    return null;
  }

  /**
   * Returns the background and DMD base64 images, parsing the file only when not recently done.
   * Backglasses, especially .B2SPro ones, can be 30MB+ so a full parse per preview is expensive.
   */
  private String[] getImagesBase64(@NonNull File b2sFile, int emuId, String filename) {
    String[] images = cacheImagesBase64.get(imagesCacheKey(b2sFile));
    if (images == null) {
      DirectB2SDataExtractor extractor = new DirectB2SDataExtractor();
      extractor.extractData(b2sFile, emuId, filename);
      images = imagesCacheAdd(b2sFile, extractor);
    }
    return images;
  }

  public boolean setDmdImage(int emuId, String filename, String file, String dmdBase64) {
    File b2sFile = getB2sFile(emuId, filename);
    if (b2sFile != null && b2sFile.exists()) {
      try {
        List<B2SDmdDisplay> displays = fitDmdDisplays(getDirectB2SData(b2sFile, emuId, filename), dmdBase64);
        new DirectB2SDataUpdater().updateDmdImage(b2sFile, file, dmdBase64, displays, false);
        // clean cache
        cacheRemove(emuId, b2sFile);
        return true;
      }
      catch (Exception e) {
        LOG.error("Error while updating {}", filename, e);
      }
    }
    return false;
  }


  /** the B2S plugin uses this size for backglasses without a DMD image */
  private static final Dimension DEFAULT_DMD_IMAGE_SIZE = new Dimension(1024, 768);

  /**
   * The DMDs of the B2S plugin on the DMD image are placed in pixels of the image, so they have to follow a new image of
   * another size. Their center is kept relative to the image and their aspect ratio does not change. They are removed
   * together with the image.
   *
   * @param dmdBase64 the new DMD image, null if it is removed
   * @return all DMDs of the backglass, null if nothing has to be changed
   */
  @Nullable
  private static List<B2SDmdDisplay> fitDmdDisplays(@Nullable DirectB2SData data, @Nullable String dmdBase64) {
    if (data == null || data.getDmdDisplayList().stream().noneMatch(B2SDmdDisplay::isScoreView)) {
      return null;
    }
    if (dmdBase64 == null) {
      return data.getDmdDisplayList().stream().filter(d -> !d.isScoreView()).toList();
    }

    BufferedImage image = null;
    try {
      image = ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(sanitizeBase64(dmdBase64))));
    }
    catch (IOException | IllegalArgumentException e) {
      LOG.warn("Cannot read the new DMD image of {}: {}", data.getFilename(), e.getMessage());
    }
    if (image == null) {
      return null;
    }
    boolean sizeKnown = data.isDmdImageAvailable() && data.getDmdWidth() > 0 && data.getDmdHeight() > 0;
    double scaleX = image.getWidth() / (double) (sizeKnown ? data.getDmdWidth() : DEFAULT_DMD_IMAGE_SIZE.width);
    double scaleY = image.getHeight() / (double) (sizeKnown ? data.getDmdHeight() : DEFAULT_DMD_IMAGE_SIZE.height);
    if (scaleX == 1 && scaleY == 1) {
      return null;
    }
    double scale = Math.min(scaleX, scaleY);
    List<B2SDmdDisplay> displays = new ArrayList<>();
    for (B2SDmdDisplay display : data.getDmdDisplayList()) {
      if (!display.isScoreView()) {
        displays.add(display);
        continue;
      }
      double width = display.getWidth() * scale;
      double height = display.getHeight() * scale;
      double centerX = (display.getX() + display.getWidth() / 2.0) * scaleX;
      double centerY = (display.getY() + display.getHeight() / 2.0) * scaleY;
      B2SDmdDisplay moved = new B2SDmdDisplay(display.getIndex(), true, (int) Math.round(centerX - width / 2), (int) Math.round(centerY - height / 2),
          Math.max(1, (int) Math.round(width)), Math.max(1, (int) Math.round(height)));
      moved.setEstimated(display.isEstimated());
      moved.setUncertain(display.isUncertain());
      displays.add(moved);
    }
    LOG.info("Moved the DMDs of {} for the new DMD image: {}", data.getFilename(), displays);
    return displays;
  }

  /**
   * Sets which plugin of VPX 10.9 draws the score view of the emulator: a DMD image of a backglass is only shown if B2S
   * does, and it shows a DMD only if one is placed on it. The ini of the table can enable or disable the score view and
   * override the priorities. The DMD image is not needed if the table hides the score view, or if the score view is
   * disabled for all tables and the DMD is placed on the backglass image instead.
   */
  private void setScoreViewState(@NonNull DirectB2SDetail detail, @NonNull DirectB2SData data, @Nullable GameEmulator emulator, @Nullable Game game) {
    if (emulator == null || !isB2SPluginUsed(detail.getEmulatorId(), game)) {
      return;
    }
    if (game != null && isPluginEnabled(emulator, game, "Nixie")) {
      detail.setLcdTable(VideoDisplays.isLcdTable(game));
      detail.setNixieLayout(VideoDisplays.hasOwnLayout(game));
    }
    VpxSettingsCheck.DisplayCheck scoreView = VpxSettingsCheckService.checkScoreView(vpxSettingsService.getCachedIniValues(emulator), emulator, game);
    String tableOutput = game != null ? getTableScoreViewOutput(game) : null;
    if (tableOutput != null ? !SCORE_VIEW_DISABLED.equals(tableOutput) : scoreView.isEnabled()) {
      detail.setB2sScoreView(scoreView.hasB2SBeforeNixie());
      detail.setB2sScoreViewHidden(!scoreView.hasB2SBeforeNixie());
      List<B2SDmdDisplay> estimated = data.getDmdDisplayList().stream().filter(display -> display.isScoreView() && display.isEstimated()).toList();
      detail.setDmdPositionEstimated(detail.isB2sScoreView() && !estimated.isEmpty());
      detail.setDmdPositionUncertain(detail.isDmdPositionEstimated() && estimated.stream().allMatch(B2SDmdDisplay::isUncertain));
    }
    else {
      boolean hiddenForTable = tableOutput != null;
      boolean dmdOnBackglass = data.getDmdDisplayList().stream().anyMatch(display -> !display.isScoreView());
      detail.setDmdImageUnused(hiddenForTable || dmdOnBackglass);
      // same condition as the warning of the DMD position dialog, score displays are for games without DMD
      detail.setNoVisibleDmd(hiddenForTable && !dmdOnBackglass && data.isBackgroundAvailable() && data.getNbScores() == 0
          && !BackglassFileType.isB2SPro(detail.getFilename()) && isPluginDmd(game));
    }
  }

  @Nullable
  private String getTableScoreViewOutput(@NonNull Game game) {
    VpxSettingsCheck.DisplayWindow window = VpxSettingsCheck.DisplayWindow.ScoreView;
    return vpxSettingsService.getTableIniValue(game, window.name(), window.getOutputKey());
  }

  /**
   * Places a DMD on the DMD image of the backglass for the B2S plugin of VPX 10.9, like "Detect position" of the
   * in-game editor of the plugin does. If no DMD area is found, an area with the aspect
   * ratio of the score display (usually 4:1) is centered on the image. It is marked then, like an area without clear
   * edges, so that the user is asked to check it.
   * Nothing is changed if a DMD has been placed already, for .B2SPro files, for backglasses without DMD image and for
   * backglasses with score displays (games without DMD). The original file is kept as ".backup".
   * Tables whose ScoreView is or should be drawn by the Nixie plugin are skipped too: tables with their own layout, and
   * LCD tables if Nixie has the higher priority.
   *
   * @param game the table of the backglass, null if there is none
   */
  @NonNull
  public ScoreViewDmdResult placeScoreViewDmd(int emuId, String filename, @Nullable Game game) {
    File b2sFile = getB2sFile(emuId, filename);
    if (b2sFile == null || !b2sFile.isFile()) {
      LOG.warn("Cannot place a DMD on {}, the file does not exist", filename);
      return ScoreViewDmdResult.FAILED;
    }
    if (BackglassFileType.isB2SPro(b2sFile.getName())) {
      return ScoreViewDmdResult.SKIPPED;
    }
    try {
      DirectB2SData data = getDirectB2SData(b2sFile, emuId, filename);
      if (data == null) {
        LOG.warn("Cannot place a DMD on {}, the file cannot be read", b2sFile.getAbsolutePath());
        return ScoreViewDmdResult.FAILED;
      }
      if (!data.isDmdImageAvailable() || data.getDmdDisplays() > 0 || data.getNbScores() > 0) {
        return ScoreViewDmdResult.SKIPPED;
      }
      if (game != null && isNixieScoreView(game)) {
        LOG.info("Skipped {}, the score view of \"{}\" is drawn by the Nixie plugin", b2sFile.getAbsolutePath(), game.getGameDisplayName());
        return ScoreViewDmdResult.SKIPPED;
      }
      float aspectRatio = VideoDisplays.getAspectRatio(game);
      BufferedImage image = readImage(b2sFile, emuId, filename, true);
      if (image == null) {
        LOG.warn("Cannot place a DMD on {}, the DMD image cannot be read", b2sFile.getAbsolutePath());
        return ScoreViewDmdResult.FAILED;
      }
      B2SDmdAreaDetector.Detection detection = B2SDmdAreaDetector.detectArea(image, aspectRatio);
      ScoreViewDmdResult result = detection == null ? ScoreViewDmdResult.PLACED_CENTERED
          : detection.isReliable() ? ScoreViewDmdResult.PLACED : ScoreViewDmdResult.PLACED_UNCERTAIN;
      Rectangle area;
      if (detection != null) {
        area = detection.area();
      }
      else {
        area = B2SDmdAreaDetector.centered(image.getWidth(), image.getHeight(), aspectRatio);
        LOG.info("No DMD area found on the DMD image of {}, centered on the image", b2sFile.getAbsolutePath());
      }
      new DirectB2SDataUpdater().addScoreViewDmdDisplay(b2sFile, area, switch (result) {
        case PLACED_CENTERED -> DirectB2SDataUpdater.ESTIMATED_CENTERED;
        case PLACED_UNCERTAIN -> DirectB2SDataUpdater.ESTIMATED_UNCERTAIN;
        default -> null;
      }, true);
      cacheRemove(emuId, b2sFile);
      LOG.info("Placed the score view DMD of {} at {},{} {}x{}, closed sides: {}", b2sFile.getAbsolutePath(), area.x, area.y, area.width, area.height,
          detection != null ? detection.closedSides() : "-");
      return result;
    }
    catch (Exception e) {
      LOG.error("Failed to place the score view DMD of {}: {}", b2sFile.getAbsolutePath(), e.getMessage(), e);
      return ScoreViewDmdResult.FAILED;
    }
  }

  private boolean isNixieScoreView(@NonNull Game game) {
    GameEmulator emulator = emulatorService.getGameEmulator(game.getEmulatorId());
    if (emulator == null || !isPluginEnabled(emulator, game, "Nixie")) {
      return false;
    }
    if (VideoDisplays.hasOwnLayout(game)) {
      return true;
    }
    return VideoDisplays.isLcdTable(game)
        && !VpxSettingsCheckService.checkScoreView(vpxSettingsService.getCachedIniValues(emulator), emulator, game).hasB2SBeforeNixie();
  }

  /**
   * @return true if the table has a Nixie layout file (.nix) for the ScoreView, but the DMD image of its backglass is
   * shown instead, because the backglass plugin has the higher priority
   */
  public boolean isNixieLayoutHidden(@NonNull Game game) {
    GameEmulator emulator = emulatorService.getGameEmulator(game.getEmulatorId());
    if (!isB2SPluginEmulator(emulator) || !isBackglassPluginEnabled(emulator, game) || !isPluginEnabled(emulator, game, "Nixie")
        || !VideoDisplays.hasScoreViewLayout(game)) {
      return false;
    }
    B2SDmdLayout layout = getDmdLayout(game);
    return layout.isScoreViewEnabled() && layout.isB2sBeforeNixie() && layout.getDmdWidth() > 0;
  }

  /**
   * @return the DMD or backglass image of the file, null if there is none or it cannot be read
   */
  @Nullable
  private BufferedImage readImage(@NonNull File b2sFile, int emuId, String filename, boolean dmd) throws IOException {
    String base64 = getImagesBase64(b2sFile, emuId, filename)[dmd ? 1 : 0];
    return base64 != null ? ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(sanitizeBase64(base64)))) : null;
  }

  //--------------------------------------------------
  // DMD LAYOUT (VPX 10.9)

  /**
   * @return true if the plugins of VPX 10.9 draw the backglass and the DMD, so that the position of the DMD is saved in
   * the backglass. Without the PinMAME plugin the VPinMAME / freezy windows are used, as in older VPX versions. The ini
   * of the table can override the enabled state of both plugins.
   */
  public boolean isPluginDmd(@Nullable Game game) {
    GameEmulator emulator = game != null ? emulatorService.getGameEmulator(game.getEmulatorId()) : null;
    return isB2SPluginEmulator(emulator) && isBackglassPluginEnabled(emulator, game) && isPluginEnabled(emulator, game, "PinMAME");
  }

  /**
   * @param game the table whose ini can override the enabled state of the plugin, null to only check the emulator
   * @return true if the B2S plugin of VPX 10.9 or a plugin that replaces it shows the backglass, false if the B2S server does
   */
  public boolean isB2SPluginUsed(int emulatorId, @Nullable Game game) {
    return isScreenResIgnored(emulatorId, game);
  }

  /**
   * The B2S plugin of VPX 10.9 reads neither the .res file of a table nor the ScreenRes.txt, the backglass window is part
   * of the VPX settings.
   *
   * @param game the table whose ini can override the enabled state of the plugin, null to only check the emulator
   * @return true if the B2S plugin shows the backglass, false if the B2S server does
   */
  public boolean isScreenResIgnored(int emulatorId, @Nullable Game game) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    return isB2SPluginEmulator(emulator) && isBackglassPluginEnabled(emulator, game);
  }

  /**
   * The B2S Pro and the B2SLegacy plugin replace the B2S plugin of VPX, which is disabled then.
   */
  private boolean isBackglassPluginEnabled(@NonNull GameEmulator emulator, @Nullable Game game) {
    return VpxPlugins.BACKGLASS_PLUGINS.stream().anyMatch(id -> isPluginEnabled(emulator, game, id));
  }

  /**
   * @return the ini section with the settings of the plugin that shows the backglass
   */
  @NonNull
  private String getPluginSection(@NonNull GameEmulator emulator, @Nullable Game game) {
    return B2SPluginSettings.getSection(id -> isPluginEnabled(emulator, game, id));
  }

  /**
   * @param game the table whose ini can override the enabled state of the plugin, null to only check the emulator
   */
  private boolean isPluginEnabled(@NonNull GameEmulator emulator, @Nullable Game game, @NonNull String pluginId) {
    boolean enabled = vpxSettingsService.isPluginEnabled(emulator, pluginId);
    File tableIni = game != null ? game.getEffectiveIniFile() : null;
    if (tableIni != null && tableIni.isFile()) {
      try {
        Boolean tableValue = B2SPluginSettings.getEnabled(tableIni, "Plugin." + pluginId);
        return tableValue != null ? vpxSettingsService.isTablePluginEnabled(emulator, pluginId, tableValue) : enabled;
      }
      catch (Exception e) {
        LOG.warn("Failed to read {}: {}", tableIni.getAbsolutePath(), e.getMessage());
      }
    }
    return enabled;
  }

  /**
   * The DMDs the B2S plugin of VPX 10.9 draws on the active backglass of the table.
   */
  @NonNull
  public B2SDmdLayout getDmdLayout(@NonNull Game game) {
    B2SDmdLayout layout = new B2SDmdLayout();
    layout.setGameId(game.getId());
    layout.setEmulatorId(game.getEmulatorId());
    layout.setDisplayRatio(VideoDisplays.getAspectRatio(game));

    GameEmulator emulator = emulatorService.getGameEmulator(game.getEmulatorId());
    if (emulator != null) {
      Map<String, Map<String, String>> iniValues = vpxSettingsService.getCachedIniValues(emulator);
      VpxSettingsCheck.DisplayCheck scoreView = VpxSettingsCheckService.checkScoreView(iniValues, emulator, game);
      String tableOutput = getTableScoreViewOutput(game);
      layout.setScoreViewHidden(SCORE_VIEW_DISABLED.equals(tableOutput));
      layout.setScoreViewEnabled(scoreView.isEnabled() || (tableOutput != null && !layout.isScoreViewHidden()));
      layout.setB2sBeforeNixie(scoreView.hasB2SBeforeNixie());
      layout.setTablePriorities(VpxSettingsCheckService.getPriorityKeys(VpxSettingsService.mergeTableIniValues(iniValues, game),
              emulator.getEmulatorVersion(), VpxSettingsCheck.DisplayWindow.ScoreView, List.of("B2S", "Nixie", "PUP")).stream()
          .anyMatch(key -> vpxSettingsService.getTableIniValue(game, VpxSettingsCheck.DisplayWindow.ScoreView.name(), key) != null));
    }

    DirectB2SData data = getDirectB2SData(game);
    File b2sFile = data != null && data.getFilename() != null ? getB2sFile(game.getEmulatorId(), data.getFilename()) : null;
    if (b2sFile == null || !b2sFile.isFile()) {
      return layout;
    }
    layout.setFileName(data.getFilename());
    layout.setLastModified(b2sFile.lastModified());
    layout.setB2sPro(BackglassFileType.isB2SPro(b2sFile.getName()));
    layout.setNbScores(data.getNbScores());
    if (data.isBackgroundAvailable()) {
      layout.setBackglassWidth(data.getBackgroundWidth());
      layout.setBackglassHeight(data.getBackgroundHeight());
    }
    if (data.isDmdImageAvailable()) {
      layout.setDmdWidth(data.getDmdWidth());
      layout.setDmdHeight(data.getDmdHeight());
    }
    layout.setDisplays(new ArrayList<>(data.getDmdDisplayList()));
    return layout;
  }

  /**
   * "Detect position" of the B2S plugin, see {@link B2SDmdAreaDetector}.
   *
   * @return null if no area was found
   */
  @Nullable
  public B2SDmdDisplay detectDmdArea(@NonNull Game game, boolean scoreView, float aspectRatio) throws IOException {
    B2SDmdLayout layout = getDmdLayout(game);
    File b2sFile = layout.getFileName() != null ? getB2sFile(layout.getEmulatorId(), layout.getFileName()) : null;
    if (b2sFile == null) {
      return null;
    }
    BufferedImage image = readImage(b2sFile, layout.getEmulatorId(), layout.getFileName(), scoreView);
    Rectangle area = image != null ? B2SDmdAreaDetector.detect(image, aspectRatio) : null;
    return area != null ? new B2SDmdDisplay(B2SDmdDisplay.NEW, scoreView, area.x, area.y, area.width, area.height) : null;
  }

  /**
   * Writes the DMDs into the backglass. The file without any DMD of the plugin is kept as ".backup", further changes
   * do not overwrite this backup. Saving confirms estimated positions, even if they have not been changed.
   *
   * @throws VPinStudioException if the file can't be edited or has been changed since the layout was read
   */
  public void saveDmdLayout(@NonNull B2SDmdLayout layout) throws VPinStudioException {
    File b2sFile = layout.getFileName() != null ? getB2sFile(layout.getEmulatorId(), layout.getFileName()) : null;
    if (b2sFile == null || !b2sFile.isFile() || !BackglassFileType.isBackglassFile(b2sFile.getName())
        || BackglassFileType.isB2SPro(b2sFile.getName())) {
      throw new VPinStudioException(ServerMessages.msg("dmd.error.backglass_not_saved"));
    }
    if (b2sFile.lastModified() != layout.getLastModified()) {
      throw new VPinStudioException(ServerMessages.msg("dmd.error.backglass_changed"));
    }
    try {
      DirectB2SData data = getDirectB2SData(b2sFile, layout.getEmulatorId(), layout.getFileName());
      boolean estimated = data.getDmdDisplayList().stream().anyMatch(B2SDmdDisplay::isEstimated);
      layout.getDisplays().forEach(display -> display.setEstimated(false));
      if (estimated || !data.getDmdDisplayList().toString().equals(layout.getDisplays().toString())) {
        boolean backup = data.getDmdDisplays() == 0 || !DirectB2SDataUpdater.getBackupFile(b2sFile).exists();
        new DirectB2SDataUpdater().updateDmdDisplays(b2sFile, layout.getDisplays(), backup);
        cacheRemove(layout.getEmulatorId(), b2sFile);
        LOG.info("Saved the DMDs of {}: {}", b2sFile.getAbsolutePath(), layout.getDisplays());
      }
    }
    catch (Exception e) {
      LOG.error("Failed to save the DMDs of {}: {}", b2sFile.getAbsolutePath(), e.getMessage(), e);
      throw new VPinStudioException(ServerMessages.msg("dmd.error.backglass_not_saved"), e);
    }
  }

  public void upddateScoresDisplayState(Game game, boolean state) {
    if (game != null && game.getDirectB2SPath() != null) {
      File directB2SFile = game.getDirectB2SFile();
      String directB2SFileName = BackglassNamingHelper.getRelativeBackglassFileName(game);
      DirectB2SData data = getDirectB2SData(directB2SFile, game.getEmulatorId(), directB2SFileName);
      if (data != null && data.getNbScores() > 0) {
        try {
          DirectB2SDataUpdater updater = new DirectB2SDataUpdater();
          updater.upddateScoresDisplayState(directB2SFile, state, false);
          // clean cache
          cacheRemove(game.getEmulatorId(), directB2SFile);
        }
        catch (Exception e) {
          LOG.error("Error while updating {}", directB2SFileName, e);
        }
      }
    }
  }

  //--------------------------------------

  /**
   * Only the B2S Pro server loads .B2SPro files, the standard one uses the .directb2s file or shows nothing.
   * The B2S plugin of VPX 10.9 only loads .directb2s files too, the B2S Pro plugin has to be installed for .B2SPro files.
   */
  private boolean isB2SProUnsupported(@Nullable GameEmulator emulator, @Nullable Game game) {
    if (emulator == null) {
      return false;
    }
    if (isB2SPluginEmulator(emulator) && isPluginEnabled(emulator, game, VpxPlugins.B2S_PRO)) {
      return false;
    }
    return isB2SPluginUsed(emulator.getId(), game) || B2SProServerDetector.isStandardServer(getBackglassServerFolder());
  }

  public DirectB2SDetail getBackglassDetail(int emuId, String filename, Game game) {
    DirectB2SDetail detail = new DirectB2SDetail();
    detail.setEmulatorId(emuId);
    detail.setFilename(filename);

    File b2sFile = getB2sFile(emuId, filename);
    if (b2sFile == null) {
      return null;
    }

    DirectB2SData data = getDirectB2SData(b2sFile, emuId, filename);

    if (data != null) {
      detail.setDmdImageAvailable(data.isDmdImageAvailable());
      detail.setFullDmd(DirectB2SData.isFullDmd(data.getDmdWidth(), data.getDmdHeight()));
      detail.setDmdWidth(data.getDmdWidth());
      detail.setDmdHeight(data.getDmdHeight());
      detail.setGrillHeight(data.getGrillHeight());
      detail.setNbScores(data.getNbScores());
      detail.setDmdDisplays(data.getDmdDisplays());
      setScoreViewState(detail, data, emulatorService.getGameEmulator(emuId), game);

      DirectB2sScreenRes screenres = getScreenRes(b2sFile, true);
      if (screenres != null) {
        detail.setResPath(screenres.getScreenresFilePath());
        detail.setFramePath(screenres.getBackgroundFilePath());
      }
    }
    DirectB2STableSettings tableSettings = null;
    if (game != null) {
      detail.setGameId(game.getId());
      tableSettings = getTableSettings(game);
      if (tableSettings != null) {
        detail.setHideGrill(tableSettings.getHideGrill());
        detail.setHideB2SDMD(tableSettings.isHideB2SDMD());
        detail.setHideBackglass(tableSettings.isHideB2SBackglass());
        detail.setHideDMD(tableSettings.getHideDMD());
      }
    }

    boolean b2sProUnsupported = isB2SProUnsupported(emulatorService.getGameEmulator(emuId), game);
    detail.setB2sProLoaded(!b2sProUnsupported);
    detail.setB2sProUnsupported(b2sProUnsupported && BackglassFileType.isB2SPro(filename));

    DirectB2ServerSettings serverSettings = getServerSettings(emulatorService.getGameEmulator(emuId));

    //run validations at the end!!!
    // all states are computed, the list keeps the priority order so the first one is the main one
    List<ValidationState> validate = backglassValidationService.validate(detail, game, tableSettings, serverSettings, false);
    if (validate.isEmpty()) {
      validate.add(ValidationStateFactory.empty());
    }
    detail.setValidations(validate);

    return detail;
  }

  //-------------------------------------- B2STableSettings ---

  private void reloadTableSettings() {
    if (Features.IS_STANDALONE) {
      // read from the VPinballX.ini files and the table inis when needed
      this.standaloneServerSettings.clear();
      this.cacheB2STableSettings.clear();
    }
    else {
      File settingsXml = getB2STableSettingsXml();
      if (settingsXml != null && settingsXml.exists()) {
        B2STableSettingsParser parser = new B2STableSettingsParser();
        parser.parseSettingsXml(getBackglassServerFolder(), settingsXml);
        this.serverSettings = parser.getServerSettings();
        this.cacheB2STableSettings = parser.getTableSettings();
      }
    }

    readExtendedSearch(this.serverSettings);
  }

  private void readExtendedSearch(@Nullable DirectB2ServerSettings settings) {
    if (settings != null) {
      settings.setExtendedSearch(false);
      Map<String, Object> currentUserValues = systemService.getCurrentUserValues("Software\\B2S");
      if (currentUserValues.containsKey("B2STableSettingsExtendedPath")) {
        Object value = currentUserValues.get("B2STableSettingsExtendedPath");
        try {
          if (Integer.parseInt(String.valueOf(value)) == 1) {
            settings.setExtendedSearch(true);
          }
        }
        catch (NumberFormatException e) {
          //ignore
        }
      }
    }
  }

  /**
   * The settings of the B2S plugin are saved in the table ini, which VPX overwrites when it exits.
   *
   * @throws VPinStudioException if VPX is running
   */
  public void checkTableSettingsWritable(@NonNull Game game) throws VPinStudioException {
    if (isB2SPluginUsed(game.getEmulatorId(), game) && vpxSettingsService.isVpxRunning()) {
      throw new VPinStudioException("VPX is running and overwrites its settings when it exits. Close it first.");
    }
  }

  public DirectB2STableSettings saveTableSettings(Game game, DirectB2STableSettings settings) throws VPinStudioException {
    try {
      if (isB2SPluginUsed(game.getEmulatorId(), game)) {
        // the plugin only reads the ini. The B2STableSettings.xml entry is not touched, it is shared by all tables of the
        // ROM, including the ones of older VPX versions. The settings of this table only, never into a folder ini.
        writePluginSettings(game.prepareTableIniFile(), getPluginSection(game.getEmulator(), game), settings, false);
        return settings;
      }

      if (Features.IS_STANDALONE) {
        DirectB2ServerSettings server = getServerSettings(game.getEmulator());
        // the ini of this table, never a folder ini the other tables of the folder read too
        File ini = game.prepareTableIniFile();
        if (ini == null) {
          throw new VPinStudioException("No ini file found for table \"" + game.getGameDisplayName() + "\"");
        }
        if (!ini.exists()) {
          // the table ini holds the B2S settings in standalone mode, create it so that the settings are not lost
          try {
            Files.writeString(ini.toPath(), "[Standalone]" + System.lineSeparator());
            LOG.info("Created table ini file {}", ini.getAbsolutePath());
          }
          catch (IOException e) {
            throw new VPinStudioException("Cannot create ini file " + ini.getAbsolutePath() + ": " + e.getMessage(), e);
          }
        }
        B2STableSettingsSerializer serverSettingsSerializer = new B2STableSettingsSerializer();
        serverSettingsSerializer.serializeIni(settings, server != null ? server : new DirectB2ServerSettings(), ini);
        // add in cache
        if (StringUtils.isNotEmpty(settings.getRom())) {
          cacheB2STableSettings.put(standaloneTableSettingsKey(ini, StringUtils.deleteWhitespace(settings.getRom())), settings);
        }
      }
      else {
        if (StringUtils.isEmpty(settings.getRom())) {
          // without a name, the values would be written as the settings of the server
          throw new VPinStudioException("The B2S server stores its table settings by ROM, but \"" + game.getGameDisplayName() + "\" has none.");
        }
        File settingsXml = getB2STableSettingsXml();
        B2STableSettingsSerializer tableSettingsSerializer = new B2STableSettingsSerializer();
        tableSettingsSerializer.serializeXml(settings, settingsXml, true);
        // recreate tableSettings cache
        reloadTableSettings();
      }
      return settings;
    }
    catch (VPinStudioException e) {
      LOG.error("Failed to save table settings for \"{}\": {}", game.getId(), e.getMessage(), e);
      throw e;
    }
  }

  public boolean deleteB2STableSettings(Game game) {
    // in standalone mode, the settings are stored in the table ini file which is deleted with the table
    if (Features.IS_STANDALONE) {
      return true;
    }
    // same lookup as getTableSettings()
    String rom = StringUtils.isNotEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
    if (StringUtils.isNotEmpty(rom)) {
      rom = StringUtils.deleteWhitespace(rom);
      DirectB2STableSettings entry = tableSettingsCacheGet(rom, game.getTableName());

      if (entry != null) {
        try {
          File settingsXml = getB2STableSettingsXml();
          if (settingsXml.exists()) {
            B2STableSettingsSerializer serverSettingsSerializer = new B2STableSettingsSerializer();
            serverSettingsSerializer.serializeXml(entry, settingsXml, false);
            // recreate cache
            reloadTableSettings();
          }
        }
        catch (VPinStudioException e) {
          LOG.error("Failed to remote B2STableSettings.xml entry {}: {}", entry.getRom(), e.getMessage());
        }
      }
    }
    return true;
  }

  /**
   * @return the settings that apply to the table: without the hidden states of the B2S server if the B2S plugin of VPX
   * 10.9 shows the backglass, as it ignores them. Null if the table does not exist (anymore), or if it has no ROM and
   * the plugin is not used.
   */
  @Nullable
  public DirectB2STableSettings getTableSettings(@Nullable Game game) {
    DirectB2STableSettings settings = getStoredTableSettings(game);
    if (settings != null && settings.isPluginUsed()) {
      // always a copy
      settings.setHideB2SBackglass(false);
      settings.setHideB2SDMD(false);
      settings.setHideDMD(2);
    }
    return settings;
  }

  /**
   * Same as {@link #getTableSettings(Game)}, but with the values the B2S plugin ignores, e.g. for backups.
   */
  @Nullable
  public DirectB2STableSettings getStoredTableSettings(@Nullable Game game) {
    if (game == null) {
      return null;
    }
    boolean pluginUsed = isB2SPluginUsed(game.getEmulatorId(), game);
    String rom = game.getRom();
    if (!StringUtils.isEmpty(game.getRomAlias())) {
      rom = game.getRomAlias();
    }

    if (StringUtils.isNotEmpty(rom)) {
      rom = StringUtils.deleteWhitespace(rom);
      // for Standalone, load and cache on the fly
      DirectB2STableSettings entry = Features.IS_STANDALONE ? getStandaloneTableSettings(game, rom) : tableSettingsCacheGet(rom, game.getTableName());

      // still null, create an empty one
      if (entry == null) {
        DirectB2ServerSettings server = getServerSettings(game.getEmulator());
        entry = server != null ? new DirectB2STableSettings(server) : new DirectB2STableSettings();
        // the server has no "standard" value for these, a new table entry must follow the server settings
        entry.setHideGrill(2);
        entry.setHideDMD(2);
        entry.setRom(rom);
      }

      return pluginUsed ? toPluginSettings(game, entry) : entry;
    }
    // the plugin does not need a ROM
    return pluginUsed ? toPluginSettings(game, new DirectB2STableSettings()) : null;
  }

  /**
   * The B2S plugin of VPX 10.9 reads its settings from the table ini.
   *
   * @return a copy, as the cached entries are shared by all tables of a ROM
   */
  @NonNull
  private DirectB2STableSettings toPluginSettings(@NonNull Game game, @NonNull DirectB2STableSettings entry) {
    DirectB2STableSettings pluginEntry = new DirectB2STableSettings(entry);
    pluginEntry.setRom(entry.getRom());
    pluginEntry.setPluginUsed(true);
    B2SPluginSettings.read(game.getEffectiveIniFile(), getPluginSection(game.getEmulator(), game), pluginEntry, false);
    return pluginEntry;
  }

  /**
   * A table moved from the B2S server to the B2S plugin of VPX 10.9: the plugin does not read the B2STableSettings.xml,
   * so the entry of the table (by ROM alias, ROM or table name, as {@link #getTableSettings(Game)} finds it) is written
   * into the {@code [Plugin.B2S]} section of its table ini, see {@link B2SPluginSettings#migrate}. Nothing is done if
   * the source already uses the plugin (its table ini has been copied), in Standalone mode (no B2STableSettings.xml)
   * or if there is no entry.
   *
   * @return true if the table ini has been written
   */
  public boolean migrateTableSettingsToPlugin(@NonNull Game original, @Nullable GameEmulator targetEmulator, @NonNull File targetIni) {
    if (Features.IS_STANDALONE || !isB2SPluginEmulator(targetEmulator) || isB2SPluginEmulator(original.getEmulator())) {
      return false;
    }
    DirectB2STableSettings entry = null;
    for (String name : new String[]{original.getRomAlias(), original.getRom(), original.getTableName()}) {
      if (entry == null && !StringUtils.isEmpty(name)) {
        entry = cacheB2STableSettings.get(StringUtils.deleteWhitespace(name));
      }
    }
    if (entry == null) {
      return false;
    }
    try {
      File settingsXml = getB2STableSettingsXml();
      Map<String, String> animations = settingsXml != null && !StringUtils.isEmpty(entry.getRom())
          ? B2STableSettingsParser.readAnimationSlowDowns(settingsXml, entry.getRom()) : Map.of();
      return B2SPluginSettings.migrate(targetIni, getPluginSection(targetEmulator, null), entry, animations);
    }
    catch (IOException e) {
      LOG.error("Failed to migrate the B2S table settings of \"{}\" to {}: {}", original.getGameDisplayName(), targetIni.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * A restored backup on VPX 10.9: the animation slowdowns of its B2STableSettings.xml entry are written into the
   * {@code [Plugin.B2S]} section of the table ini, like {@link #migrateTableSettingsToPlugin} does for a move. Nothing
   * is done if the table ini already has them (backup of a VPX 10.9 table).
   *
   * @param settingsXml the B2STableSettings.xml of the backup
   * @param rom         the name of the entry, see {@link DirectB2STableSettings#getRom()}
   * @return true if the table ini has been written
   */
  public boolean restoreAnimationSlowDowns(@NonNull Game game, @NonNull File settingsXml, @Nullable String rom) {
    if (Features.IS_STANDALONE || !isB2SPluginEmulator(game.getEmulator()) || StringUtils.isEmpty(rom)) {
      return false;
    }
    try {
      Map<String, String> slowDowns = B2STableSettingsParser.readAnimationSlowDowns(settingsXml, rom);
      String section = getPluginSection(game.getEmulator(), game);
      // only into the ini of this table, a folder ini is read by the other tables of the folder too
      return game.updateTableIni(ini -> B2SPluginSettings.addAnimationSlowDowns(ini, section, slowDowns));
    }
    catch (IOException e) {
      LOG.error("Failed to restore the B2S animation slowdowns of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      return false;
    }
  }

  /**
   * @return the settings of the B2S server, in Standalone mode the ones of the default emulator
   */
  public DirectB2ServerSettings getServerSettings() {
    return getServerSettings(Features.IS_STANDALONE ? getStandaloneEmulators().stream().findFirst().orElse(null) : null);
  }

  /**
   * @return the settings that apply to the tables of the given emulator: in Standalone mode, every VPX installation reads
   * them from its own VPinballX.ini, null if there is none
   */
  @Nullable
  public DirectB2ServerSettings getServerSettings(@Nullable GameEmulator emulator) {
    if (!Features.IS_STANDALONE) {
      return this.serverSettings;
    }
    if (emulator == null) {
      return null;
    }
    StandaloneB2SServerSettings.Target target = getStandaloneTarget(emulator);
    if (target == null) {
      return null;
    }
    // the emulator may be changed, e.g. by an update of VPX, the ini by VPX, an editor or the plugin settings
    String key = emulator.getId() + "|" + emulator.getInstallationDirectory() + "|" + emulator.getEmulatorVersion()
        + "|" + target.ini().getAbsolutePath() + "|" + target.ini().lastModified();
    return standaloneServerSettings.computeIfAbsent(key, k -> {
      DirectB2ServerSettings settings = StandaloneB2SServerSettings.read(target);
      readExtendedSearch(settings);
      return settings;
    });
  }

  /**
   * By table ini: the same table may exist in several VPX installations.
   */
  @Nullable
  private DirectB2STableSettings getStandaloneTableSettings(@NonNull Game game, @NonNull String rom) {
    File ini = game.getEffectiveIniFile();
    if (ini == null || !ini.exists()) {
      return null;
    }
    return cacheB2STableSettings.computeIfAbsent(standaloneTableSettingsKey(ini, rom), k -> new B2STableSettingsParser().parseTableSettingsIni(ini, rom));
  }

  /** with the modification time: the ini may be changed by VPX or an editor */
  private static String standaloneTableSettingsKey(@NonNull File ini, @NonNull String rom) {
    return ini.getAbsolutePath() + "|" + rom + "|" + ini.lastModified();
  }

  private static void writePluginSettings(@NonNull File ini, @NonNull String section, @NonNull DirectB2STableSettings settings, boolean global) throws VPinStudioException {
    try {
      B2SPluginSettings.write(ini, section, settings, global);
    }
    catch (IOException e) {
      throw new VPinStudioException("Cannot write the B2S plugin settings to " + ini.getAbsolutePath() + ": " + e.getMessage(), e);
    }
  }

  /**
   * @return true if the emulator shows the backglasses with the B2S plugin of VPX 10.9 instead of the B2S server
   */
  private static boolean isB2SPluginEmulator(@Nullable GameEmulator emulator) {
    return emulator != null && emulator.isVpxEmulator() && EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion());
  }

  /**
   * @return the VPX emulators of the Standalone mode, the default one first
   */
  @NonNull
  private List<GameEmulator> getStandaloneEmulators() {
    return emulatorService.getVpxGameEmulators().stream().sorted(Comparator.comparingInt(GameEmulator::getId)).toList();
  }

  /**
   * The VPinballX.ini of an emulator in Standalone mode: the one set in the system properties
   * ({@code visualPinball.configFile}), otherwise the one it reads, e.g. %APPDATA%\VPinballX\10.9\VPinballX.ini.
   */
  private StandaloneB2SServerSettings.@Nullable Target getStandaloneTarget(@NonNull GameEmulator emulator) {
    File configured = systemService.getStandaloneConfigFile();
    File ini = configured != null ? configured : vpxSettingsService.findIniFile(emulator);
    return ini != null && ini.exists() ? new StandaloneB2SServerSettings.Target(ini, isB2SPluginEmulator(emulator) ? getPluginSection(emulator, null) : null) : null;
  }

  public DirectB2ServerSettings saveServerSettings(DirectB2ServerSettings settings) throws VPinStudioException {
    try {
      if (Features.IS_STANDALONE && vpxSettingsService.isVpxRunning()) {
        throw new VPinStudioException("VPX is running and overwrites its settings when it exits. Close it first.");
      }
      if (settings.isExtendedSearch()) {
        systemService.setUserValue("Software\\B2S\\", "B2STableSettingsExtendedPath", "1");
      }
      else {
        systemService.deleteUserValue("Software\\B2S\\", "B2STableSettingsExtendedPath");
      }

      if (Features.IS_STANDALONE) {
        StandaloneB2SServerSettings.save(getStandaloneEmulators().stream().map(this::getStandaloneTarget).filter(Objects::nonNull).toList(), settings);
        standaloneServerSettings.clear();
      }
      else {
        File settingsXml = getB2STableSettingsXml();
        B2STableSettingsSerializer serverSettingsSerializer = new B2STableSettingsSerializer();
        serverSettingsSerializer.serializeXml(settings, settingsXml, true);
        // recreate cache
        reloadTableSettings();
      }

      return getServerSettings();
    }
    catch (VPinStudioException e) {
      LOG.error("Failed to save server settings: {}", e.getMessage(), e);
      throw e;
    }
  }

//-------------------------------------- Key Files ---

  @NonNull
  public File getBackglassServerFolder() {
    File folder = backglassServerFolder;
    if (folder == null) {
      folder = resolveBackglassServerFolder();
      backglassServerFolder = folder;
    }
    return folder;
  }

  @NonNull
  private File resolveBackglassServerFolder() {
    File b2sFolder = systemService.getBackglassServerFolder();
    if (b2sFolder != null) {
      return b2sFolder;
    }
    // else search in VPX emulators folders
    for (GameEmulator emu : emulatorService.getVpxGameEmulators()) {
      // check in installation
      try (Stream<Path> walkStream = Files.walk(emu.getInstallationFolder().toPath())) {
        Optional<Path> found = walkStream.filter(p -> Strings.CI.equals(p.getFileName().toString(), "B2SBackglassServer.dll")).findFirst();
        if (found.isPresent()) {
          return found.get().toFile().getParentFile();
        }
      }
      catch (IOException ioe) {
        LOG.error("Cannot find backglass server in {}, skip this emulator for B2S server search", emu.getInstallationDirectory(), ioe);
      }
    }
    // not installed, use default folder
    return new File("C:/B2SServer");
  }

  @NonNull
  public File getB2STableSettingsXml() {
    File xml = new File(getBackglassServerFolder(), "B2STableSettings.xml");
    if (xml.exists()) {
      return xml;
    }

    // not found, check the legacy default : in tables folder of Vpx emulators
    for (GameEmulator emu : emulatorService.getVpxGameEmulators()) {
      File tableXml = new File(emu.getGamesDirectory(), "B2STableSettings.xml");
      if (tableXml.exists()) {
        return tableXml;
      }
    }

    // else create a blank one
    try {
      File folder = xml.getParentFile();
      if (folder.exists() || folder.mkdirs()) {
        Files.writeString(xml.toPath(), "<B2STableSettings></B2STableSettings>");
        return xml;
      }
    }
    catch (IOException e) {
      LOG.error("Cannot create file {}", xml.getAbsolutePath(), e);
    }
    throw new RuntimeException("Cannot find nor create file " + xml.getAbsolutePath());
  }

//-------------------------------------------- DirectB2SAndVersions ---

  public List<DirectB2S> getBackglasses() {
    ArrayList<DirectB2S> result = new ArrayList<>(cacheDirectB2SVersion.values());
    Collections.sort(result, Comparator.comparing(o -> o.getName().toLowerCase()));
    return result;
  }

  private void reloadDirectB2SAndVersions() {
    long start = System.currentTimeMillis();

    cacheDirectB2SVersion.clear();
    List<GameEmulator> gameEmulators = emulatorService.getBackglassGameEmulators();
    for (GameEmulator gameEmulator : gameEmulators) {
      if (!gameEmulator.isEnabled()) {
        continue;
      }

      if (gameEmulator.isVpxEmulator()) {
        if (StringUtils.isEmpty(gameEmulator.getGamesDirectory())) {
          LOG.info("Skipping backglass scan for: {}, no games directory found.", gameEmulator);
          continue;
        }

        File tablesFolder = gameEmulator.getGamesFolder();
        if (!tablesFolder.exists()) {
          LOG.info("Skipping backglass scan for: {}", tablesFolder.getAbsolutePath());
          continue;
        }

        LOG.info("Running emulator {} backglass scan for: {}", gameEmulator.getName(), tablesFolder.getAbsolutePath());
        loadBackglassForFolder(gameEmulator, tablesFolder);
      }

      if (gameEmulator.isZenEmulator() && dofLinxService.isValid()) {
        File b2sFolder = dofLinxService.getBackglassesFolder(gameEmulator);
        if (b2sFolder != null && b2sFolder.exists()) {
          LOG.info("Running emulator {} backglass scan for: {}", gameEmulator.getName(), b2sFolder.getAbsolutePath());
          loadBackglassForFolder(gameEmulator, b2sFolder);
        }
      }
    }

    long duration = System.currentTimeMillis() - start;
    LOG.info("Backglass scan finished, scanned {} files in {}ms", cacheDirectB2SVersion.size(), duration);
  }

  private void loadBackglassForFolder(GameEmulator gameEmulator, File tablesFolder) {
    Path tablesPath = tablesFolder.toPath();
    IOFileFilter filter = new SuffixFileFilter(BackglassFileType.extensions(), IOCase.INSENSITIVE);
    // sorted, so that the order of the versions does not depend on the file system
    List<File> files = new ArrayList<>(org.apache.commons.io.FileUtils.listFiles(tablesFolder, filter, DirectoryFileFilter.DIRECTORY));
    files.sort(Comparator.comparing(f -> f.getPath().toLowerCase()));
    for (File file : files) {
      String fileName = tablesPath.relativize(file.toPath()).toString();
      String mainName = FileUtils.fromUniqueFile(fileName);

      // versions of a backglass are grouped by base name, so .directb2s and .B2SPro files end in the same entry
      String key = gameEmulator.getId() + "@" + FileUtils.baseUniqueFile(fileName).replaceAll("\\\\", "/");
      DirectB2S currentDirectB2S = cacheDirectB2SVersion.get(key);
      // new backglass detected
      if (currentDirectB2S == null) {
        currentDirectB2S = new DirectB2S();
        currentDirectB2S.setEmulatorId(gameEmulator.getId());
        addGameInfo(currentDirectB2S, gameEmulator, FilenameUtils.removeExtension(mainName));

        // add in cache
        setDirectB2SAndVersions(gameEmulator.getId(), mainName, currentDirectB2S);
      }
      currentDirectB2S.addVersion(fileName);
    }
  }

  private void addGameInfo(DirectB2S currentDirectB2S, GameEmulator gameEmulator, String mainBaseName) {
    if (gameEmulator.isZenEmulator()) {
      Game g = frontendService.getGameByDisplayName(gameEmulator.getId(), mainBaseName);
      currentDirectB2S.setGameId(g != null ? g.getId() : -1);
    }
    else {
      Game g = frontendService.getGameByBaseFilename(gameEmulator.getId(), mainBaseName);
      if (g == null) {
        // VPX 10.8.1: backglass named after the folder of the table
        List<String> gameFileNames = BackglassNamingHelper.findGameFileNames(gameEmulator.getGamesDirectory(), mainBaseName, gameEmulator.getGameExtensions());
        if (gameFileNames.size() == 1) {
          g = frontendService.getGameByFilename(gameEmulator.getId(), gameFileNames.getFirst());
        }
      }
      currentDirectB2S.setGameId(g != null ? g.getId() : -1);
    }
  }

  public DirectB2S getCacheDirectB2SAndVersions(Game game) {
    if (game != null) {
      String baseName = FileUtils.baseUniqueFile(game.getGameFileName());
      String key = game.getEmulatorId() + "@" + baseName.replaceAll("\\\\", "/");
      if (cacheDirectB2SVersion.containsKey(key)) {
        return cacheDirectB2SVersion.get(key);
      }

      key = game.getEmulatorId() + "@" + FileUtils.baseUniqueFile(BackglassNamingHelper.getRelativeBackglassFileName(game)).replaceAll("\\\\", "/");
      if (cacheDirectB2SVersion.containsKey(key)) {
        return cacheDirectB2SVersion.get(key);
      }
    }
    return null;
  }

  @Nullable
  public DirectB2S getDirectB2SAndVersions(Game game) {
    if (game != null) {
      return reloadDirectB2SAndVersions(game.getEmulator(), BackglassNamingHelper.getRelativeBackglassFileName(game));
    }
    return null;
  }

  @Nullable
  public DirectB2S getDirectB2SAndVersions(int emulatorId, String fileName) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    return emulator != null ? reloadDirectB2SAndVersions(emulator, fileName) : null;
  }

  public DirectB2S removeDirectB2SAndVersions(int emulatorId, String fileName) {
    return cacheDirectB2SVersion.remove(versionCacheKey(emulatorId, FileUtils.baseUniqueFile(fileName)));
  }

  /**
   * Updates the cached backglasses of a table folder that has been renamed, the keys contain the folder.
   */
  public void tableFolderRenamed(int emulatorId, @NonNull File oldFolder, @NonNull File newFolder) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null) {
      return;
    }
    String prefix = versionCacheKey(emulatorId, emulator.getGameFileName(oldFolder) + "/").toLowerCase();
    cacheDirectB2SVersion.keySet().removeIf(key -> key.toLowerCase().startsWith(prefix));

    IOFileFilter filter = new SuffixFileFilter(BackglassFileType.extensions(), IOCase.INSENSITIVE);
    for (File file : org.apache.commons.io.FileUtils.listFiles(newFolder, filter, DirectoryFileFilter.DIRECTORY)) {
      reloadDirectB2SAndVersions(emulator, FileUtils.fromUniqueFile(emulator.getGameFileName(file)));
    }
  }

  private static String versionCacheKey(int emulatorId, String baseName) {
    return emulatorId + "@" + baseName.replaceAll("\\\\", "/");
  }

  public void setDirectB2SAndVersions(int emulatorId, String fileName, DirectB2S b2s) {
    String baseName = FileUtils.baseUniqueFile(fileName);
    cacheDirectB2SVersion.put(emulatorId + "@" + baseName.replaceAll("\\\\", "/"), b2s);
  }

  /**
   * Drops the cached backglasses of a deleted emulator, otherwise they are still listed.
   */
  @Override
  public void emulatorChanged(int emulatorId) {
    if (emulatorService.getGameEmulator(emulatorId) == null) {
      String prefix = versionCacheKey(emulatorId, "");
      cacheDirectB2SVersion.keySet().removeIf(key -> key.startsWith(prefix));
    }
  }

  @Nullable
  private DirectB2S reloadDirectB2SAndVersions(@NonNull GameEmulator emulator, String fileName) {
    //do not check this for emulators that do not support backglasses anyway
    if (emulator.isMameEmulator() || emulator.isOtherEmulator() || emulator.isZaccariaEmulator()) {
      return null;
    }

    File gamesDirectory = getBackglassFolder(emulator);
    if (gamesDirectory == null) {
      LOG.info("Return DirectB2SAndVersions null, emulator {} has no backglass directory set.", emulator.getName());
      return null;
    }
    if (!gamesDirectory.exists()) {
      LOG.info("Return DirectB2SAndVersions null, emulator {} has an invalid backglass directory set: {}", emulator.getName(), gamesDirectory.getAbsolutePath());
      return null;
    }

    //It's ok to return an empty object as long as the game directory is there
    File file = new File(gamesDirectory, fileName);
    if (file.getParentFile() == null || !file.getParentFile().exists()) {
      return null;
    }

    String[] fileNames = file.getParentFile().list();
    if (fileNames == null) {
      LOG.info("Return DirectB2SAndVersions null as there is no file to process in folder {}", gamesDirectory.getAbsolutePath());
      return null;
    }
    // sorted, so that the order of the versions does not depend on the file system
    Arrays.sort(fileNames, String.CASE_INSENSITIVE_ORDER);

    // First get the baseName without unicity marker of all directb2s to be renamed
    // mind that it contains the folder of fileName when fileName is in a subfolder
    String mainBaseName = FileUtils.baseUniqueFile(fileName);
    // The optional subfolder
    String relativeFolder = new File(fileName).getParent();
    relativeFolder = relativeFolder == null ? "" : relativeFolder + File.separatorChar;

    DirectB2S b2s = new DirectB2S();
    b2s.setEmulatorId(emulator.getId());

    // now iterate over files
    for (String n : fileNames) {
      // skip non backglass files
      if (BackglassFileType.isBackglassFile(n)) {
        String uniqueName = relativeFolder + FileUtils.baseUniqueFile(n);
        // version found
        if (uniqueName.equalsIgnoreCase(mainBaseName)) {
          b2s.addVersion(relativeFolder + n);
        }
      }
    }

    addGameInfo(b2s, emulator, mainBaseName);

    // update cache
    if (b2s.getVersions().size() > 0) {
      cacheDirectB2SVersion.put(emulator.getId() + "@" + mainBaseName.replaceAll("\\\\", "/"), b2s);
      return b2s;
    }
    else {
      cacheDirectB2SVersion.remove(emulator.getId() + "@" + mainBaseName.replaceAll("\\\\", "/"));
      return null;
    }
  }

//-------------------------------------------- OPERATIONS ---

  /**
   * Renames all versions of a backglass, of all backglass types. The table-dedicated .res file is renamed too,
   * unless it still belongs to an existing table of the former name.
   *
   * @return the renamed backglass
   * @throws IllegalStateException when the target name is already used or a file cannot be renamed, nothing is changed then
   */
  @Nullable
  public DirectB2S rename(int emulatorId, String fileName, String newName) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    File folder = requireBackglassFolder(emulator);
    // always resolve from the file system, the cache may be outdated
    DirectB2S b2s = reloadDirectB2SAndVersions(emulator, fileName);
    if (b2s == null) {
      return null;
    }

    // base names without unicity marker and extension, including the optional subfolder
    String baseName = FileUtils.baseUniqueFile(fileName);
    String relativeFolder = FilenameUtils.getPath(fileName);
    String newBaseName = relativeFolder + FileUtils.baseUniqueFile(FilenameUtils.getName(newName));
    if (newBaseName.equals(baseName)) {
      return b2s;
    }
    boolean caseOnly = newBaseName.equalsIgnoreCase(baseName);

    // the target must not be used by another backglass, else both would be merged
    if (!caseOnly && reloadDirectB2SAndVersions(emulator, newBaseName + BackglassFileType.DIRECTB2S.getSuffix()) != null) {
      throw new IllegalStateException("A backglass named \"" + FilenameUtils.getName(newBaseName) + "\" already exists.");
    }

    // versions are grouped case-insensitively by base name, so they all start with the base name
    Map<File, File> renames = new LinkedHashMap<>();
    for (String version : b2s.getVersions()) {
      String newVersion = newBaseName + version.substring(baseName.length());
      File source = new File(folder, version);
      File target = new File(folder, newVersion);
      if (!caseOnly && target.exists()) {
        throw new IllegalStateException("The file \"" + newVersion + "\" already exists.");
      }
      renames.put(source, target);
    }

    Map<File, File> done = new LinkedHashMap<>();
    for (Map.Entry<File, File> rename : renames.entrySet()) {
      if (rename.getKey().renameTo(rename.getValue())) {
        done.put(rename.getKey(), rename.getValue());
        cacheRemove(emulatorId, rename.getKey());
        LOG.info("Renamed \"{}\" to \"{}\"", rename.getKey(), rename.getValue());
      }
      else {
        // roll back what has been renamed so far
        done.forEach((source, target) -> {
          if (!target.renameTo(source)) {
            LOG.error("Cannot restore \"{}\" from \"{}\"", source, target);
          }
        });
        throw new IllegalStateException("Cannot rename \"" + rename.getKey().getName() + "\", the file may be in use.");
      }
    }

    done.forEach(BackglassDisplaysFile::renamed);

    // the table dedicated screen res file goes with the backglass, unless the table of the former name still uses it
    File resFile = new File(folder, baseName + ".res");
    File newResFile = new File(folder, newBaseName + ".res");
    boolean tableExists = !emulator.isZenEmulator()
        && !BackglassNamingHelper.findGameFileNames(emulator.getGamesDirectory(), baseName, emulator.getGameExtensions()).isEmpty();
    if (resFile.exists() && !tableExists && (caseOnly || !newResFile.exists())) {
      if (resFile.renameTo(newResFile)) {
        LOG.info("Renamed \"{}\" to \"{}\"", resFile, newResFile);
        // the frame is named after the backglass and referenced by its absolute path
        String extension = BackglassFileType.DIRECTB2S.getSuffix();
        ScreenResFrame.relocateFrame(newResFile, new File(folder, baseName + extension), new File(folder, newBaseName + extension), true);
      }
      else {
        LOG.error("Cannot rename \"{}\" to \"{}\"", resFile, newResFile);
      }
    }

    // re-key the cache
    cacheDirectB2SVersion.remove(versionCacheKey(emulatorId, baseName));
    return reloadDirectB2SAndVersions(emulator, newBaseName + FilenameUtils.EXTENSION_SEPARATOR + FilenameUtils.getExtension(b2s.getFileName()));
  }

  /**
   * kept as used in tests
   */
  public DirectB2S duplicate(int emulatorId, String fileName) throws IOException {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    File b2sFile = new File(requireBackglassFolder(emulator), fileName);
    try {
      File target = BackglassNamingHelper.uniqueBackglassFile(b2sFile);
      org.apache.commons.io.FileUtils.copyFile(b2sFile, target);
      BackglassDisplaysFile.copied(b2sFile, target);
      LOG.info("Copied \"{}\" to \"{}\"", fileName, target.getAbsolutePath());
      return reloadDirectB2SAndVersions(emulator, fileName);
    }
    catch (IOException e) {
      LOG.error("Failed to duplicate backglass {}: {}", b2sFile.getAbsolutePath(), e.getMessage(), e);
      throw e;
    }
  }

  public DirectB2S setAsDefault(int emulatorId, String fileName) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    File folder = requireBackglassFolder(emulator);
    File b2sFile = new File(folder, fileName);

    String mainFileName = FileUtils.fromUniqueFile(fileName);
    File mainFile = new File(folder, mainFileName);
    if (!fileName.equals(mainFileName)) {
      if (mainFile.exists()) {
        // swap both files through a temporary name: version -> tmp, main -> version, tmp -> main
        File tempFile = new File(b2sFile.getParentFile(), b2sFile.getName() + ".tmp");
        if (!b2sFile.renameTo(tempFile)) {
          throw new RuntimeException("Cannot rename " + b2sFile + ", the file may be in use, operation ignored");
        }
        if (!mainFile.renameTo(b2sFile)) {
          if (!tempFile.renameTo(b2sFile)) {
            LOG.error("Cannot restore {} from {}", b2sFile, tempFile);
          }
          throw new RuntimeException("Cannot rename " + mainFile + ", the file may be in use, operation ignored");
        }
        if (!tempFile.renameTo(mainFile)) {
          // put the former main file back in place, then the version
          if (!b2sFile.renameTo(mainFile) || !tempFile.renameTo(b2sFile)) {
            LOG.error("Cannot restore {} and {} from {}", mainFile, b2sFile, tempFile);
          }
          throw new RuntimeException("Cannot rename " + tempFile + " to " + mainFile + ", operation ignored");
        }
        BackglassDisplaysFile.swapped(b2sFile, mainFile);
      }
      else if (!b2sFile.renameTo(mainFile)) {
        throw new RuntimeException("Cannot rename " + b2sFile + ", the file may be in use, operation ignored");
      }
      else {
        BackglassDisplaysFile.renamed(b2sFile, mainFile);
      }
      // both paths now hold another content
      cacheRemove(emulatorId, b2sFile);
      cacheRemove(emulatorId, mainFile);
    }

    // a main backglass of the other type (.directb2s vs .B2SPro) would remain active, so make it a version
    for (File sibling : BackglassNamingHelper.getSiblingBackglassFiles(mainFile)) {
      disableMainFile(emulatorId, sibling);
    }
    return reloadDirectB2SAndVersions(emulator, mainFileName);
  }

  public DirectB2S disable(int emulatorId, String fileName) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    String mainFileName = FileUtils.fromUniqueFile(fileName);
    File mainFile = new File(requireBackglassFolder(emulator), mainFileName);
    // disable the main files of all backglass types
    List<File> mainFiles = new ArrayList<>(BackglassNamingHelper.getSiblingBackglassFiles(mainFile));
    mainFiles.add(mainFile);
    for (File file : mainFiles) {
      disableMainFile(emulatorId, file);
    }
    return reloadDirectB2SAndVersions(emulator, fileName);
  }

  private void disableMainFile(int emulatorId, File mainFile) {
    if (mainFile.exists()) {
      File target = BackglassNamingHelper.uniqueBackglassFile(mainFile);
      if (!mainFile.renameTo(target)) {
        throw new RuntimeException("Cannot rename " + mainFile + " to " + target + ", the file may be in use");
      }
      BackglassDisplaysFile.renamed(mainFile, target);
      cacheRemove(emulatorId, mainFile);
      cacheRemove(emulatorId, target);
    }
  }

  /**
   * Deletes the active backglass file of the backglass the given file belongs to. All other versions
   * (of all backglass types sharing the same base name) are kept. To delete a specific version,
   * use {@link #deleteVersion(int, String)}.
   *
   * @return true when the active backglass file has been deleted
   */
  public boolean deleteBackglass(int emulatorId, String filename) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    File folder = getBackglassFolder(emulator);
    if (folder == null) {
      return false;
    }
    // always resolve from the file system, the cache may be outdated
    DirectB2S b2s = reloadDirectB2SAndVersions(emulator, filename);
    if (b2s == null || !b2s.isEnabled()) {
      LOG.info("No active backglass found for {}, nothing deleted", filename);
      return false;
    }

    File b2sFile = new File(folder, b2s.getFileName());
    if (b2sFile.exists() && b2sFile.delete()) {
      cacheRemove(emulatorId, b2sFile);
      LOG.info("Deleted active backglass {}", b2sFile.getAbsolutePath());
      BackglassDisplaysFile.deleted(b2sFile);
      reloadDirectB2SAndVersions(emulator, filename);
      return true;
    }
    LOG.error("Cannot delete {}", b2sFile.getAbsolutePath());
    return false;
  }

  public DirectB2S deleteVersion(int emulatorId, String filename) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    File b2sFile = new File(requireBackglassFolder(emulator), filename);
    if (b2sFile.exists() && b2sFile.delete()) {
      cacheRemove(emulatorId, b2sFile);
      LOG.info("Deleted {}", b2sFile.getAbsolutePath());
      BackglassDisplaysFile.deleted(b2sFile);
    }
    else {
      LOG.error("Cannot delete backglass version {}", b2sFile.getAbsolutePath());
      throw new RuntimeException("Cannot delete " + b2sFile.getName() + ", the file may be in use");
    }
    return reloadDirectB2SAndVersions(emulator, filename);
  }

//-------------------------------------------- SCREENRES ---

  public DirectB2sScreenRes getScreenRes(Game game, boolean perTableOnly) {
    if (game != null) {
      File b2sFile = game.getDirectB2SFile();
      String b2sFilename = BackglassNamingHelper.getRelativeBackglassFileName(game);
      DirectB2sScreenRes res = getScreenRes(b2sFile, perTableOnly);
      if (res != null) {
        res.setEmulatorId(game.getEmulatorId());
        res.setB2SFileName(b2sFilename);
        res.setGameId(game.getId());
      }
      return res;
    }
    return null;
  }

  public DirectB2sScreenRes getScreenRes(int emulatorId, String fileName, @Nullable Game game, boolean perTableOnly) {
    File b2sFile = getB2sFile(emulatorId, fileName);
    if (b2sFile != null) {
      DirectB2sScreenRes res = getScreenRes(b2sFile, perTableOnly);
      if (res != null) {
        res.setEmulatorId(emulatorId);
        res.setB2SFileName(fileName);
        res.setGameId(game != null ? game.getId() : -1);
        return res;
      }
    }
    return null;
  }

  public @Nullable DirectB2sScreenRes getGlobalScreenRes() {
    return getScreenRes((File) null, false);
  }

  private @Nullable DirectB2sScreenRes getScreenRes(@Nullable File b2sFile, boolean perTableOnly) {
    List<String> lines = readScreenRes(b2sFile, false, perTableOnly);
    if (lines == null) {
      return null;
    }
    DirectB2sScreenRes res = new DirectB2sScreenRes();
    res.setScreenresFilePath(lines.removeFirst());
    res.setGlobal(b2sFile == null || !isTableScreenRes(b2sFile, new File(res.getScreenresFilePath())));

    res.setVersion(lines.removeFirst());

    // a truncated or hand-edited file, missing values are read as 0
    if (lines.size() < 11) {
      LOG.warn("Screen res file {} has only {} values, missing ones are read as 0", res.getScreenresFilePath(), lines.size());
      while (lines.size() < 11) {
        lines.add("");
      }
    }

    ScreenSizes screens = getScreenSizes(lines);

    // cf https://github.com/vpinball/b2s-backglass/blob/7842b3638b62741e21ebb511e2a886fa2091a40f/b2s_screenresidentifier/b2s_screenresidentifier/module.vb#L105
    res.setPlayfieldWidth(ScreenResValue.parse(lines.getFirst(), screens.playfieldWidth()));
    res.setPlayfieldHeight(ScreenResValue.parse(lines.get(1), screens.playfieldHeight()));

    res.setBackglassWidth(ScreenResValue.parse(lines.get(2), screens.backglassWidth()));
    res.setBackglassHeight(ScreenResValue.parse(lines.get(3), screens.backglassHeight()));

    res.setBackglassDisplay(lines.get(4));

    res.setBackglassX(ScreenResValue.parse(lines.get(5), screens.backglassWidth()));
    res.setBackglassY(ScreenResValue.parse(lines.get(6), screens.backglassHeight()));

    res.setDmdWidth(ScreenResValue.parse(lines.get(7), screens.backglassWidth()));
    res.setDmdHeight(ScreenResValue.parse(lines.get(8), screens.backglassHeight()));

    res.setDmdX(ScreenResValue.parse(lines.get(9), screens.backglassWidth()));
    res.setDmdY(ScreenResValue.parse(lines.get(10), screens.backglassHeight()));

    if (lines.size() >= 12) {
      res.setDmYFlip("1".equals(lines.get(11)));
    }
    else {
      res.setDmYFlip(false);
    }

    if (lines.size() > 16) {
      res.setBackgroundX(ScreenResValue.parse(lines.get(12), screens.backglassWidth()));
      res.setBackgroundY(ScreenResValue.parse(lines.get(13), screens.backglassHeight()));

      res.setBackgroundWidth(ScreenResValue.parse(lines.get(14), screens.backglassWidth()));
      res.setBackgroundHeight(ScreenResValue.parse(lines.get(15), screens.backglassHeight()));

      File file = new File(lines.get(16));
      if (file.exists()) {
        res.setBackgroundFilePath(lines.get(16));
      }
      else {
        LOG.warn("Frame file referenced in .res does not exist, ignoring: {}", lines.get(16));
      }

      if (lines.size() > 17) {
        res.setB2SWindowPunch(lines.get(17));
      }
    }
    return res;
  }

  /**
   * Writes the sizes, positions and the backglass display into the screen res file the given values have been read from,
   * see {@link #getGlobalScreenRes()}. All other lines are kept, a backup {@code <name>.studio.bak} is written before the
   * first change.
   */
  public void saveGlobalScreenRes(@NonNull DirectB2sScreenRes res) throws IOException {
    File file = new File(res.getScreenresFilePath());
    // the encoding is unknown, a single byte charset keeps all bytes of the comments and paths
    String text = Files.readString(file.toPath(), StandardCharsets.ISO_8859_1);
    String nl = text.contains("\r\n") ? "\r\n" : "\n";
    List<String> lines = new ArrayList<>(Arrays.asList(text.split("\\r?\\n", -1)));

    // same as readScreenRes: all lines but the comments are values, also empty ones
    List<Integer> valueLines = new ArrayList<>();
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i);
      boolean end = i == lines.size() - 1 && line.isEmpty();
      if (!end && !line.startsWith("#") && !line.replace(" ", "").startsWith("#V")) {
        valueLines.add(i);
      }
    }
    if (valueLines.size() < 11) {
      throw new IOException("The file " + file.getAbsolutePath() + " is incomplete, it has only " + valueLines.size() + " values.");
    }

    List<String> values = valueLines.stream().map(i -> lines.get(i).trim()).toList();
    ScreenSizes screens = getScreenSizes(values);
    // percentages are kept for unchanged values, as long as they refer to the same screen
    boolean sameDisplay = values.get(4).equals(StringUtils.trim(res.getBackglassDisplay()));

    Map<Integer, Integer> pixels = new LinkedHashMap<>();
    pixels.put(0, res.getPlayfieldWidth());
    pixels.put(1, res.getPlayfieldHeight());
    pixels.put(2, res.getBackglassWidth());
    pixels.put(3, res.getBackglassHeight());
    pixels.put(5, res.getBackglassX());
    pixels.put(6, res.getBackglassY());
    pixels.put(7, res.getDmdWidth());
    pixels.put(8, res.getDmdHeight());
    pixels.put(9, res.getDmdX());
    pixels.put(10, res.getDmdY());
    if (values.size() > 16 && res.isBackglassCentered()) {
      pixels.put(12, res.getBackgroundX());
      pixels.put(13, res.getBackgroundY());
      pixels.put(14, res.getBackgroundWidth());
      pixels.put(15, res.getBackgroundHeight());
    }

    Map<Integer, String> updated = new LinkedHashMap<>();
    updated.put(4, StringUtils.trimToEmpty(res.getBackglassDisplay()));
    pixels.forEach((index, value) -> {
      boolean playfield = index < 2;
      boolean width = index == 0 || index == 2 || index == 5 || index == 7 || index == 9 || index == 12 || index == 14;
      int screenSize = playfield ? (width ? screens.playfieldWidth() : screens.playfieldHeight())
          : (width ? screens.backglassWidth() : screens.backglassHeight());
      String raw = values.get(index);
      if (ScreenResValue.parse(raw, screenSize) != value || (ScreenResValue.isPercent(raw) && !playfield && !sameDisplay)) {
        updated.put(index, Integer.toString(value));
      }
    });
    updated.forEach((index, value) -> {
      if (!values.get(index).equals(value)) {
        lines.set(valueLines.get(index), value);
      }
    });

    String result = String.join(nl, lines);
    if (result.equals(text)) {
      return;
    }

    File backup = new File(file.getParentFile(), file.getName() + ".studio.bak");
    if (!backup.exists()) {
      Files.copy(file.toPath(), backup.toPath());
    }
    try {
      AtomicFileWriter.write(file, result.getBytes(StandardCharsets.ISO_8859_1));
    }
    finally {
      cachedGlobalScreenRes = null;
    }
    LOG.info("Written screen res file {}", file.getAbsolutePath());
  }

  /**
   * The sizes percentages in a .res file refer to, 0 if the screens are unknown
   */
  private record ScreenSizes(int playfieldWidth, int playfieldHeight, int backglassWidth, int backglassHeight) {
  }

  /**
   * Same as B2S: the playfield is the leftmost screen, all other values refer to the backglass screen.
   *
   * @param values the lines of the .res file without comments
   */
  @NonNull
  private ScreenSizes getScreenSizes(@NonNull List<String> values) {
    List<MonitorInfo> monitors = values.stream().limit(16).anyMatch(ScreenResValue::isPercent) ? systemService.getMonitorInfos() : List.of();
    if (monitors.isEmpty()) {
      return new ScreenSizes(0, 0, 0, 0);
    }
    MonitorInfo playfield = monitors.getFirst();
    MonitorInfo backglass = null;
    if (values.size() > 4) {
      try {
        DirectB2sScreenRes res = new DirectB2sScreenRes();
        res.setBackglassDisplay(values.get(4));
        backglass = VPinScreenService.getBackglassMonitor(res, monitors);
      }
      catch (Exception e) {
        LOG.warn("Invalid backglass display \"{}\" in .res file, using the first screen", values.get(4));
      }
    }
    if (backglass == null) {
      backglass = playfield;
    }
    return new ScreenSizes(playfield.getWidth(), playfield.getHeight(), backglass.getWidth(), backglass.getHeight());
  }

  /**
   * Load a screen.res file and returns the lines
   *
   * @param b2sFile      The associated directb2s file to get table filename
   * @param withComment  Whether comment lines must be returned (true) or filtered (false)
   * @param perTableOnly Load only the file if it is table dedicated one, else null
   * @return the List of all lines in the file
   */
  private String getScreenresTxt() {
    if (screenresTxt == null) {
      // The default filename ScreenRes.txt can be altered by setting the registry key
      // Software\B2S\B2SScreenResFileNameOverride to a different filename.
      screenresTxt = StringUtils.defaultIfEmpty(
          systemService.readUserValue("Software\\B2S", "B2SScreenResFileNameOverride"),
          "ScreenRes.txt");
    }
    return screenresTxt;
  }

  /**
   * Whether the given screen res file is dedicated to the backglass (lookup steps 1 and 3), so not shared with other tables
   */
  private boolean isTableScreenRes(@NonNull File b2sFile, @NonNull File resFile) {
    String baseName = FilenameUtils.getBaseName(b2sFile.getName());
    File tableRes = new File(b2sFile.getParentFile(), baseName + ".res");
    File folderRes = new File(new File(b2sFile.getParentFile(), baseName), getScreenresTxt());
    String path = resFile.getAbsolutePath();
    return tableRes.getAbsolutePath().equalsIgnoreCase(path) || folderRes.getAbsolutePath().equalsIgnoreCase(path);
  }

  private @Nullable List<String> readScreenRes(@Nullable File b2sFile, boolean withComment, boolean perTableOnly) {
    String screenresTxt = getScreenresTxt();

    File target = null;
    if (b2sFile != null) {
      // see https://github.com/vpinball/b2s-backglass/wiki/Screenres.txt
      // When the B2S Server starts, it tries to find the ScreenRes files in this order  (from backglassServer documentation):
      //  1) tablename.res next to the tablename.vpx
      target = new File(b2sFile.getParentFile(), FilenameUtils.getBaseName(b2sFile.getName()) + ".res");
      if (!target.exists()) {
        //  2) Screenres.txt (or whatever set in the registry) in the same folder as tablename.vpx
        target = new File(b2sFile.getParentFile(), screenresTxt);
        if (perTableOnly || !target.exists()) {
          //  3) Screenres.txt (or whatever set in the registry) as tablename/Screenres.txt
          File tableFolder = new File(b2sFile.getParentFile(), FilenameUtils.getBaseName(b2sFile.getName()));
          target = new File(tableFolder, screenresTxt);
        }
      }
    }

    // load global screen res file
    if (target == null || !target.exists()) {
      // do not load global screenres if perTableOnly is requested !
      if (perTableOnly) {
        return null;
      }
      //  4) Screenres.txt ( or whatever you set in the registry) in the folder where the B2SBackglassServerEXE.exe is located
      target = new File(getBackglassServerFolder(), screenresTxt);

      // fall back to tables folder of the first emulator
      if (!target.exists()) {
        LOG.info("Failed to read Screenres.txt via standard patterns, trying first VPX emulator instead.");
        List<GameEmulator> vpxGameEmulators = emulatorService.getVpxGameEmulators();
        if (!vpxGameEmulators.isEmpty()) {
          GameEmulator emulator = vpxGameEmulators.getFirst();
          target = new File(emulator.getGamesDirectory(), "ScreenRes.txt");
        }

        if (!target.exists()) {
          LOG.error("Unable to read {}, please check the following :", screenresTxt);
          LOG.error("- your backglass server folder is registered: {}", getBackglassServerFolder());
          LOG.error("- A table-dedicated <tablename.res> or {} file is present in the same folder as your table", screenresTxt);
          LOG.error("- a {} file is present in the tables folder or in the backglass server folder", screenresTxt);
          return null;
        }
      }
    }

    boolean cacheable = b2sFile == null && !withComment;
    CachedScreenRes cached = cachedGlobalScreenRes;
    if (cacheable && cached != null && cached.isValid(target)) {
      // callers modify the list
      return new ArrayList<>(cached.lines());
    }

    // read before the content, so a change in the meantime invalidates the cache
    long lastModified = target.lastModified();
    long length = target.length();

    LOG.info("Reading screen res file: {}", target.getAbsolutePath());
    try (BufferedReader reader = new BufferedReader(new FileReader(target))) {
      String version = null;

      List<String> lines = new ArrayList<>();
      String line;
      while ((line = reader.readLine()) != null) {
        // detection of version
        // see https://github.com/vpinball/b2s-backglass/blob/7adc7d10b026863529ac3399b6e7235134cb80d0/b2s_screenresidentifier/b2s_screenresidentifier/module.vb#L93
        if (line.replace(" ", "").startsWith("#V2")) {
          version = line;
          // remove the line from the file, as we will reinsert proper version on top
          continue;
        }
        // written by former Studio versions for the B2S Pro server (3.x), the values are in the V2 format
        if (line.replace(" ", "").startsWith("#V3")) {
          version = SCREENRES_V2;
          continue;
        }
        if (withComment || !line.startsWith("#")) {
          lines.add(line.trim());
        }
      }
      if (version == null) {
        version = "# V1";
      }
      // insert additional information
      lines.addFirst(version);
      lines.addFirst(target.getAbsolutePath());
      if (cacheable) {
        cachedGlobalScreenRes = new CachedScreenRes(target.getAbsolutePath(), lastModified, length, List.copyOf(lines));
      }
      return lines;
    }
    catch (Exception e) {
      LOG.error("Cannor open screen res file {}", target.getAbsolutePath(), e);
      return null;
    }
  }


  public byte[] generateFrame(int emulatorId, String filename, @Nullable Game game, DirectB2SFrameType frameType) {
    File b2sFile = getB2sFile(emulatorId, filename);
    if (b2sFile != null && b2sFile.exists()) {
      try {
        DirectB2SData tableData = getDirectB2SData(b2sFile, emulatorId, filename);
        BufferedImage image = getPreviewBackgroundImage(tableData, game, false);
        if (image == null) {
          LOG.error("Cannot generate a frame for {}, the backglass has no background image", filename);
          return null;
        }

        // The background image should fit the full screen
        DirectB2sScreenRes screenres = getScreenRes(b2sFile, false);
        if (screenres != null) {
          int targetW = screenres.getFullBackglassWidth();
          int targetH = screenres.getFullBackglassHeight();
          return DirectB2SFrameTypeGenerator.generateAsByte(image, targetW, targetH, frameType, false);
        }
        else {
          LOG.error("Cannot read screenres and determine image dimensions for {} and emulator {}", filename, emulatorId);
        }
      }
      catch (IOException ioe) {
        LOG.error("Error in frame generation for {} and emulator {}", filename, emulatorId, ioe);
      }
    }
    return null;
  }

  protected void generateAndSaveFrame(DirectB2sScreenRes screenres, @Nullable Game game) {
    if (screenres.isBackglassCentered() && !DirectB2SFrameType.USE_FRAME.equals(screenres.getFrameType())) {
      byte[] frame = generateFrame(screenres.getEmulatorId(), screenres.getB2SFileName(), game, screenres.getFrameType());
      File b2sFile = getB2sFile(screenres.getEmulatorId(), screenres.getB2SFileName());
      if (frame != null && b2sFile != null && b2sFile.exists()) {
        File frameFolder = ScreenResFrame.getFramesFolder(b2sFile);
        if (frameFolder.exists() || frameFolder.mkdir()) {
          String name = FilenameUtils.getBaseName(screenres.getB2SFileName());
          File frameFile = new File(frameFolder, name + " " + screenres.getFrameType() + ".png");
          try {
            Files.deleteIfExists(frameFile.toPath());
            ByteArrayInputStream is = new ByteArrayInputStream(frame);
            try (FileOutputStream out = new FileOutputStream(frameFile)) {
              StreamUtils.copy(is, out);
              screenres.setBackgroundFilePath(frameFile.getAbsolutePath());
            }
          }
          catch (IOException ioe) {
            LOG.error("Error saving frame", ioe);
          }
        }
      }
    }
    else {
      LOG.debug("No frame to generate for {}", screenres.getB2SFileName());
    }
  }


  public void saveScreenRes(DirectB2sScreenRes screenres, @Nullable Game game) throws Exception {
    // possibly generate frame and modify screenres
    generateAndSaveFrame(screenres, game);

    // then save screenres
    File b2sFile = getB2sFile(screenres.getEmulatorId(), screenres.getB2SFileName());
    if (b2sFile == null) {
      throw new IOException("No backglass folder found for emulator " + screenres.getEmulatorId());
    }

    List<String> lines = readScreenRes(b2sFile, true, false);
    if (lines == null) {
      throw new IOException("Cannot find an existing table nor table .res");
    }
    String templateName = lines.removeFirst();

    // if already a table file exists, replace it, a shared file (global or next to the tables) is never overwritten
    File screenresFile = isTableScreenRes(b2sFile, new File(templateName)) ?
        new File(templateName) : new File(b2sFile.getParentFile(), FilenameUtils.getBaseName(b2sFile.getName()) + ".res");

    // written in a temp file first, so the existing file is kept if anything fails
    File tmpFile = new File(screenresFile.getParentFile(), screenresFile.getName() + ".tmp");
    {
      try (BufferedWriter writer = new BufferedWriter(new FileWriter(tmpFile))) {

        // check version number in case it is not in the original file
        String version = lines.removeFirst();
        if (!version.replace(" ", "").startsWith("#V2")) {
          // fetch the b2s version from the file itself
          File b2sServerExe = new File(getBackglassServerFolder(), "B2SBackglassServerEXE.exe");
          version = toScreenResVersion(FileVersion.fetch(b2sServerExe));
        }
        writer.write(version);
        writer.write(System.lineSeparator());

        // percentages of the existing file are kept for unchanged values, as long as they refer to the same screen
        List<String> values = lines.stream().filter(l -> !l.startsWith("#")).toList();
        ScreenSizes screens = getScreenSizes(values);
        boolean sameDisplay = values.size() > 4 && values.get(4).equals(StringUtils.trim(screenres.getBackglassDisplay()));

        int currentLine = 0;
        // 17 values are needed for the frame, comments do not count
        long valueCount = lines.stream().filter(l -> !l.startsWith("#")).count();
        while (valueCount++ < 17) {
          lines.add("");
        }
        for (String line : lines) {
          if (line.startsWith("#")) {
            writer.write(line);
          }
          else {
            // the playfield (0 and 1) does not depend on the backglass screen
            String percentage = sameDisplay || currentLine < 2 ? line : null;
            switch (currentLine++) {
              case 0:
                writer.write(ScreenResValue.format(screenres.getPlayfieldWidth(), percentage, screens.playfieldWidth()));
                break;
              case 1:
                writer.write(ScreenResValue.format(screenres.getPlayfieldHeight(), percentage, screens.playfieldHeight()));
                break;
              case 2:
                writer.write(ScreenResValue.format(screenres.getBackglassWidth(), percentage, screens.backglassWidth()));
                break;
              case 3:
                writer.write(ScreenResValue.format(screenres.getBackglassHeight(), percentage, screens.backglassHeight()));
                break;
              case 4:
                writer.write(screenres.getBackglassDisplay());
                break;
              case 5:
                writer.write(ScreenResValue.format(screenres.getBackglassX(), percentage, screens.backglassWidth()));
                break;
              case 6:
                writer.write(ScreenResValue.format(screenres.getBackglassY(), percentage, screens.backglassHeight()));
                break;
              case 7:
                writer.write(ScreenResValue.format(screenres.getDmdWidth(), percentage, screens.backglassWidth()));
                break;
              case 8:
                writer.write(ScreenResValue.format(screenres.getDmdHeight(), percentage, screens.backglassHeight()));
                break;
              case 9:
                writer.write(ScreenResValue.format(screenres.getDmdX(), percentage, screens.backglassWidth()));
                break;
              case 10:
                writer.write(ScreenResValue.format(screenres.getDmdY(), percentage, screens.backglassHeight()));
                break;
              case 11:
                writer.write(screenres.getDmdYFlip() ? "1" : "0");
                break;
              case 12:
                writer.write(ScreenResValue.format(screenres.getBackgroundX(), percentage, screens.backglassWidth()));
                break;
              case 13:
                writer.write(ScreenResValue.format(screenres.getBackgroundY(), percentage, screens.backglassHeight()));
                break;
              case 14:
                writer.write(ScreenResValue.format(screenres.getBackgroundWidth(), percentage, screens.backglassWidth()));
                break;
              case 15:
                writer.write(ScreenResValue.format(screenres.getBackgroundHeight(), percentage, screens.backglassHeight()));
                break;
              case 16:
                writer.write(StringUtils.defaultString(screenres.getBackgroundFilePath()));
                break;
              default:
                // write all other lines unchanged
                writer.write(line);
            }
          }
          writer.write(System.lineSeparator());
        }
      }
      catch (IOException e) {
        Files.deleteIfExists(tmpFile.toPath());
        throw e;
      }
      try {
        AtomicFileWriter.replace(tmpFile, screenresFile);
      }
      catch (IOException e) {
        throw new IOException("Cannot overwrite existing table screen res file " + screenresFile.getAbsolutePath() + ": " + e.getMessage(), e);
      }
      LOG.info("Written screen res file {}", screenresFile.getAbsolutePath());
    }

    // now everything is saved, automatically turns settings in B2STableSettings

    // the Game must have been got with gameService, this  will ensure that a scanned table is fetched and get the rom
    if (game != null) {
      DirectB2STableSettings settings = getTableSettings(game);
      if (settings == null && StringUtils.isNotEmpty(game.getRom())) {
        settings = new DirectB2STableSettings();
        settings.setRom(game.getRom());
      }
      // If no settings found and no rom on game to associate the settings with, skip that phase
      if (settings != null) {
        boolean hasToBeSaved = false;

        if (settings.getStartAsEXE() != 1 && screenres.isTurnOnRunAsExe()) {
          hasToBeSaved = true;
          settings.setStartAsEXE(1);
        }
        // mind here 0=visible
        if (settings.getStartBackground() != 0 && screenres.isTurnOnBackground()) {
          hasToBeSaved = true;
          settings.setStartBackground(0);
        }

        if (hasToBeSaved) {
          saveTableSettings(game, settings);
        }
      }
    }
  }

  /**
   * Converts the given screen of all table-dedicated .res files of the emulator to a new resolution.
   * <ul>
   *   <li>PLAYFIELD: the playfield size is set to the new resolution.</li>
   *   <li>BACKGLASS: the backglass (or the framed background, if a frame is used) is scaled from its current
   *   resolution to the new one, including the DMD, which is positioned relative to the backglass.</li>
   *   <li>DMD: the DMD size and position are scaled from the current DMD size to the new one.</li>
   * </ul>
   * Files that already match the target resolution are left untouched, modified files are backed up as .res.bak.
   *
   * @param dryRun if true, nothing is written and only the affected files are counted
   * @return the number of affected .res files
   */
  public int bulkResizeScreenRes(int emulatorId, ScreenResTarget target, int newWidth, int newHeight, boolean dryRun) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null || target == null || newWidth <= 0 || newHeight <= 0) {
      return 0;
    }

    int affected = 0;
    File gamesDirectory = new File(emulator.getGamesDirectory());
    Collection<File> resFiles = org.apache.commons.io.FileUtils.listFiles(gamesDirectory, new String[]{"res"}, true);
    for (File resFile : resFiles) {
      if (BackglassNamingHelper.findExistingBackglassFileName(resFile.getParentFile(), FilenameUtils.getBaseName(resFile.getName())) == null) {
        continue;
      }

      try {
        List<String> lines = Files.readAllLines(resFile.toPath());
        // indexes of the non-comment lines, they hold the values
        List<Integer> valueLines = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
          if (!lines.get(i).trim().startsWith("#")) {
            valueLines.add(i);
          }
        }
        if (valueLines.size() < 11) {
          continue;
        }

        // percentages adapt to the resolution of the screen
        boolean framed = valueLines.size() > 16 && !lines.get(valueLines.get(14)).isBlank() && !lines.get(valueLines.get(14)).trim().equals("0");
        int sizeIndex = ScreenResTarget.PLAYFIELD.equals(target) ? 0 : ScreenResTarget.DMD.equals(target) ? 7 : framed ? 14 : 2;
        if (ScreenResValue.isPercent(lines.get(valueLines.get(sizeIndex))) || ScreenResValue.isPercent(lines.get(valueLines.get(sizeIndex + 1)))) {
          continue;
        }

        int currentWidth;
        int currentHeight;
        switch (target) {
          case PLAYFIELD:
            currentWidth = parseIntSafe(lines.get(valueLines.get(0)).trim());
            currentHeight = parseIntSafe(lines.get(valueLines.get(1)).trim());
            break;
          case DMD:
            currentWidth = parseIntSafe(lines.get(valueLines.get(7)).trim());
            currentHeight = parseIntSafe(lines.get(valueLines.get(8)).trim());
            break;
          default:
            currentWidth = parseIntSafe(lines.get(valueLines.get(2)).trim());
            currentHeight = parseIntSafe(lines.get(valueLines.get(3)).trim());
            if (valueLines.size() > 16) {
              int bgWidth = parseIntSafe(lines.get(valueLines.get(14)).trim());
              int bgHeight = parseIntSafe(lines.get(valueLines.get(15)).trim());
              if (bgWidth > 0 && bgHeight > 0) {
                currentWidth = bgWidth;
                currentHeight = bgHeight;
              }
            }
        }

        if (currentWidth == newWidth && currentHeight == newHeight) {
          continue;
        }
        // the playfield is set, the other screens are scaled and need a valid current size
        if (!ScreenResTarget.PLAYFIELD.equals(target) && (currentWidth <= 0 || currentHeight <= 0)) {
          continue;
        }

        affected++;
        if (dryRun) {
          continue;
        }

        if (ScreenResTarget.PLAYFIELD.equals(target)) {
          lines.set(valueLines.get(0), Integer.toString(newWidth));
          lines.set(valueLines.get(1), Integer.toString(newHeight));
        }
        else {
          double scaleX = (double) newWidth / currentWidth;
          double scaleY = (double) newHeight / currentHeight;

          // value index -> true for x/width values, false for y/height values
          Map<Integer, Boolean> scaled = new LinkedHashMap<>();
          if (ScreenResTarget.BACKGLASS.equals(target)) {
            scaled.put(2, true);
            scaled.put(3, false);
            scaled.put(5, true);
            scaled.put(6, false);
            scaled.put(12, true);
            scaled.put(13, false);
            scaled.put(14, true);
            scaled.put(15, false);
          }
          // the DMD is positioned relative to the backglass and scales with it
          scaled.put(7, true);
          scaled.put(8, false);
          scaled.put(9, true);
          scaled.put(10, false);

          for (Map.Entry<Integer, Boolean> entry : scaled.entrySet()) {
            if (entry.getKey() >= valueLines.size()) {
              continue;
            }
            int lineIndex = valueLines.get(entry.getKey());
            String raw = lines.get(lineIndex).trim();
            if (raw.isEmpty() || ScreenResValue.isPercent(raw)) {
              continue;
            }
            long value = Math.round(parseIntSafe(raw) * (entry.getValue() ? scaleX : scaleY));
            lines.set(lineIndex, Long.toString(value));
          }
        }

        Files.copy(resFile.toPath(), new File(resFile.getParentFile(), resFile.getName() + ".bak").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.write(resFile.toPath(), lines);
        LOG.info("Converted {} of {} from {}x{} to {}x{}", target, resFile.getAbsolutePath(), currentWidth, currentHeight, newWidth, newHeight);
      }
      catch (Exception e) {
        LOG.error("Failed to scale screen res file {}: {}", resFile.getAbsolutePath(), e.getMessage(), e);
      }
    }
    return affected;
  }

  public String setScreenResFrame(int emulatorId, String b2sFilename, String screenName, InputStream is) throws IOException {
    if (StringUtils.isEmpty(screenName)) {
      LOG.error("No frame filename given for {}", b2sFilename);
      return null;
    }
    File b2sFile = getB2sFile(emulatorId, b2sFilename);
    if (b2sFile == null) {
      LOG.error("No backglass folder for emulator {}", emulatorId);
      return null;
    }
    // same folder as the generated frames, next to the backglass
    File frameFolder = ScreenResFrame.getFramesFolder(b2sFile);
    if (frameFolder.exists() || is != null && frameFolder.mkdirs()) {
      // The _Frames folder is shared by all tables of the emulator, so the stored name must be table specific.
      // Otherwise uploading a frame with the same original filename for another table overwrites this one.
      String tableName = FilenameUtils.getBaseName(b2sFilename);
      String frameName = StringUtils.startsWithIgnoreCase(screenName, tableName) ? screenName : tableName + " " + screenName;
      File frameFile = new File(frameFolder, frameName);
      Files.deleteIfExists(frameFile.toPath());
      if (is != null) {
        try (FileOutputStream out = new FileOutputStream(frameFile)) {
          StreamUtils.copy(is, out);
        }
      }
      // return the filename created or deleted in case of success
      return frameFile.getAbsolutePath();
    }
    else {
      LOG.error("Cannot create _Frames folder {}", frameFolder.getAbsolutePath());
      return null;
    }
  }

//----------------------------------- FrontendFullMedia manipulation ---

  public void useFrontendFullDMDMedia(int gameId) {
    TableDetails tableDetails = frontendService.getTableDetails(gameId);
    if (tableDetails != null) {
      String keepDisplays = VPinScreen.keepDisplaysAddScreen(tableDetails.getKeepDisplays(), VPinScreen.Menu);
      tableDetails.setKeepDisplays(keepDisplays);
      frontendService.saveTableDetails(gameId, tableDetails);
    }
  }

  public void grabFrontendFullDMDMedia(Game game) {
    FrontendMedia frontendMedia = frontendService.getGameMedia(game.getId());
    FrontendMediaItem item = frontendMedia.getDefaultMediaItem(VPinScreen.Menu);
    try {
      byte[] img = grabFromFrontendMedia(item);
      if (img != null) {
        String base64 = Base64.getEncoder().encodeToString(img);
        setDmdImage(game.getEmulatorId(), BackglassNamingHelper.getRelativeBackglassFileName(game), item.getFile().getName(), base64);
      }
    }
    catch (Exception ioe) {
      LOG.error("Error while grabbing image from frontendmedia", ioe);
    }
  }

  /**
   * Sets a media asset of the frontend as DMD image of the backglass. The first frames of videos are skipped, formats
   * other than PNG and JPG are converted, because the B2S server can't read them.
   */
  public boolean setDmdImageFromMedia(int emuId, @NonNull String filename, @Nullable FrontendMediaItem item) {
    byte[] img = grabFromFrontendMedia(item);
    if (img == null) {
      LOG.error("Cannot use media asset {} as DMD image of {}", item != null ? item.getFile().getAbsolutePath() : null, filename);
      return false;
    }

    String imageName = item.getFile().getName();
    String suffix = FilenameUtils.getExtension(imageName).toLowerCase();
    if (!List.of("png", "jpg", "jpeg").contains(suffix)) {
      // the grabbed frame of a video is a PNG already
      if (MimeTypeUtil.isImage(item.getMimeType())) {
        img = convertToPng(img);
        if (img == null) {
          LOG.error("Cannot read media asset {}", item.getFile().getAbsolutePath());
          return false;
        }
      }
      imageName = FilenameUtils.getBaseName(imageName) + ".png";
    }
    return setDmdImage(emuId, filename, imageName, Base64.getEncoder().encodeToString(img));
  }

  private static byte @Nullable [] convertToPng(byte[] img) {
    try {
      BufferedImage image = ImageIO.read(new ByteArrayInputStream(img));
      if (image != null) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
      }
    }
    catch (IOException e) {
      LOG.error("Failed to convert image: {}", e.getMessage(), e);
    }
    return null;
  }

  public byte[] grabFromFrontendMedia(FrontendMediaItem item) {
    if (item != null && item.getFile().exists()) {
      String baseType = MimeTypeUtil.mimeTypeToBaseType(item.getMimeType());
      if ("image".equals(baseType)) {
        try {
          return Files.readAllBytes(item.getFile().toPath());
        }
        catch (IOException e) {
          LOG.error("Failed to copy resource file as background: {}", e.getMessage(), e);
        }
      }
      else if ("video".equals(baseType)) {
        return VidUtil.grab(item.getFile());
      }
    }
    return null;
  }

//-------------------------------------------- PREVIEWS in BYTES[] ---

  // need an enriched game with rom
  public byte[] getPreviewBackground(Game game, boolean includeFrame) {
    DirectB2SData tableData = getDirectB2SData(game);
    return getPreviewBackground(tableData, game, includeFrame);
  }

  // need an enriched game with rom
  public byte[] getPreviewBackground(int emuId, String filename, @Nullable Game game, boolean includeFrame) {
    File b2sFile = getB2sFile(emuId, filename);
    if (b2sFile != null) {
      DirectB2SData tableData = getDirectB2SData(b2sFile, emuId, filename);
      return getPreviewBackground(tableData, game, includeFrame);
    }
    return null;
  }

  public byte[] getPreviewBackground(DirectB2SData tableData, @Nullable Game game, boolean includeFrame) {
    try {
      BufferedImage preview = getPreviewBackgroundImage(tableData, game, includeFrame);
      if (preview != null) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(preview, "png", baos);
        return baos.toByteArray();
      }
    }
    catch (IOException ioe) {
      LOG.error("Cannot generate preview image for {}", tableData.getFilename(), ioe);
    }
    return null;
  }

  private BufferedImage getPreviewBackgroundImage(DirectB2SData tableData, @Nullable Game game, boolean includeFrame) throws IOException {
    if (tableData != null && tableData.isBackgroundAvailable()) {
      String base64 = getBackgroundBase64(tableData.getEmulatorId(), tableData.getFilename());
      if (base64 != null) {
        byte[] bytes;
        try {
          bytes = Base64.getMimeDecoder().decode(sanitizeBase64(base64));
        }
        catch (IllegalArgumentException e) {
          LOG.error("Invalid background image data in {}: {}", tableData.getFilename(), e.getMessage());
          return null;
        }
        try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes)) {
          BufferedImage preview = ImageIO.read(bais);
          if (preview == null) {
            LOG.error("Unsupported background image format in {}", tableData.getFilename());
            return null;
          }
          boolean pluginUsed = isB2SPluginUsed(tableData.getEmulatorId(), game);
          if (tableData.getGrillHeight() > 0) {
            DirectB2STableSettings tableSettings = game != null ? getTableSettings(game) : null;
            boolean hideGrill = false;
            if (pluginUsed && (tableSettings == null || tableSettings.getHideGrill() == 2)) {
              hideGrill = isGrillHiddenByPlugin(tableData.getEmulatorId(), game);
            }
            else if (tableSettings != null && tableSettings.getHideGrill() == 2) {
              DirectB2ServerSettings serverSettings = getServerSettings(game.getEmulator());
              hideGrill = serverSettings != null && serverSettings.isHideGrill();
            }
            else {
              hideGrill = (tableSettings != null && tableSettings.getHideGrill() == 1);
            }
            if (hideGrill && tableData.getGrillHeight() < preview.getHeight()) {
              preview = preview.getSubimage(0, 0, preview.getWidth(), preview.getHeight() - tableData.getGrillHeight());
            }
          }

          // the plugin does not read the .res file with the frame
          if (includeFrame && !pluginUsed) {
            File b2sFile = getB2sFile(tableData.getEmulatorId(), tableData.getFilename());
            DirectB2sScreenRes screenres = b2sFile != null ? getScreenRes(b2sFile, true) : null;
            if (screenres != null && screenres.hasFrame()) {
              File frameFile = new File(screenres.getBackgroundFilePath());
              if (frameFile.exists()) {
                LOG.info("Rendering frame for {}: {}", tableData.getFilename(), frameFile.getAbsolutePath());
                BufferedImage combined = new BufferedImage(screenres.getBackgroundWidth(), screenres.getBackgroundHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics g = combined.getGraphics();

                BufferedImage frameImage = ImageIO.read(frameFile);
                g.drawImage(frameImage, 0, 0,
                    screenres.getBackgroundWidth(),
                    screenres.getBackgroundHeight(),
                    null);

                g.drawImage(preview,
                    screenres.getBackglassX() - screenres.getBackgroundX(),
                    screenres.getBackglassY() - screenres.getBackgroundY(),
                    screenres.getBackglassWidth(),
                    screenres.getBackglassHeight(),
                    null);
                g.dispose();
                preview = combined;
              }
              else {
                LOG.warn("Frame file does not exist during rendering, skipping for {}: {}", tableData.getFilename(), frameFile.getAbsolutePath());
              }
            }
          }
          return preview;
        }
      }
    }
    // not found or error
    return null;
  }

  /**
   * @return the grill setting of the B2S plugin for all tables, from the VPinballX.ini
   */
  private boolean isGrillHiddenByPlugin(int emulatorId, @Nullable Game game) {
    DirectB2STableSettings global = new DirectB2STableSettings();
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    Map<String, Map<String, String>> values = vpxSettingsService.getCachedIniValues(emulator);
    String section = getPluginSection(emulator, game);
    B2SPluginSettings.apply(values.getOrDefault(section.toLowerCase(Locale.ROOT), Map.of()), section, global, true);
    return global.isHideGrill();
  }

  public byte[] getPreviewDmd(Game game) {
    DirectB2SData tableData = getDirectB2SData(game);
    return getPreviewDmd(tableData, game);
  }

  public byte[] getPreviewDmd(DirectB2SData tableData, @Nullable Game game) {
    if (tableData != null && tableData.isDmdImageAvailable()) {
      String base64 = getDmdBase64(tableData.getEmulatorId(), tableData.getFilename());
      if (base64 != null) {
        try {
          return Base64.getMimeDecoder().decode(sanitizeBase64(base64));
        }
        catch (IllegalArgumentException e) {
          LOG.error("Invalid DMD image data in {}: {}", tableData.getFilename(), e.getMessage());
        }
      }
    }
    // not found or error
    return null;
  }

  private static String dataCacheKey(int emulatorId, File b2sFile) {
    return emulatorId + "|" + b2sFile.getAbsolutePath();
  }

  private void cacheAdd(int emulatorId, File b2sFile, DirectB2SData data) {
    cacheDirectB2SData.put(dataCacheKey(emulatorId, b2sFile), new CachedData(b2sFile.length(), b2sFile.lastModified(), data));
  }

  private void cacheRemove(int emulatorId, File b2sFile) {
    cacheDirectB2SData.remove(dataCacheKey(emulatorId, b2sFile));
  }

  private String[] imagesCacheAdd(File b2sFile, DirectB2SDataExtractor extractor) {
    String[] images = new String[]{extractor.getBackgroundBase64(), extractor.getDmdBase64()};
    cacheImagesBase64.put(imagesCacheKey(b2sFile), images);
    return images;
  }

  /**
   * size and date are part of the key, so any rewrite of the file, by studio or not, invalidates the entry
   */
  private String imagesCacheKey(File b2sFile) {
    return b2sFile.getAbsolutePath() + "|" + b2sFile.length() + "|" + b2sFile.lastModified();
  }


  private DirectB2STableSettings tableSettingsCacheGet(String rom, String tableName) {
    DirectB2STableSettings entry = StringUtils.isNotEmpty(rom) ? cacheB2STableSettings.get(rom) : null;
    if (entry == null && StringUtils.isNotEmpty(tableName)) {
      entry = cacheB2STableSettings.get(tableName);
    }
    return entry;
  }

//------------------------------

  /**
   * The header of a .res file is the version of its format, not the one of the server: all B2S servers, incl. the
   * B2S Pro server (3.x), only check for "#V2". Servers 1.x do not know that format.
   */
  static String toScreenResVersion(@Nullable String b2sServerVersion) {
    if (b2sServerVersion != null && (b2sServerVersion.startsWith("1.") || b2sServerVersion.startsWith("2."))) {
      return "# V" + b2sServerVersion;
    }
    return SCREENRES_V2;
  }

  public static int parseIntSafe(String value) {
    return parseIntSafe(value, 0);
  }

  public static int parseIntSafe(String value, int defaultValue) {
    try {
      if (!StringUtils.isEmpty(value)) {
        value = value.replaceAll("@", "").trim();
        return Integer.parseInt(value);
      }
    }
    catch (NumberFormatException e) {
      //ignore
    }
    return defaultValue;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    long start = System.currentTimeMillis();
    // force initialisation of table cache
    clearCache();
    emulatorService.addEmulatorChangeListener(this);
    LOG.info("{} initialization finished, took {}ms", this.getClass().getSimpleName(), (System.currentTimeMillis() - start));
  }
}
