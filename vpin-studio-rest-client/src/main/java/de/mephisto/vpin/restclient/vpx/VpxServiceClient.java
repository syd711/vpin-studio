package de.mephisto.vpin.restclient.vpx;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.representations.POVRepresentation;
import de.mephisto.vpin.restclient.util.FileUploadProgressListener;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/*********************************************************************************************************************
 * VPX
 ********************************************************************************************************************/
public class VpxServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public VpxServiceClient(VPinStudioClient client) {
    super(client);
  }


  public UploadDescriptor uploadVbsFile(File file, int gameId, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "vpx/vbs/upload";
      HttpEntity upload = createUpload(file, gameId, null, AssetType.VBS, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("Vbs upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  /**
   * Uploads a Nixie (.nix) or ScoreView (.scv) plugin layout, installed next to the table and named after the table file.
   */
  public UploadDescriptor uploadTableLayoutFile(File file, AssetType assetType, int gameId, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "vpx/layout/upload";
      HttpEntity upload = createUpload(file, gameId, null, assetType, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("Table layout upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  /**
   * Whether VPX 10.9 has to be started once to create its VPinballX.ini, and if this start is running.
   */
  public VpxFirstStart getFirstStart(int emulatorId) {
    return getRestClient().get(API + "vpx/firststart/" + emulatorId, VpxFirstStart.class);
  }

  /**
   * Starts VPX on the cabinet without a table, it creates its VPinballX.ini and shows its setup wizard.
   *
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VpxFirstStart startFirstTime(int emulatorId) {
    try {
      return getRestClient().post(API + "vpx/firststart/" + emulatorId, new HashMap<>(), VpxFirstStart.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * The key that pauses the running table, and if it is paused.
   */
  public VpxPauseKey getPauseKey(int gameId) {
    return getRestClient().get(API + "vpx/pausekey/" + gameId, VpxPauseKey.class);
  }

  /**
   * The VPX emulators whose settings do not work with the pause menu.
   */
  public VpxPauseMenuCheck checkPauseMenu() {
    return getRestClient().get(API + "vpx/pausemenu/check", VpxPauseMenuCheck.class);
  }

  /**
   * Read-only check of the VPinballX.ini and the folders of a VPX emulator, takes a few seconds on big installations.
   */
  public VpxSettingsCheck getSettingsCheck(int emulatorId) {
    return getRestClient().get(API + "vpx/settingscheck/" + emulatorId, VpxSettingsCheck.class);
  }

  /**
   * Searches the games folder of a VPX emulator for damaged tables and leftover files. Nothing is changed.
   */
  public TablesFolderCheck getTablesFolderCheck(int emulatorId) {
    return getRestClient().get(API + "vpx/tablesfolder/" + emulatorId, TablesFolderCheck.class);
  }

  /**
   * The plugins configured in the VPinballX.ini of a VPX emulator (VPX 10.9).
   */
  public VpxPlugins getPlugins(int emulatorId) {
    return getRestClient().get(API + "vpx/plugins/" + emulatorId, VpxPlugins.class);
  }

  /**
   * Enables or disables an installed plugin in the VPinballX.ini of the emulator.
   *
   * @return the new plugin list
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VpxPlugins setPluginEnabled(int emulatorId, String pluginId, boolean enabled) {
    try {
      return getRestClient().post(API + "vpx/plugins/" + emulatorId + "/" + pluginId + "/" + enabled, new HashMap<>(), VpxPlugins.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * The installed and the latest versions of the {@link VpxPlugins#EXTERNAL_BACKGLASS_PLUGINS}, may wait for GitHub.
   */
  public List<BackglassPluginStatus> getBackglassPlugins(int emulatorId) {
    return Arrays.asList(getRestClient().get(API + "vpx/backglassplugins/" + emulatorId, BackglassPluginStatus[].class));
  }

  /**
   * Installs the latest release of the plugin or updates the installed one.
   *
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public BackglassPluginStatus installBackglassPlugin(int emulatorId, String pluginId) {
    return postBackglassPlugin(emulatorId, pluginId, "install");
  }

  /**
   * Deletes the plugin and enables the B2S plugin of VPX again if it was used.
   *
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public BackglassPluginStatus uninstallBackglassPlugin(int emulatorId, String pluginId) {
    return postBackglassPlugin(emulatorId, pluginId, "uninstall");
  }

  private BackglassPluginStatus postBackglassPlugin(int emulatorId, String pluginId, String action) {
    try {
      return getRestClient().post(API + "vpx/backglassplugins/" + emulatorId + "/" + pluginId + "/" + action, new HashMap<>(), BackglassPluginStatus.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Writes the recommended renderer priorities of the display windows whose priorities tie into the VPinballX.ini
   * (VPX 10.9, the ini is backed up before the first change of the Studio).
   *
   * @return the new check
   */
  public VpxSettingsCheck applyRecommendedPriorities(int emulatorId) {
    try {
      return getRestClient().post(API + "vpx/settingscheck/" + emulatorId + "/priorities", new HashMap<>(), VpxSettingsCheck.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Writes the given renderer priorities into the VPinballX.ini (VPX 10.9), all others are left as they are.
   *
   * @param priorities the priorities by renderer id for each display window to change
   * @return the new check
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VpxSettingsCheck savePriorities(int emulatorId, Map<VpxSettingsCheck.DisplayWindow, Map<String, Integer>> priorities) {
    try {
      return getRestClient().post(API + "vpx/settingscheck/" + emulatorId + "/priorities/custom", priorities, VpxSettingsCheck.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Enables or disables a display window for all tables of a VPX 10.9 emulator.
   *
   * @param outputMode 0 = disabled, 1 = floating window, 2 = embedded in the playfield
   * @return the new check
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VpxSettingsCheck setWindowOutput(int emulatorId, VpxSettingsCheck.DisplayWindow window, int outputMode) {
    try {
      return getRestClient().post(API + "vpx/settingscheck/" + emulatorId + "/window/" + window.name() + "/" + outputMode,
          new HashMap<>(), VpxSettingsCheck.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Changes the screen and the display mode of a floating display window for all tables of a VPX 10.9 emulator.
   *
   * @param monitorId      one of {@link VpxSettingsCheck#getMonitors()}
   * @param fullScreenMode 0 = windowed, 1 = borderless fullscreen
   * @return the new check
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VpxSettingsCheck setWindowPlacement(int emulatorId, VpxSettingsCheck.DisplayWindow window, int monitorId, int fullScreenMode) {
    try {
      return getRestClient().post(API + "vpx/settingscheck/" + emulatorId + "/window/" + window.name() + "/placement/" + monitorId + "/" + fullScreenMode,
          new HashMap<>(), VpxSettingsCheck.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * The ScoreView settings and renderer priorities of a VPX 10.9 emulator.
   *
   * @param gameId the table whose ini overrides the ones of the VPinballX.ini, -1 for the settings of all tables
   */
  public VpxSettingsCheck.DisplayCheck getScoreViewCheck(int emulatorId, int gameId) {
    return getRestClient().get(API + "vpx/settingscheck/" + emulatorId + "/scoreview?gameId=" + gameId, VpxSettingsCheck.DisplayCheck.class);
  }

  /**
   * Gives B2S the highest renderer priority on the ScoreView in the VPinballX.ini (VPX 10.9), so the DMD images of the
   * backglasses are shown there.
   *
   * @param gameId if the ini of this table sets the priorities, they are changed there instead, -1 for all tables
   * @return false if B2S has been the first one already
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public boolean prioritizeB2SOnScoreView(int emulatorId, int gameId) {
    try {
      return Boolean.TRUE.equals(getRestClient().post(API + "vpx/settingscheck/" + emulatorId + "/b2sscoreview?gameId=" + gameId, new HashMap<>(), Boolean.class));
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Writes the recommended value of a finding into the VPinballX.ini of the emulator.
   *
   * @return false if the emulator does not have the finding (anymore)
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public boolean fixSetting(int emulatorId, VpxSettingsCheck.Code code) {
    try {
      return Boolean.TRUE.equals(getRestClient().post(API + "vpx/settingscheck/" + emulatorId + "/fix/" + code.name(), new HashMap<>(), Boolean.class));
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Sets the fallback folder of a plugin in the VPinballX.ini of the emulator.
   *
   * @param folder a folder of the server
   * @return the new check
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VpxSettingsCheck setPluginFolder(int emulatorId, VpxSettingsCheck.FolderKind kind, String folder) {
    try {
      return getRestClient().post(API + "vpx/settingscheck/" + emulatorId + "/folder/" + kind.name(), Map.of("folder", folder), VpxSettingsCheck.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * The score displays the Nixie plugin of VPX 10.9 draws.
   *
   * @param gameId the table, -1 for the settings of all tables only
   */
  public NixieSettings getNixieSettings(int emulatorId, int gameId) {
    return getRestClient().get(API + "vpx/nixie/" + emulatorId + "?gameId=" + gameId, NixieSettings.class);
  }

  /**
   * @param gameId the table, -1 for all tables of the emulator
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public NixieSettings saveNixieLayout(int emulatorId, int gameId, NixieLayout layout) {
    try {
      return getRestClient().post(API + "vpx/nixie/" + emulatorId + "?gameId=" + gameId, layout, NixieSettings.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Writes the .nix file of the table with a single display.
   *
   * @throws IllegalStateException with the message of the server
   */
  public NixieSettings saveNixieTableLayout(int emulatorId, int gameId, NixieTableLayout layout) {
    try {
      return getRestClient().post(API + "vpx/nixie/" + emulatorId + "/tablelayout/" + gameId, layout, NixieSettings.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * @return the background image of the .nix file of the table, null if it can't be loaded
   */
  public byte[] getNixieBackgroundImage(int emulatorId, int gameId) {
    return getRestClient().readBinary(API + "vpx/nixie/" + emulatorId + "/tablelayout/" + gameId + "/image");
  }

  /**
   * @return true if the DMD image of the backglass hides the .nix layout of the table on the ScoreView
   */
  public boolean isNixieLayoutHidden(int gameId) {
    return Boolean.TRUE.equals(getRestClient().get(API + "vpx/nixie/" + gameId + "/hidden", Boolean.class));
  }

  /**
   * Lets the Nixie plugin draw the ScoreView of this table only, in the ini of the table.
   *
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public boolean prioritizeNixie(int gameId) {
    try {
      return Boolean.TRUE.equals(getRestClient().post(API + "vpx/nixie/" + gameId + "/prioritize", new HashMap<>(), Boolean.class));
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * Removes the customized layouts, see {@link #saveNixieLayout(int, int, NixieLayout)}.
   */
  public NixieSettings resetNixieLayout(int emulatorId, int gameId) {
    try {
      return getRestClient().post(API + "vpx/nixie/" + emulatorId + "/reset?gameId=" + gameId, new HashMap<>(), NixieSettings.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * The windows that can show a DMD (VPX 10.9).
   *
   * @param gameId the table, -1 for the settings of all tables only
   */
  public DmdWindows getDmdWindows(int emulatorId, int gameId) {
    return getRestClient().get(API + "vpx/dmdwindows/" + emulatorId + "?gameId=" + gameId, DmdWindows.class);
  }

  /**
   * @param value see {@link DmdWindows.Target}
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public DmdWindows updateDmdWindow(int emulatorId, int gameId, DmdWindows.Target target, int value) {
    try {
      return getRestClient().post(API + "vpx/dmdwindows/" + emulatorId + "/" + target.name() + "/" + value + "?gameId=" + gameId,
          new HashMap<>(), DmdWindows.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * The plugin settings for all tables of a VPX 10.9 emulator.
   */
  public VpxPluginSettings getPluginSettings(int emulatorId) {
    try {
      return getRestClient().get(API + "vpx/pluginsettings/" + emulatorId, VpxPluginSettings.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  /**
   * @param value see {@link VpxPluginSettings.Setting}
   * @throws IllegalStateException with the message of the server, e.g. because VPX is running
   */
  public VpxPluginSettings updatePluginSetting(int emulatorId, VpxPluginSettings.Setting setting, int value) {
    try {
      return getRestClient().post(API + "vpx/pluginsettings/" + emulatorId + "/" + setting.name() + "/" + value, new HashMap<>(), VpxPluginSettings.class);
    }
    catch (RestClientResponseException e) {
      throw toException(e);
    }
  }

  public POVRepresentation getPOV(int gameId) {
    Map<String, Object> povData = getRestClient().get(API + "vpx/pov/" + gameId, Map.class);
    return new POVRepresentation(povData);
  }

  public boolean setPOVPreference(int gameId, POVRepresentation pov, String property, Object value) {
    try {
      if (pov == null) {
        return true;
      }
      Object existingValue = pov.getValue(property);
      if (!existingValue.equals(value)) {
        Map<String, Object> values = new HashMap<>();
        values.put("property", property);
        values.put("value", value);
        LOG.info("Update POV property " + property + " to " + value);
        pov.getValues().put(property, value);
        return getRestClient().put(API + "vpx/pov/" + gameId, values);
      }
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to set preferences: " + e.getMessage(), e);
    }
    return false;
  }

  public int setNvOffset(int gameId, int offset) throws Exception {
    try {
      Map<String, Object> values = new HashMap<>();
      values.put("nvOffset", offset);
      LOG.info("Update nvoffset to " + offset);
      return getRestClient().put(API + "vpx/nvoffset/" + gameId, values, Integer.class);
    }
    catch (Exception e) {
      LOG.error("Failed to set nvoffset: " + e.getMessage(), e);
      throw e;
    }
  }


  public POVRepresentation createPOV(int gameId) throws Exception {
    try {
      return getRestClient().post(API + "vpx/pov/" + gameId, new HashMap<>(), POVRepresentation.class);
    }
    catch (Exception e) {
      LOG.error("Failed to create POV representation: " + e.getMessage(), e);
      throw e;
    }
  }

  public boolean deletePOV(int gameId) {
    return getRestClient().delete(API + "vpx/pov/" + gameId);
  }

  public String getTableSource(GameRepresentation game) {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "vpx/sources/" + game.getId(), String.class);
  }

  public String getVpxFile() {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "vpx/vpinballx", String.class);
  }

  public TableInfo getTableInfo(GameRepresentation game) {
    return getRestClient().get(API + "vpx/tableinfo/" + game.getId(), TableInfo.class);
  }

  public String getCheckSum(GameRepresentation game) {
    final RestTemplate restTemplate = new RestTemplate();
    return restTemplate.getForObject(getRestClient().getBaseUrl() + API + "vpx/checksum/" + game.getId(), String.class);
  }

  public void saveTableSource(GameRepresentation game, String sources) {
    try {
      Map<String, Object> data = new HashMap<>();
      data.put("source", Base64.getEncoder().encodeToString(sources.getBytes()));
      getRestClient().put(API + "vpx/sources/" + game.getId(), data);
    }
    catch (Exception e) {
      LOG.error("Failed to save script data: " + e.getMessage(), e);
    }
  }

  public File getTableScript(GameRepresentation game) {
    final RestTemplate restTemplate = new RestTemplate();
    String src = restTemplate.getForObject(getRestClient().getBaseUrl() + API + "vpx/script/" + game.getId(), String.class);
    if (!StringUtils.isEmpty(src)) {
      try {
        File tmp = File.createTempFile(game.getGameDisplayName() + "-script-src", ".txt");
        tmp.deleteOnExit();

        Path path = Paths.get(tmp.toURI());
        byte[] strToBytes = src.getBytes();
        Files.write(path, strToBytes);

        return tmp;
      }
      catch (IOException e) {
        LOG.error("Failed to create temp file for script: " + e.getMessage(), e);
      }
    }
    return null;
  }

  public UploadDescriptor uploadMusic(File file, int emulatorId, int gameId, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "vpx/music/upload/" + emulatorId;
      HttpEntity upload = createUpload(file, gameId, null, AssetType.MUSIC, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("Music upload failed: " + e.getMessage(), e);
      throw e;
    }
  }

  public UploadDescriptor uploadPov(File file, int gameId, FileUploadProgressListener listener) throws Exception {
    try {
      String url = getRestClient().getBaseUrl() + API + "vpx/pov/upload";
      HttpEntity upload = createUpload(file, gameId, null, AssetType.POV, listener);
      ResponseEntity<UploadDescriptor> exchange = createUploadTemplate().exchange(url, HttpMethod.POST, upload, UploadDescriptor.class);
      finalizeUpload(upload);
      return exchange.getBody();
    }
    catch (Exception e) {
      LOG.error("POV upload failed: " + e.getMessage(), e);
      throw e;
    }
  }
}
