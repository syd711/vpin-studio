package de.mephisto.vpin.restclient.client;

import de.mephisto.vpin.restclient.RestClient;
import de.mephisto.vpin.restclient.altcolor.AltColorServiceClient;
import de.mephisto.vpin.restclient.altsound.AltSoundServiceClient;
import de.mephisto.vpin.restclient.alx.AlxServiceClient;
import de.mephisto.vpin.restclient.assets.AssetServiceClient;
import de.mephisto.vpin.restclient.assets.TableAssetSourcesServiceClient;
import de.mephisto.vpin.restclient.backups.BackupServiceClient;
import de.mephisto.vpin.restclient.iscored.IScoredServiceClient;
import de.mephisto.vpin.restclient.webhooks.WebhooksServiceClient;
import de.mephisto.vpin.restclient.cards.CardData;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.cards.HighscoreCardTemplatesServiceClient;
import de.mephisto.vpin.restclient.cards.HighscoreCardsServiceClient;
import de.mephisto.vpin.restclient.competitions.CompetitionsServiceClient;
import de.mephisto.vpin.restclient.components.ComponentServiceClient;
import de.mephisto.vpin.restclient.converter.MediaConversionServiceClient;
import de.mephisto.vpin.restclient.directb2s.BackglassServiceClient;
import de.mephisto.vpin.restclient.discord.DiscordServiceClient;
import de.mephisto.vpin.restclient.dmd.DMDPositionServiceClient;
import de.mephisto.vpin.restclient.dmd.DMDServiceClient;
import de.mephisto.vpin.restclient.dof.DOFServiceClient;
import de.mephisto.vpin.restclient.doftester.DOFTesterServiceClient;
import de.mephisto.vpin.restclient.doflinx.DOFLinxServiceClient;
import de.mephisto.vpin.restclient.emulators.EmulatorServiceClient;
import de.mephisto.vpin.restclient.fp.FuturePinballServiceClient;
import de.mephisto.vpin.restclient.frontend.FrontendServiceClient;
import de.mephisto.vpin.restclient.games.*;
import de.mephisto.vpin.restclient.highscores.HigscoreBackupServiceClient;
import de.mephisto.vpin.restclient.hooks.HooksServiceClient;
import de.mephisto.vpin.restclient.ini.IniServiceClient;
import de.mephisto.vpin.restclient.jobs.JobsServiceClient;
import de.mephisto.vpin.restclient.mania.ManiaServiceClient;
import de.mephisto.vpin.restclient.achievements.AchievementsServiceClient;
import de.mephisto.vpin.restclient.notifications.NotificationsServiceClient;
import de.mephisto.vpin.restclient.patcher.PatcherServiceClient;
import de.mephisto.vpin.restclient.players.PlayersServiceClient;
import de.mephisto.vpin.restclient.playlists.PlaylistsServiceClient;
import de.mephisto.vpin.restclient.preferences.PreferencesServiceClient;
import de.mephisto.vpin.restclient.puppacks.PupPackServiceClient;
import de.mephisto.vpin.restclient.recorder.RecorderServiceClient;
import de.mephisto.vpin.restclient.res.ResServiceClient;
import de.mephisto.vpin.restclient.system.FolderChooserServiceClient;
import de.mephisto.vpin.restclient.system.SystemServiceClient;
import de.mephisto.vpin.restclient.tagging.TaggingServiceClient;
import de.mephisto.vpin.restclient.mcp.McpServiceClient;
import de.mephisto.vpin.restclient.textedit.TextEditorServiceClient;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.vpauthenticators.VpAuthenticationServiceClient;
import de.mephisto.vpin.restclient.vpmu.VpmuServiceClient;
import de.mephisto.vpin.restclient.vpinmame.VPinMameServiceClient;
import de.mephisto.vpin.restclient.vps.VpsServiceClient;
import de.mephisto.vpin.restclient.vpx.VpxScriptOptionsServiceClient;
import de.mephisto.vpin.restclient.vpx.VpxServiceClient;
import de.mephisto.vpin.restclient.vpxz.VPXZServiceClient;
import de.mephisto.vpin.restclient.vr.VRServiceClient;
import de.mephisto.vpin.restclient.wovp.WOVPServiceClient;
import org.apache.commons.io.IOUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestTemplate;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.net.URI;

public class VPinStudioClient {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  public final static String API = "api/v1/";

  private final RestClient restClient;

  private final AltSoundServiceClient altSoundServiceClient;
  private final VpmuServiceClient vpmuServiceClient;
  private final AltColorServiceClient altColorServiceClient;
  private final VpAuthenticationServiceClient authenticationServiceClient;
  private final BackupServiceClient backupServiceClient;
  private final VPXZServiceClient vpxzServiceClient;
  private final AlxServiceClient alxServiceClient;
  private final AssetServiceClient assetServiceClient;
  private final CompetitionsServiceClient competitions;
  private final ComponentServiceClient componentServiceClient;
  private final BackglassServiceClient backglassServiceClient;
  private final DiscordServiceClient discordServiceClient;
  private final DMDServiceClient dmdServiceClient;
  private final DMDPositionServiceClient dmdPositionServiceClient;
  private final DOFServiceClient dofServiceClient;
  private final DOFTesterServiceClient dofTesterServiceClient;
  private final DOFLinxServiceClient dofLinxServiceClient;
  private final EmulatorServiceClient emulatorServiceClient;
  private final FuturePinballServiceClient futurePinballServiceClient;
  private final FolderChooserServiceClient folderChooserServiceClient;
  private final GamesServiceClient gamesServiceClient;
  private final GameMediaServiceClient gameMediaServiceClient;
  private final GameStatusServiceClient gameStatusServiceClient;
  private final HighscoreCardsServiceClient highscoreCardsServiceClient;
  private final HighscoreCardTemplatesServiceClient highscoreCardTemplatesServiceClient;
  private final HigscoreBackupServiceClient higscoreBackupServiceClient;
  private final HooksServiceClient hooksServiceClient;
  private final IniServiceClient iniServiceClient;
  private final IScoredServiceClient iScoredServiceClient;
  private final WebhooksServiceClient webhooksServiceClient;
  private final ImageCache imageCache;
  private final JobsServiceClient jobsServiceClient;
  private final VPinMameServiceClient vPinMameServiceClient;
  private final TableAssetSourcesServiceClient tableAssetSourcesServiceClient;
  private final ManiaServiceClient maniaServiceClient;
  private final AchievementsServiceClient achievementsServiceClient;
  private final NVRamsServiceClient nvRamsServiceClient;
  private final NotificationsServiceClient notificationsServiceClient;
  private final PlayersServiceClient playersServiceClient;
  private final FrontendServiceClient frontendServiceClient;
  private final PreferencesServiceClient preferencesServiceClient;
  private final RecorderServiceClient recorderServiceClient;
  private final PupPackServiceClient pupPackServiceClient;
  private final PatcherServiceClient patcherServiceClient;
  private final SystemServiceClient systemServiceClient;
  private final TaggingServiceClient taggingServiceClient;
  private final McpServiceClient mcpServiceClient;
  private final TextEditorServiceClient textEditorServiceClient;
  private final PinVolServiceClient pinVolServiceClient;
  private final ResServiceClient resServiceClient;
  private final PINemHiServiceClient pinemHiServiceClient;
  private final PlaylistsServiceClient playlistsServiceClient;
  private final MediaConversionServiceClient mediaConversionServiceClient;
  private final VpxServiceClient vpxServiceClient;
  private final VpsServiceClient vpsServiceClient;
  private final WOVPServiceClient wovpServiceClient;
  private final VpxScriptOptionsServiceClient vpxScriptOptionsServiceClient;
  private final VRServiceClient vrServiceClient;

    public VPinStudioClient(String host) {
    restClient = RestClient.createInstance(host, SystemUtil.getPort());
    this.preferencesServiceClient = new PreferencesServiceClient(this);

    this.authenticationServiceClient = new VpAuthenticationServiceClient(this);
    this.alxServiceClient = new AlxServiceClient(this);
    this.altColorServiceClient = new AltColorServiceClient(this);
    this.altSoundServiceClient = new AltSoundServiceClient(this);
    this.vpmuServiceClient = new VpmuServiceClient(this);
    this.backupServiceClient = new BackupServiceClient(this);
    this.vpxzServiceClient = new VPXZServiceClient(this);
    this.assetServiceClient = new AssetServiceClient(this);
    this.competitions = new CompetitionsServiceClient(this);
    this.componentServiceClient = new ComponentServiceClient(this);
    this.backglassServiceClient = new BackglassServiceClient(this);
    this.dmdServiceClient = new DMDServiceClient(this);
    this.dmdPositionServiceClient = new DMDPositionServiceClient(this);
    this.dofServiceClient = new DOFServiceClient(this);
    this.dofTesterServiceClient = new DOFTesterServiceClient(this);
    this.dofLinxServiceClient = new DOFLinxServiceClient(this);
    this.discordServiceClient = new DiscordServiceClient(this);
    this.emulatorServiceClient = new EmulatorServiceClient(this);
    this.futurePinballServiceClient = new FuturePinballServiceClient(this);
    this.folderChooserServiceClient = new FolderChooserServiceClient(this);
    this.gamesServiceClient = new GamesServiceClient(this);
    this.gameMediaServiceClient = new GameMediaServiceClient(this);
    this.gameStatusServiceClient = new GameStatusServiceClient(this);
    this.highscoreCardsServiceClient = new HighscoreCardsServiceClient(this);
    this.highscoreCardTemplatesServiceClient = new HighscoreCardTemplatesServiceClient(this);
    this.hooksServiceClient = new HooksServiceClient(this);
    this.imageCache = new ImageCache(this);
    this.iniServiceClient = new IniServiceClient(this);
    this.iScoredServiceClient = new IScoredServiceClient(this);
    this.webhooksServiceClient = new WebhooksServiceClient(this);
    this.jobsServiceClient = new JobsServiceClient(this);
    this.vPinMameServiceClient = new VPinMameServiceClient(this);
    this.maniaServiceClient = new ManiaServiceClient(this);
    this.achievementsServiceClient = new AchievementsServiceClient(this);
    this.tableAssetSourcesServiceClient = new TableAssetSourcesServiceClient(this);
    this.nvRamsServiceClient = new NVRamsServiceClient(this);
    this.notificationsServiceClient = new NotificationsServiceClient(this);
    this.playersServiceClient = new PlayersServiceClient(this);
    this.resServiceClient = new ResServiceClient(this);
    this.recorderServiceClient = new RecorderServiceClient(this);
    this.pupPackServiceClient = new PupPackServiceClient(this);
    this.patcherServiceClient = new PatcherServiceClient(this);
    this.frontendServiceClient = new FrontendServiceClient(this);
    this.systemServiceClient = new SystemServiceClient(this);
    this.textEditorServiceClient = new TextEditorServiceClient(this);
    this.taggingServiceClient = new TaggingServiceClient(this);
    this.mcpServiceClient = new McpServiceClient(this);
    this.vpxServiceClient = new VpxServiceClient(this);
    this.vpsServiceClient = new VpsServiceClient(this);
    this.vpxScriptOptionsServiceClient = new VpxScriptOptionsServiceClient(this);
    this.pinVolServiceClient = new PinVolServiceClient(this);
    this.pinemHiServiceClient = new PINemHiServiceClient(this);
    this.playlistsServiceClient = new PlaylistsServiceClient(this);
    this.higscoreBackupServiceClient = new HigscoreBackupServiceClient(this);
    this.mediaConversionServiceClient = new MediaConversionServiceClient(this);
    this.wovpServiceClient = new WOVPServiceClient(this);
    this.vrServiceClient = new VRServiceClient(this);
  }

  public String getHost() {
    return restClient.getHost();
  }


  public IScoredServiceClient getiScoredService() {
    return iScoredServiceClient;
  }

  public WebhooksServiceClient getWebhooksService() {
    return webhooksServiceClient;
  }

  public VRServiceClient getVRService() {
    return vrServiceClient;
  }

  public WOVPServiceClient getWovpService() {
    return wovpServiceClient;
  }

  public McpServiceClient getMcpService() {
    return mcpServiceClient;
  }

  public TaggingServiceClient getTaggingService() {
    return taggingServiceClient;
  }

  public NotificationsServiceClient getNotificationsService() {
    return notificationsServiceClient;
  }

  public FolderChooserServiceClient getFolderChooserService() {
    return folderChooserServiceClient;
  }

  public TableAssetSourcesServiceClient getAssetSourcesService() {
    return tableAssetSourcesServiceClient;
  }

  public VpAuthenticationServiceClient getAuthenticationService() {
    return authenticationServiceClient;
  }

  public BackupServiceClient getBackupService() {
    return backupServiceClient;
  }

  public VPXZServiceClient getVpxzService() {
    return vpxzServiceClient;
  }

  public FuturePinballServiceClient getFuturePinballService() {
    return futurePinballServiceClient;
  }

  public EmulatorServiceClient getEmulatorService() {
    return emulatorServiceClient;
  }

  public HooksServiceClient getHooksService() {
    return hooksServiceClient;
  }

  public DMDPositionServiceClient getDmdPositionService() {
    return dmdPositionServiceClient;
  }

  public PatcherServiceClient getPatcherService() {
    return patcherServiceClient;
  }

  public RecorderServiceClient getRecorderService() {
    return recorderServiceClient;
  }

  public MediaConversionServiceClient getMediaConversionService() {
    return mediaConversionServiceClient;
  }

  public AchievementsServiceClient getAchievementsService() {
    return achievementsServiceClient;
  }

  public ManiaServiceClient getManiaService() {
    return maniaServiceClient;
  }

  public DOFLinxServiceClient getDofLinxService() {
    return dofLinxServiceClient;
  }

  public IniServiceClient getIniService() {
    return iniServiceClient;
  }

  public ResServiceClient getResService() {
    return resServiceClient;
  }

  public HighscoreCardTemplatesServiceClient getHighscoreCardTemplatesClient() {
    return highscoreCardTemplatesServiceClient;
  }

  public TextEditorServiceClient getTextEditorService() {
    return textEditorServiceClient;
  }

  public GameStatusServiceClient getGameStatusService() {
    return gameStatusServiceClient;
  }

  public void setErrorHandler(VPinStudioClientErrorHandler errorHandler) {
    restClient.setErrorHandler(errorHandler);
  }

  public AlxServiceClient getAlxService() {
    return alxServiceClient;
  }

  public DOFServiceClient getDofService() {
    return dofServiceClient;
  }

  public DOFTesterServiceClient getDofTesterService() {
    return dofTesterServiceClient;
  }

  public ComponentServiceClient getComponentService() {
    return componentServiceClient;
  }

  public DMDServiceClient getDmdService() {
    return dmdServiceClient;
  }

  public NVRamsServiceClient getNvRamsService() {
    return nvRamsServiceClient;
  }

  public VpsServiceClient getVpsService() {
    return vpsServiceClient;
  }

  public HigscoreBackupServiceClient getHigscoreBackupService() {
    return higscoreBackupServiceClient;
  }

  public PlaylistsServiceClient getPlaylistsService() {
    return playlistsServiceClient;
  }

  public PINemHiServiceClient getPINemHiService() {
    return pinemHiServiceClient;
  }

  public PinVolServiceClient getPinVolService() {
    return pinVolServiceClient;
  }

  public AltColorServiceClient getAltColorService() {
    return altColorServiceClient;
  }

  public VPinMameServiceClient getMameService() {
    return vPinMameServiceClient;
  }

  public PupPackServiceClient getPupPackService() {
    return pupPackServiceClient;
  }

  public VpmuServiceClient getVpmuService() {
    return vpmuServiceClient;
  }

  public AltSoundServiceClient getAltSoundService() {
    return altSoundServiceClient;
  }

  public AssetServiceClient getAssetService() {
    return assetServiceClient;
  }

  public CompetitionsServiceClient getCompetitionService() {
    return competitions;
  }

  public BackglassServiceClient getBackglassServiceClient() {
    return backglassServiceClient;
  }

  public DiscordServiceClient getDiscordService() {
    return discordServiceClient;
  }

  public GamesServiceClient getGameService() {
    return gamesServiceClient;
  }

  public GameMediaServiceClient getGameMediaService() {
    return gameMediaServiceClient;
  }

  public HighscoreCardsServiceClient getHighscoreCardsService() {
    return highscoreCardsServiceClient;
  }

  public ImageCache getImageCache() {
    return imageCache;
  }

  public JobsServiceClient getJobsService() {
    return jobsServiceClient;
  }

  public PlayersServiceClient getPlayerService() {
    return playersServiceClient;
  }

  public FrontendServiceClient getFrontendService() {
    return frontendServiceClient;
  }

  public PreferencesServiceClient getPreferenceService() {
    return preferencesServiceClient;
  }

  public SystemServiceClient getSystemService() {
    return systemServiceClient;
  }

  public VpxServiceClient getVpxService() {
    return vpxServiceClient;
  }

  public VpxScriptOptionsServiceClient getScriptOptionsService() {
        return vpxScriptOptionsServiceClient;
    }

  public void clearDiscordCache() {
    restClient.clearCache("discord/");
  }

  /*********************************************************************************************************************
   * Utils
   */
  public InputStream getCachedUrlImage(String url) {
    return getImageCache().getCachedUrlImage(url);
  }

  public CardData getCardData(GameRepresentation game, CardTemplate template) {
    try {
      CardData cardData = highscoreCardsServiceClient.getHighscoreCardData(game, template);
      cardData.setWheel(highscoreCardsServiceClient.getHighscoreImage(game, template, "wheel"));
      cardData.setBackground(highscoreCardsServiceClient.getHighscoreImage(game, template, "background"));

      cardData.setFallbackBackground(highscoreCardsServiceClient.getCardsBackgroundImage(template.getBackground()));
      cardData.setFrame(highscoreCardsServiceClient.getCardsFrameImage(template.getFrame()));

      if (template.isRenderManufacturerLogo()) {
        cardData.setManufacturerLogo(highscoreCardsServiceClient.getHighscoreImage(game, template, "manufacturerLogo"));
      }
      if (template.isRenderOtherMedia() && template.getOtherMediaScreen() != null) {
        cardData.setOtherMedia(highscoreCardsServiceClient.getHighscoreImage(game, template, "otherMedia"));
      }
      return cardData;
    }
    catch (Exception e) {
      LOG.error("Failed to read card data: {}", e.getMessage(), e);
    }
    return null;
  }

  public <T> T getJsonPreference(String key, Class<T> clazz) {
    return this.getPreferenceService().getJsonPreference(key, clazz);
  }

  public ByteArrayInputStream getWheelIcon(int id, boolean skipApng) {
    return getAssetService().getWheelIcon(id, skipApng);
  }

  public InputStream getPersistentCachedUrlImage(String cache, String url) {
    try {
      String asset = url.substring(url.lastIndexOf("/") + 1);
      File folder;

      if (!OSUtil.isMac()) {
        folder = new File("./resources/cache/" + cache + "/");
      }
      else {
        folder = new File(System.getProperty("MAC_WRITE_PATH") + "resources/cache/" + cache + "/");
      }

      if (!folder.exists()) {
        folder.mkdirs();
      }

      File file = new File(folder, asset);
      if (file.exists()) {
        return new FileInputStream(file);
      }

      InputStream in = getImageCache().getCachedUrlImage(url);
      if (in != null) {
        FileOutputStream out = new FileOutputStream(file);
        IOUtils.copy(in, out);
        LOG.info("Persisted for cache '" + cache + "': " + file.getAbsolutePath());
        in.close();
        out.close();
      }

      if (file.exists()) {
        return new FileInputStream(file);
      }
    }
    catch (Exception e) {
      LOG.error("Caching error: " + e.getMessage(), e);
    }
    return null;
  }

  public RestClient getRestClient() {
    return restClient;
  }

  private String latestScreenshot = null;

  public InputStream getScreenshot() {
    try {
      if (latestScreenshot != null) {
        return URI.create(getURL("recorder/screenshot/" + latestScreenshot)).toURL().openStream();
      }
    }
    catch (Exception e) {
      LOG.error("Failed to load screenshot: {}", e.getMessage(), e);
    }
    return null;
  }

  public void clearScreenshot() {
    this.latestScreenshot = null;
  }

  public void takeScreenshot() {
    try {
      final RestTemplate restTemplate = RestClient.createTimeoutBasedTemplate(2000);
      latestScreenshot = restTemplate.getForObject(getRestClient().getBaseUrl() + API + "recorder/screenshot", String.class);
    }
    catch (Exception e) {
      LOG.info("Take screenshot failed for {} ({})", getRestClient().getBaseUrl(), e.getMessage());
    }
  }

  public void takeScoreScreenshot() {
    try {
      final RestTemplate restTemplate = RestClient.createTimeoutBasedTemplate(2000);
      latestScreenshot = restTemplate.getForObject(getRestClient().getBaseUrl() + API + "recorder/scorescreenshot", String.class);
    }
    catch (Exception e) {
      LOG.info("Take score screenshot failed for {} ({})", getRestClient().getBaseUrl(), e.getMessage());
    }
  }

  public void download(@NonNull String url, @NonNull File target) throws Exception {
    RestTemplate template = new RestTemplate();
    LOG.info("HTTP Download " + restClient.getBaseUrl() + VPinStudioClientService.API + url);
    template.execute(restClient.getBaseUrl() + VPinStudioClientService.API + url, HttpMethod.GET, null, clientHttpResponse -> {
      try (FileOutputStream out = new FileOutputStream(target)) {
        StreamUtils.copy(clientHttpResponse.getBody(), out);
        return target;
      }
    });
  }

  public String getURL(String segment) {
    if (!segment.startsWith("http") && !segment.contains(VPinStudioClientService.API)) {
      return restClient.getBaseUrl() + VPinStudioClientService.API + segment;
    }
    return segment;
  }

  public void clearWheelCache() {
    getImageCache().clearWheelCache();
  }

}
