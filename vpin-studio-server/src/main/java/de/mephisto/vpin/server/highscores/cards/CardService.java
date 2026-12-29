package de.mephisto.vpin.server.highscores.cards;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import de.mephisto.vpin.commons.fx.ImageUtil;
import de.mephisto.vpin.commons.fx.cards.CardGraphicsHighscore;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.cards.*;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.highscores.ScoreRepresentation;
import de.mephisto.vpin.restclient.highscores.logging.SLOG;
import de.mephisto.vpin.server.competitions.ScoreSummary;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.frontend.standalone.StandaloneMediaAccessStrategy;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.MediasFolderService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.highscores.*;
import de.mephisto.vpin.server.mania.ManiaService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.DefaultPictureService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vps.VpsService;
import javafx.application.Platform;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class CardService implements InitializingBean, HighscoreChangeListener, PreferenceChangedListener, TableStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(CardService.class);

  private final static int CARD_GENERATION_TIMEOUT_SECONDS = 15;

  /**
   * Marker written into every generated PNG, used to identify generated media
   */
  private final static String CARD_MARKER = "Highscore Card";

  /**
   * The image formats the card layers can render, WebP images are converted
   */
  private final static List<String> IMAGE_SUFFIXES = List.of("png", "apng", "jpg", "jpeg", "gif", "bmp", "webp");

  /**
   * How long the friends scores of the previews are kept
   */
  private final static long FRIENDS_SCORES_CACHE_MS = 5 * 60 * 1000;

  @Autowired
  private HighscoreService highscoreService;

  @Autowired
  private DefaultPictureService defaultPictureService;

  @Autowired
  private VpsService vpsService;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private CardTemplatesService cardTemplatesService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private ManiaService maniaService;

  @Autowired
  private MediasFolderService mediasFolderService;

  private CardSettings cardSettings;


  private final Map<Integer, List<Score>> friendsScoreCache = new ConcurrentHashMap<>();
  private final Map<Integer, Long> friendsScoreCacheTime = new ConcurrentHashMap<>();

  public byte[] generateTableCardFile(Game game, CardTemplateType templateType) {
    CardTemplate template = cardTemplatesService.getTemplateForGame(game, templateType);
    ScoreSummary summary = getScoreSummary(game, template, true);
    return generatePreview(game, summary, template);
  }

  public byte[] generateTemplateTableCardFile(Game game, CardTemplateType templateType, long templateId) {
    CardTemplate template = cardTemplatesService.getTemplateOrDefault(templateId, templateType);
    ScoreSummary summary = getScoreSummary(game, template, true);
    return generatePreview(game, summary, template);
  }

  public boolean generateHighscoreCard(Game game) {
    return generateCard(game, CardTemplateType.HIGSCORE_CARD);
  }

  public boolean generateCard(Game game, CardTemplateType templateType) {
    CardTemplate template = cardTemplatesService.getTemplateForGame(game, templateType);
    return generateCard(game, template);
  }

  public boolean generateCard(Game game, CardTemplateType templateType, Long templateId) {
    CardTemplate template = cardTemplatesService.getTemplateOrDefault(templateId, templateType);
    return generateCard(game, template);
  }

  @NonNull
  private ScoreSummary getScoreSummary(Game game, CardTemplate template, boolean generatePreview) {
    long serverId = preferencesService.getPreferenceValueLong(PreferenceNames.DISCORD_GUILD_ID, -1);
    ScoreSummary summary = (template != null && template.isRenderScoreDates()) ?
        highscoreService.getScoreSummaryWithDates(serverId, game) :
        highscoreService.getScoreSummary(serverId, game);

    if (template != null && template.isRenderFriends()) {
      summary.mergeScores(getFriendsScores(game, generatePreview));
    }
    return summary;
  }

  /**
   * Returns the friends scores for the given game.
   * Previews use a simple cache until a real card is generated, should be sufficient while editing.
   */
  @NonNull
  private List<Score> getFriendsScores(Game game, boolean useCache) {
    if (!Features.MANIA_ENABLED || !Features.MANIA_SOCIAL_ENABLED) {
      return Collections.emptyList();
    }

    if (useCache) {
      List<Score> cached = friendsScoreCache.get(game.getId());
      Long cachedAt = friendsScoreCacheTime.get(game.getId());
      if (cached != null && cachedAt != null && System.currentTimeMillis() - cachedAt < FRIENDS_SCORES_CACHE_MS) {
        return cached;
      }
    }

    try {
      List<Score> friendsScores = maniaService.getFriendsScoresFor(game);
      friendsScoreCache.put(game.getId(), friendsScores);
      friendsScoreCacheTime.put(game.getId(), System.currentTimeMillis());
      return friendsScores;
    }
    catch (Exception e) {
      LOG.error("Failed to fetch friends scores for \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      return Collections.emptyList();
    }
  }

  private byte[] generatePreview(Game game, ScoreSummary summary, CardTemplate template) {
    try {
      BufferedImage bufferedImage = doGenerateCardImage(game, summary, template);
      if (bufferedImage != null) {
        return ImageUtil.toBytes(bufferedImage);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to generate highscore preview", e);
      SLOG.error("Failed to generate highscore card: " + e.getMessage());
    }
    return null;
  }

  /**
   * Generate the card and store it
   */
  public synchronized boolean generateCard(Game game, CardTemplate template) {
    try {
      // Standalone mode or an emulator without a media folder
      boolean standalone = isUsingMediasFolder(game);
      if (standalone && !isVpx109(game)) {
        LOG.info("Skipped card generation for \"{}\", only VPX 10.9 uses the medias folder of the table.", game.getGameDisplayName());
        SLOG.info("Skipped card generation for \"" + game.getGameDisplayName() + "\", only VPX 10.9 uses the medias folder of the table.");
        return false;
      }

      String screenName = cardSettings.getPopperScreen();
      boolean wheelTemplate = template.getTemplateType() != null && template.getTemplateType().equals(CardTemplateType.WHEEL);

      ScoreSummary summary = getScoreSummary(game, template, false);
      if (wheelTemplate) {
        screenName = VPinScreen.Wheel.getSegment();
      }

      if (!wheelTemplate && (summary.getScores().isEmpty() || StringUtils.isEmpty(summary.getRaw()))) {
        LOG.info("Skipped card generation for \"{}\", no scores found.", game.getGameDisplayName());
        SLOG.info("Skipped card generation for \"" + game.getGameDisplayName() + "\", no scores found.");
        return false;
      }

      if (StringUtils.isEmpty(screenName)) {
        LOG.info("Skipped card generation, no target screen set.");
        SLOG.info("Skipped card generation, no target screen set.");
        return false;
      }

      if (!wheelTemplate && game.isCardDisabled()) {
        LOG.info("Skipped card generation for \"{}\", generation not enabled.", game.getGameDisplayName());
        SLOG.info("Skipped card generation for \"" + game.getGameDisplayName() + "\", generation not enabled.");
        return false;
      }

      BufferedImage bufferedImage = doGenerateCardImage(game, summary, template);
      if (bufferedImage != null) {
        File highscoreCard = getCardFile(game, screenName);
        if (standalone) {
          if (highscoreCard.exists() && !isGeneratedCard(highscoreCard)) {
            // fails if the file is locked, it is never overwritten
            LOG.info("Kept existing media as {}", StandaloneMediaAccessStrategy.backupMedia(game, highscoreCard).getAbsolutePath());
          }
        }
        // the original wheel is always kept: it is the wheel icon input of the next generation (see getWheelImage)
        else if (wheelTemplate || cardSettings.isBackupAsset()) {
          //Prepend cards and Backup existing asset
          highscoreCard = ImageUtil.backupPNGByMarker(highscoreCard, CARD_MARKER);
        }

        if (highscoreCard.exists() && !highscoreCard.delete()) {
          LOG.info("Writing highscore card {} failed, file is locked.", highscoreCard.getAbsolutePath());
          SLOG.info("Writing highscore card " + highscoreCard.getAbsolutePath() + " failed, file is locked.");
        }
        else {
          ImageUtil.writePNG(bufferedImage, highscoreCard, CARD_MARKER);
          LOG.info("Written highscore card: {}", highscoreCard.getAbsolutePath());
          SLOG.info("Written highscore card: " + highscoreCard.getAbsolutePath());
          if (standalone) {
            backupHidingMedia(game, VPinScreen.valueOfScreen(screenName), highscoreCard);
          }
          // the copy VPX 10.9 shows. No asset event: it would evict the game, which may be scanned right now
          mediasFolderService.requestUpdate(game.getId());
          return true;
        }
      }
    }
    catch (
        Exception e) {
      LOG.error("Failed to generate highscore card: {}", e.getMessage(), e);
      SLOG.error("Failed to generate highscore card: " + e.getMessage());
    }
    return false;
  }

  /**
   * VPX prefers videos and animated images over the generated PNG file when they have the same name, so they are renamed.
   */
  private void backupHidingMedia(@NonNull Game game, @NonNull VPinScreen screen, @NonNull File card) {
    for (File file : getMediaAccessStrategy().getObsoleteMedia(game, screen, null, card)) {
      try {
        LOG.info("Kept existing media as {}", StandaloneMediaAccessStrategy.backupMedia(game, file).getAbsolutePath());
      }
      catch (IOException e) {
        LOG.warn("Failed to rename {}, VPX shows it instead of the generated card: {}", file.getAbsolutePath(), e.getMessage());
        SLOG.warn("Failed to rename " + file.getAbsolutePath() + ", VPX shows it instead of the generated card.");
      }
    }
  }

  /**
   * @return true if the file has been written by the card generator
   */
  public static boolean isGeneratedCard(@NonNull File file) {
    return ImageUtil.hasMarker(file, CARD_MARKER);
  }

  private MediaAccessStrategy getMediaAccessStrategy() {
    return frontendService.getFrontendConnector().getMediaAccessStrategy();
  }

  private boolean isUsingMediasFolder(@NonNull Game game) {
    return MediaAccessStrategy.isUsingMediasFolder(getMediaAccessStrategy(), game);
  }

  private static boolean isVpx109(@NonNull Game game) {
    return game.isVpxGame() && game.getEmulator() != null
        && EmulatorVersion.isVpx109CommandLine(game.getEmulator().getEmulatorVersion());
  }

  /*
   * The card must be drawn synchronized and in a FX thread.
   * We need to wait until finished, because otherwise the UI would show the previous result
   */
  @Nullable
  private BufferedImage doGenerateCardImage(@NonNull Game game, @Nullable ScoreSummary summary, CardTemplate template) throws Exception {
    // fetch DB data before entering the FX thread to avoid blocking the JavaFX Application Thread
    int[] res = getCardResolution(template.getTemplateType());
    CardData data = getCardData(game, summary, template, true);

    // sync between FX thread and calling thread
    CountDownLatch latch = new CountDownLatch(1);
    BufferedImage[] generatedImage = {null};
    Platform.runLater(() -> {
      try {
        CardGraphicsHighscore cardGraphics = new CardGraphicsHighscore(false);
        cardGraphics.setTemplate(template);

        cardGraphics.setData(data, res[0], res[1]);
        // resize the cards to the needed resolution
        cardGraphics.resize(res[0], res[1]);

        // then export image
        generatedImage[0] = cardGraphics.snapshot();

        LOG.info("Finished card generation for \"{}\"", game.getGameDisplayName());
      }
      finally {
        latch.countDown();
      }
    });
    // wait for termination of FX thread, but never block forever:
    // this thread may be holding the sole Hikari/JPA connection (open-in-view), so an
    // unbounded wait here can wedge the entire database if the FX thread is stuck.
    if (!latch.await(CARD_GENERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
      LOG.error("Timed out after {}s waiting for JavaFX card generation of \"{}\"", CARD_GENERATION_TIMEOUT_SECONDS, game.getGameDisplayName());
      SLOG.error("Timed out waiting for card generation of \"" + game.getGameDisplayName() + "\"");
      return null;
    }

    return generatedImage[0];
  }

  public int[] getCardResolution(CardTemplateType templateType) {
    return switch (templateType) {
      case HIGSCORE_CARD -> {
        if (cardSettings.isCustomResolution()) {
          yield new int[]{cardSettings.getCardWidth(), cardSettings.getCardHeight()};
        }
        yield new int[]{cardSettings.getCardResolution().toWidth(), cardSettings.getCardResolution().toHeight()};
      }
      case INSTRUCTIONS_CARD -> new int[]{CardResolution.HDReady.toWidth(), CardResolution.HDReady.toHeight()};
      case WHEEL -> new int[]{CardResolution.WHEEL.toWidth(), CardResolution.WHEEL.toHeight()};
    };
  }

//-----------------------------------------

  public List<String> getImages(String subfolder) {
    File folder = new File(SystemService.RESOURCES, subfolder);
    if (!folder.exists() && !folder.mkdirs()) {
      LOG.error("Failed to create image subfolder {}", subfolder);
    }

    File[] files = folder.listFiles((dir, name) -> name.endsWith("jpg") || name.endsWith("png"));
    if (files == null) {
      return Collections.emptyList();
    }
    return Arrays.stream(files).sorted().map(f -> FilenameUtils.getBaseName(f.getName())).collect(Collectors.toList());
  }

  @Nullable
  public File getImage(String subfolder, @Nullable String imageName) {
    if (StringUtils.isEmpty(imageName)) {
      return null;
    }
    String image = imageName.replaceAll("\\+", " ");
    File folder = new File(SystemService.RESOURCES, subfolder);
    File[] files = folder.listFiles((dir, name) -> FilenameUtils.getBaseName(name).equalsIgnoreCase(image));
    if (files != null && files.length > 0) {
      return files[0];
    }
    return null;
  }

  @Nullable
  public byte[] getBytes(String subfolder, @Nullable String imageName) {
    try {
      File file = getImage(subfolder, imageName);
      if (file == null || !file.exists()) {
        if (StringUtils.isNotEmpty(imageName)) {
          LOG.warn("The {} image \"{}\" does not exist (anymore), it is ignored.", subfolder, imageName);
        }
        return null;
      }
      return org.apache.commons.io.FileUtils.readFileToByteArray(file);
    }
    catch (IOException ioe) {
      LOG.error("Cannot open {} image {}", subfolder, imageName, ioe);
      return null;
    }
  }

  public CardTemplate getCardTemplate(long templateId) {
    return cardTemplatesService.getTemplate(templateId);
  }

  public CardData getCardData(Game game, long templateId, boolean withStreams) {
    CardTemplate template = cardTemplatesService.getTemplate(templateId);
    return getCardData(game, template, withStreams);
  }

  public CardData getCardData(Game game, CardTemplate template, boolean withStreams) {
    ScoreSummary summary = getScoreSummary(game, template, true);
    return getCardData(game, summary, template, withStreams);
  }

  private CardData getCardData(Game game, ScoreSummary summary, CardTemplate template, boolean withStreams) {
    CardData cardData = new CardData();

    VpsTable vpsTable = null;
    String vpsTableId = game.getExtTableId();
    if (!StringUtils.isEmpty(vpsTableId)) {
      vpsTable = vpsService.getTableById(vpsTableId);
    }
    if (vpsTable != null) {
      cardData.setVpsName(vpsTable.getName());
      cardData.setManufacturer(vpsTable.getManufacturer());
      cardData.setYear(vpsTable.getYear() > 0 ? vpsTable.getYear() : null);
      cardData.setVpsTableId(vpsTableId);
    }

    // load overwrites
    TableDetails details = frontendService.getTableDetails(game.getId());
    if (details != null) {
      if (StringUtils.isNotEmpty(details.getManufacturer())) {
        cardData.setManufacturer(details.getManufacturer());
      }
      if (details.getGameYear() != null) {
        cardData.setYear(details.getGameYear());
      }
    }

    cardData.setGameId(game.getId());
    cardData.setGameDisplayName(game.getGameDisplayName());
    cardData.setGameName(game.getGameName());

    if (withStreams) {
      cardData.setBackground(getImage(game, cardData, template, "background"));
      cardData.setWheel(getImage(game, cardData, template, "wheel"));

      cardData.setFallbackBackground(getBytes("backgrounds", template.getBackground()));
      if (template.getFrame() != null) {
        cardData.setFrame(getBytes("frames", template.getFrame()));
      }

      if (template.isRenderManufacturerLogo()) {
        cardData.setManufacturerLogo(getImage(game, cardData, template, "manufacturerLogo"));
      }

      if (template.isRenderOtherMedia()) {
        cardData.setOtherMedia(getImage(game, cardData, template, "otherMedia"));
      }
    }

    if (summary != null) {
      cardData.setRawScore(summary.getRaw());

      JsonMapper mapper = JsonMapper.builder()
          .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
          .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
          .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .build();
      ArrayList<ScoreRepresentation> scores = new ArrayList<>();
      for (Score score : summary.getScores()) {
        try {
          String s = mapper.writeValueAsString(score);
          ScoreRepresentation scoreRepresentation = mapper.readValue(s, ScoreRepresentation.class);
          //the external flag is not serialized, so transfer it manually
          scoreRepresentation.setExternal(score.isExternal());
          scores.add(scoreRepresentation);
        }
        catch (Exception e) {
          LOG.error("cannot decode score %s", score.getFormattedScore(), e);
        }
      }
      cardData.setScores(scores);
    }

    return cardData;
  }

  public byte[] getImage(Game game, CardData cardData, CardTemplate template, String imageName) {
    try {
      if ("background".equals(imageName)) {
        File background = defaultPictureService.getRawDefaultPicture(game);
        if (background != null && !background.exists()) {
          defaultPictureService.extractDefaultPicture(game);
        }
        if (background != null && background.exists()) {
          return org.apache.commons.io.FileUtils.readFileToByteArray(background);
        }
      }
      else if ("wheel".equals(imageName)) {
        File wheel = getWheelImage(game, template);
        if (wheel != null) {
          return readImage(wheel);
        }
      }
      else if ("manufacturerLogo".equals(imageName)) {
        File manufacturer = defaultPictureService.getManufacturerPicture(cardData.getManufacturer(), cardData.getYear(), template.isManufacturerLogoUseYear());
        if (manufacturer != null && manufacturer.exists()) {
          return org.apache.commons.io.FileUtils.readFileToByteArray(manufacturer);
        }
      }
      else if ("otherMedia".equals(imageName)) {
        if (template.getOtherMediaScreen() != null) {
          // a generated card must never be drawn into itself
          File media = findImage(game, template.getOtherMediaScreen(), false);
          if (media != null) {
            return readImage(media);
          }
        }
      }
    }
    catch (IOException e) {
      LOG.info("Cannot load {} for game {}: {}", imageName, game.getGameDisplayName(), e.getMessage());
    }
    return null;
  }

  /**
   * Returns the wheel image used as input for the cards.
   * A wheel template writes its result into the wheel screen, so a generated wheel must never be used as
   * input of a wheel template, otherwise every generation would be drawn on top of the previous one.
   */
  @Nullable
  private File getWheelImage(Game game, @Nullable CardTemplate template) {
    boolean wheelTemplate = template != null && CardTemplateType.WHEEL.equals(template.getTemplateType());
    return findImage(game, VPinScreen.Wheel, !wheelTemplate);
  }

  /**
   * @return the image the frontend shows, or another image of the screen if the cards can not render it (e.g. a video)
   */
  @Nullable
  private File findImage(@NonNull Game game, @NonNull VPinScreen screen, boolean includeGenerated) {
    MediaAccessStrategy strategy = getMediaAccessStrategy();
    VPinScreen mediaScreen = isUsingMediasFolder(game) ? StandaloneMediaAccessStrategy.getMediaScreen(screen) : screen;
    FrontendMediaItem defaultItem = frontendService.getDefaultMediaItem(game, mediaScreen);
    if (defaultItem != null && isUsableImage(defaultItem.getFile(), includeGenerated)) {
      return defaultItem.getFile();
    }
    List<File> images = frontendService.getMediaItems(game, mediaScreen).stream()
        .map(FrontendMediaItem::getFile)
        .filter(file -> isUsableImage(file, includeGenerated))
        .sorted(Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER))
        .toList();
    if (images.isEmpty()) {
      return null;
    }
    File image = strategy.getDefaultMediaFile(game, mediaScreen, images);
    return image != null ? image : images.getFirst();
  }

  private boolean isUsableImage(@NonNull File file, boolean includeGenerated) {
    return file.exists() && IMAGE_SUFFIXES.contains(FilenameUtils.getExtension(file.getName()).toLowerCase(Locale.ROOT))
        && (includeGenerated || !isGeneratedCard(file));
  }

  /**
   * JavaFX has no WebP support, so these images are converted to PNG.
   */
  private static byte[] readImage(@NonNull File file) throws IOException {
    if ("webp".equalsIgnoreCase(FilenameUtils.getExtension(file.getName()))) {
      return ImageUtil.toBytes(ImageUtil.loadImage(file));
    }
    return org.apache.commons.io.FileUtils.readFileToByteArray(file);
  }

  @NonNull
  public File getCardFile(@NonNull Game game, @NonNull String screenName) {
    VPinScreen screen = VPinScreen.valueOf(screenName);
    // the media strategy names the file, e.g. "(Backglass) <table>.png" in the medias folder of Standalone mode
    return getMediaAccessStrategy().createGeneratedMedia(game, screen, "png");
  }

  @Override
  public void highscoreChanged(@NonNull HighscoreChangeEvent event) {
    //not used for card generation
  }

  @Override
  public void highscoreUpdated(@NonNull Game game, @NonNull Highscore highscore) {
    generateHighscoreCard(game);
  }

  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) throws Exception {
    if (PreferenceNames.HIGHSCORE_CARD_SETTINGS.equalsIgnoreCase(propertyName)) {
      cardSettings = preferencesService.getJsonPreference(PreferenceNames.HIGHSCORE_CARD_SETTINGS, CardSettings.class);
      if (cardSettings == null) {
        cardSettings = new CardSettings();
      }
    }
  }

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {

  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    // nothing to do: the highscore scan executed on table exit fires highscoreUpdated() when the scores changed,
    // which generates the card. Generating here too would create the card twice (and first with the old scores).
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    this.highscoreService.addHighscoreChangeListener(this);
    this.preferencesService.addChangeListener(this);
    this.frontendStatusService.addTableStatusChangeListener(this);
    this.preferenceChanged(PreferenceNames.HIGHSCORE_CARD_SETTINGS, null, null);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
