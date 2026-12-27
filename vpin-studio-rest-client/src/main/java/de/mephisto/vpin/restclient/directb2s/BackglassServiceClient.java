package de.mephisto.vpin.restclient.directb2s;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.util.FileUploadProgressListener;
import de.mephisto.vpin.restclient.util.ReturnMessage;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientResponseException;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/*********************************************************************************************************************
 * DirectB2S
 ********************************************************************************************************************/
public class BackglassServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public BackglassServiceClient(VPinStudioClient client) {
    super(client);
  }

  public ByteArrayInputStream getDefaultPicture(GameRepresentation game) {
    byte[] bytes = getRestClient().readBinary(API + "assets/defaultbackground/" + game.getId());
    if (bytes == null) {
      LOG.error("Failed to read image, using empty bytes.");
      bytes = new byte[]{};
    }
    return new ByteArrayInputStream(bytes);
  }

  public String getDefaultPictureUrl(@NonNull GameRepresentation game) {
    return getRestClient().getBaseUrl() + API + "assets/defaultbackground/" + game.getId();
  }

  public int getGameId(int emulatorId, String fileName) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    return getRestClient().post(API + "directb2s/gameId", params, Integer.class);
  }

  public DirectB2SData getDirectB2SData(int gameId) {
    return getRestClient().get(API + "directb2s/" + gameId, DirectB2SData.class);
  }

  public DirectB2SData getDirectB2SData(int emulatorId, String fileName) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    return getRestClient().post(API + "directb2s/get", params, DirectB2SData.class);
  }

  public DirectB2SDetail getDirectB2SDetail(int emulatorId, String fileName, int gameId) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    params.put("gameId", gameId);
    return getRestClient().post(API + "directb2s/detail", params, DirectB2SDetail.class);
  }

  public DirectB2S getDirectB2S(int gameId) {
    return getRestClient().get(API + "directb2s/" + gameId + "/versions", DirectB2S.class);
  }

  public List<DirectB2S> getBackglasses() {
    return Arrays.asList(getRestClient().get(API + "directb2s", DirectB2S[].class));
  }

  public DirectB2S reloadDirectB2S(int emulatorId, String fileName) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    return getRestClient().post(API + "directb2s/versions", params, DirectB2S.class);
  }

  public boolean clearCache() {
    return getRestClient().get(API + "directb2s/clearcache", Boolean.class);
  }

  //--------------------------------
  // DOWNLOAD IMAGES

  public String getDirectB2sBackgroundUrl(int gameId) {
    return getRestClient().getBaseUrl() + API + "directb2s/background/" + gameId;
  }

  public String getDirectB2sBackgroundUrl(int emulatorId, String filename) {
    return getRestClient().getBaseUrl() + API + "directb2s/background/" + emulatorId + "/"
        + URLEncoder.encode(URLEncoder.encode(filename, StandardCharsets.UTF_8), StandardCharsets.UTF_8);
  }

  public InputStream getDirectB2sBackground(DirectB2SData directB2S) throws IOException {
    String url = getDirectB2sBackgroundUrl(directB2S.getEmulatorId(), directB2S.getFilename());
    return URI.create(url).toURL().openStream();
  }

  public String getDirectB2sDmdUrl(int gameId) {
    return getRestClient().getBaseUrl() + API + "directb2s/dmdimage/" + gameId;
  }

  public String getDirectB2sDmdUrl(int emulatorId, String filename) {
    return getRestClient().getBaseUrl() + API + "directb2s/dmdimage/" + emulatorId + "/"
        + URLEncoder.encode(URLEncoder.encode(filename, StandardCharsets.UTF_8), StandardCharsets.UTF_8);
  }

  public InputStream getDirectB2sDmd(DirectB2SData directB2S) throws IOException {
    String url = getDirectB2sDmdUrl(directB2S.getEmulatorId(), directB2S.getFilename());
    return URI.create(url).toURL().openStream();
  }

  public String getDirectB2sPreviewBackgroundUrl(int emulatorId, String filename, boolean includeFrame) {
    String url = getRestClient().getBaseUrl() + API + "directb2s/previewBackground/" + emulatorId + "/"
        + URLEncoder.encode(URLEncoder.encode(filename, StandardCharsets.UTF_8), StandardCharsets.UTF_8) + ".png"
        + (includeFrame ? "?includeFrame=true" : "");
    LOG.info("Directb2s GET: {}", url);
    return url;
  }

  public InputStream getDirectB2sPreviewBackground(DirectB2SData directB2S, boolean includeFrame) throws IOException {
    String url = getDirectB2sPreviewBackgroundUrl(directB2S.getEmulatorId(), directB2S.getFilename(), includeFrame);
    return URI.create(url).toURL().openStream();
  }


  //--------------------------------
  // BACKGLASS OPERATIONS

  public boolean deleteBackglass(int emulatorId, String fileName) throws Exception {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    return getRestClient().post(API + "directb2s/delete", params, Boolean.class);
  }

  public DirectB2S renameBackglass(int emulatorId, String fileName, String newName) {
    Map<String, Object> params = new HashMap<>();
    params.put("newName", newName);
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    try {
      return getRestClient().put(API + "directb2s", params, DirectB2S.class);
    }
    catch (Exception e) {
      throw new RuntimeException(e.getMessage());
    }
  }

  public DirectB2S setBackglassAsDefault(int emulatorId, String fileName) {
    Map<String, Object> params = new HashMap<>();
    params.put("setVersionAsDefault", fileName);
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    try {
      return getRestClient().put(API + "directb2s", params, DirectB2S.class);
    }
    catch (Exception e) {
      throw new RuntimeException(e.getMessage());
    }
  }

  public DirectB2S disableBackglass(int emulatorId, String fileName) {
    Map<String, Object> params = new HashMap<>();
    params.put("disable", true);
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    try {
      return getRestClient().put(API + "directb2s", params, DirectB2S.class);
    }
    catch (Exception e) {
      throw new RuntimeException(e.getMessage());
    }
  }

  public DirectB2S deleteBackglassVersion(int emulatorId, String fileName) {
    Map<String, Object> params = new HashMap<>();
    params.put("deleteVersion", true);
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    try {
      return getRestClient().put(API + "directb2s", params, DirectB2S.class);
    }
    catch (Exception e) {
      throw new RuntimeException(e.getMessage());
    }
  }

  public GameRepresentation saveGame(GameRepresentation game) throws Exception {
    try {
      return getRestClient().post(API + "games/save", game, GameRepresentation.class);
    }
    catch (Exception e) {
      LOG.error("Failed to save game: {}", e.getMessage(), e);
      throw e;
    }
  }

  public File getBackglassServerFolder() {
    DirectB2ServerSettings serverSettings = getServerSettings();
    return serverSettings.getBackglassServerFolder() != null ?
        new File(serverSettings.getBackglassServerFolder()) : null;
  }

  //--------------------------------
  // MANAGE SETTINGS

  public DirectB2ServerSettings getServerSettings() {
    return getRestClient().get(API + "directb2s/serversettings", DirectB2ServerSettings.class);
  }

  public DirectB2STableSettings getTableSettings(int gameId) {
    return getRestClient().get(API + "directb2s/tablesettings/" + gameId, DirectB2STableSettings.class);
  }

  public TableBackglassPlugin getBackglassPlugin(int gameId) {
    return getRestClient().get(API + "directb2s/backglassplugin/" + gameId, TableBackglassPlugin.class);
  }

  /**
   * @param pluginId the backglass plugin the table uses, null for the one of the VPinballX.ini
   */
  public TableBackglassPlugin setBackglassPlugin(int gameId, @Nullable String pluginId) {
    TableBackglassPlugin plugin = new TableBackglassPlugin();
    plugin.setGameId(gameId);
    plugin.setSelectedPlugin(pluginId);
    try {
      return getRestClient().post(API + "directb2s/backglassplugin/" + gameId, plugin, TableBackglassPlugin.class);
    }
    catch (RestClientResponseException e) {
      LOG.error("Failed to set the backglass plugin: {}", e.getMessage(), e);
      throw toException(e);
    }
  }

  public DirectB2ServerSettings saveServerSettings(DirectB2ServerSettings settings) throws Exception {
    try {
      return getRestClient().post(API + "directb2s/serversettings", settings, DirectB2ServerSettings.class);
    }
    catch (RestClientResponseException e) {
      LOG.error("Failed to save b2s server settings: {}", e.getMessage(), e);
      throw toException(e);
    }
    catch (Exception e) {
      LOG.error("Failed to save b2s server settings: {}", e.getMessage(), e);
      throw e;
    }
  }

  public DirectB2STableSettings saveTableSettings(int gameId, DirectB2STableSettings settings) {
    try {
      return getRestClient().post(API + "directb2s/tablesettings/" + gameId, settings, DirectB2STableSettings.class);
    }
    catch (RestClientResponseException e) {
      LOG.error("Failed to save b2s table settings: {}", e.getMessage(), e);
      throw toException(e);
    }
    catch (Exception e) {
      LOG.error("Failed to save b2s table settings: {}", e.getMessage(), e);
      throw e;
    }
  }

  //--------------------------------

  public UploadDescriptor uploadDirectB2SFile(File file, int gameId, boolean append, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "directb2s/upload";
      UploadType uploadType = append ? UploadType.uploadAndAppend : UploadType.uploadAndImport;
      HttpEntity<MultiValueMap<String, Object>> upload = createUpload(file, gameId, uploadType, AssetType.DIRECTB2S, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("Directb2s upload failed: {}", e.getMessage(), e);
      throw e;
    }
  }

  //--------------------------------
  // DMD Image management

  public boolean uploadDMDImage(int emulatorId, String fileName, File file) {
    return uploadFile(emulatorId, fileName, "directb2s/uploadDmdImage", file, Boolean.class);
  }

  public boolean removeDMDImage(int emulatorId, String fileName) throws Exception {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    return getRestClient().post(API + "directb2s/removeDmdImage", params, Boolean.class);
  }

  /**
   * Uses a media asset of the table as DMD image of the backglass, a frame is grabbed from videos
   */
  public boolean useMediaAsDMDImage(int emulatorId, String fileName, int gameId, VPinScreen screen, String mediaName) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    params.put("gameId", gameId);
    params.put("screen", screen.name());
    params.put("mediaName", mediaName);
    return Boolean.TRUE.equals(getRestClient().post(API + "directb2s/useMediaAsDmdImage", params, Boolean.class));
  }

  /**
   * VPX 10.9: places the DMD on the DMD image of the backglass for the B2S plugin, the original file is kept as backup.
   * Tables whose ScoreView is or should be drawn by the Nixie plugin are skipped.
   */
  public ScoreViewDmdResult placeScoreViewDmd(int emulatorId, String fileName) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    return getRestClient().post(API + "directb2s/placeScoreViewDmd", params, ScoreViewDmdResult.class);
  }

  /**
   * @return true if the DMDs of the table are drawn by the plugins of VPX 10.9, so their position is part of the backglass
   */
  public boolean isPluginDmd(int gameId) {
    return Boolean.TRUE.equals(getRestClient().get(API + "directb2s/dmdlayout/" + gameId + "/plugin", Boolean.class));
  }

  /**
   * VPX 10.9: the DMDs the B2S plugin draws on the active backglass of the table
   */
  public B2SDmdLayout getDmdLayout(int gameId) {
    return getRestClient().get(API + "directb2s/dmdlayout/" + gameId, B2SDmdLayout.class);
  }

  /**
   * @param aspectRatio the aspect ratio (width / height) of the DMD
   * @return the DMD area found on the image, null if none was found
   */
  @Nullable
  public B2SDmdDisplay detectDmdArea(int gameId, boolean scoreView, double aspectRatio) {
    return getRestClient().get(API + "directb2s/dmdlayout/" + gameId + "/detect?scoreView=" + scoreView + "&aspectRatio=" + aspectRatio,
        B2SDmdDisplay.class);
  }

  /**
   * @return the layout as it has been written
   */
  public B2SDmdLayout saveDmdLayout(B2SDmdLayout layout) {
    return getRestClient().post(API + "directb2s/dmdlayout/save", layout, B2SDmdLayout.class);
  }

  //--------------------------------
  // screen res management

  public DirectB2sScreenRes getGlobalScreenRes() {
    return getRestClient().get(API + "directb2s/screenRes", DirectB2sScreenRes.class);
  }

  public DirectB2sScreenRes getScreenRes(int emulatorId, String fileName, boolean tableOnly) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    return getRestClient().post(API + "directb2s/screenRes" + (tableOnly ? "?tableOnly=true" : ""),
        params, DirectB2sScreenRes.class);
  }

  public InputStream getScreenResFrame(DirectB2sScreenRes screenres) throws IOException {
    String url = getRestClient().getBaseUrl() + API + "directb2s/frame/" + screenres.getEmulatorId() + "/"
        + URLEncoder.encode(URLEncoder.encode(screenres.getBackgroundFilePath(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    try {
      return URI.create(url).toURL().openStream();
    }
    catch (FileNotFoundException e) {
      LOG.info("No .res file found for {}", screenres.getB2SFileName());
    }
    return null;
  }

  public InputStream generateFrame(int emulatorId, String b2sFileName, DirectB2SFrameType frameType) {
    String url = getRestClient().getBaseUrl() + API + "directb2s/frame/" + emulatorId
        + "/" + URLEncoder.encode(URLEncoder.encode(b2sFileName, StandardCharsets.UTF_8), StandardCharsets.UTF_8)
        + "/" + frameType.name();
    try {
      return URI.create(url).toURL().openStream();
    }
    catch (Exception e) {
      LOG.info("cannot get generated frame file for {}, emulator {}", b2sFileName, emulatorId);
    }
    return null;
  }


  public ReturnMessage saveScreenRes(DirectB2sScreenRes screenres) {
    return getRestClient().post(API + "directb2s/screenRes/save", screenres, ReturnMessage.class);
  }

  /**
   * @param fileName the backglass, null to only check the emulator
   * @return true if the B2S plugin of VPX 10.9 shows the backglass, it does not read .res files
   */
  public boolean isScreenResIgnored(int emulatorId, @Nullable String fileName) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("fileName", fileName);
    return Boolean.TRUE.equals(getRestClient().post(API + "directb2s/screenRes/ignored", params, Boolean.class));
  }

  /**
   * @return true if the B2S plugin of VPX 10.9 shows the backglass of the table, it does not read .res files
   */
  public boolean isScreenResIgnored(int gameId) {
    return Boolean.TRUE.equals(getRestClient().get(API + "directb2s/screenRes/ignored/" + gameId, Boolean.class));
  }

  /**
   * Scales all table .res files of the emulator to the given resolution.
   *
   * @return the number of affected files
   */
  public int bulkResizeScreenRes(int emulatorId, ScreenResTarget target, int width, int height, boolean dryRun) {
    Map<String, Object> params = new HashMap<>();
    params.put("emulatorId", emulatorId);
    params.put("target", target.name());
    params.put("width", width);
    params.put("height", height);
    params.put("dryRun", dryRun);
    Integer result = getRestClient().post(API + "directb2s/screenRes/bulkResize", params, Integer.class);
    return result != null ? result : 0;
  }

  public String uploadScreenResFrame(int emulatorId, String filename, File file) {
    return uploadFile(emulatorId, filename,
        "directb2s/screenRes/uploadFrame", file, String.class);
  }

  public boolean removeScreenResFrame(int emulatorId, String filename) throws IOException {
    Map<String, Object> map = new HashMap<>();
    map.put("emuid", emulatorId);
    map.put("filename", filename);
    return getRestClient().delete(API + "directb2s/screenRes/removeFrame", map);
  }

  //--------------------------------
  // common methods

  private <T> T uploadFile(int emulatorId, String fileName, String suburl, File file, Class<T> responseType) {
    try {
      LinkedMultiValueMap<String, Object> map = new LinkedMultiValueMap<>();
      map.add("emulatorId", emulatorId);
      map.add("fileName", fileName);
      String url = getRestClient().getBaseUrl() + API + suburl;
      HttpEntity<MultiValueMap<String, Object>> upload = createUpload(map, file, -1, null, AssetType.DIRECTB2S, null);

      //new RestTemplate().exchange(url, HttpMethod.POST, upload, Boolean.class);
      ResponseEntity<T> ret = createUploadTemplate().exchange(url, HttpMethod.POST, upload, responseType);
      finalizeUpload(upload);
      return ret.getBody();
    }
    catch (Exception e) {
      LOG.error("Upload failed: {}", e.getMessage(), e);
      throw e;
    }
  }
}
