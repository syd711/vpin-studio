package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.commons.POV;
import de.mephisto.vpin.connectors.vps.model.VpsDiffTypes;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.vpx.BackglassPluginStatus;
import de.mephisto.vpin.restclient.vpx.DmdWindows;
import de.mephisto.vpin.restclient.vpx.NixieLayout;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.restclient.vpx.NixieTableLayout;
import de.mephisto.vpin.restclient.vpx.TableInfo;
import de.mephisto.vpin.restclient.vpx.VpxFirstStart;
import de.mephisto.vpin.restclient.vpx.VpxPauseKey;
import de.mephisto.vpin.restclient.vpx.TablesFolderCheck;
import de.mephisto.vpin.restclient.vpx.VpxPauseMenuCheck;
import de.mephisto.vpin.restclient.vpx.VpxPluginSettings;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.pinvol.PinVolService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameStatusService;
import de.mephisto.vpin.server.games.UniversalUploadService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.resources.ResourceLoader;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static de.mephisto.vpin.server.util.RequestUtil.CONTENT_LENGTH;
import static de.mephisto.vpin.server.util.RequestUtil.CONTENT_TYPE;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@RequestMapping(API_SEGMENT + "vpx")
public class VPXResource {
  private final static Logger LOG = LoggerFactory.getLogger(VPXResource.class);

  @Autowired
  private VPXService vpxService;

  @Autowired
  private GameService gameService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private UniversalUploadService universalUploadService;

  @Autowired
  private GameCachingService gameCachingService;

  @Autowired
  private VpxSettingsCheckService vpxSettingsCheckService;

  @Autowired
  private TablesFolderCheckService tablesFolderCheckService;

  @Autowired
  private VpxPluginsService vpxPluginsService;

  @Autowired
  private BackglassPluginInstaller backglassPluginInstaller;

  @Autowired
  private PinVolService pinVolService;

  @Autowired
  private VpxPluginSettingsService vpxPluginSettingsService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private NixieLayoutService nixieLayoutService;

  @Autowired
  private de.mephisto.vpin.server.directb2s.BackglassService backglassService;

  @Autowired
  private DmdWindowsService dmdWindowsService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private VpxInputService vpxInputService;

  @Autowired
  private GameStatusService gameStatusService;

  @Autowired
  private VpxFirstStartService vpxFirstStartService;

  /**
   * Whether VPX 10.9 has to be started once to create its VPinballX.ini, and if this start is running.
   */
  @GetMapping("/firststart/{emulatorId}")
  public VpxFirstStart getFirstStart(@PathVariable("emulatorId") int emulatorId) {
    return vpxFirstStartService.getStatus(getVpxEmulator(emulatorId));
  }

  /**
   * Starts VPX without a table, it creates its VPinballX.ini and shows its setup wizard.
   */
  @PostMapping("/firststart/{emulatorId}")
  public VpxFirstStart firstStart(@PathVariable("emulatorId") int emulatorId) {
    try {
      return vpxFirstStartService.start(getVpxEmulator(emulatorId));
    }
    catch (RuntimeException e) {
      throw settingsError(e);
    }
  }

  /**
   * The key that pauses the running table, and if it is paused.
   */
  @GetMapping("/pausekey/{gameId}")
  public VpxPauseKey getPauseKey(@PathVariable("gameId") int gameId) {
    return vpxInputService.getPauseKey(gameService.getGame(gameId), gameStatusService.getStatus().getStarted());
  }

  /**
   * The VPX emulators whose settings do not work with the pause menu.
   */
  @GetMapping("/pausemenu/check")
  public VpxPauseMenuCheck checkPauseMenu() {
    return vpxInputService.checkPauseMenu(emulatorService.getVpxGameEmulators().stream().filter(GameEmulator::isEnabled).toList());
  }

  @GetMapping("/script/{id}")
  public String script(@PathVariable("id") int id) {
    return vpxService.getScript(gameService.getGame(id));
  }

  @GetMapping("/vpinballx")
  public String getVPinballX() {
    File vpxFile = vpxService.getVPXFile();
    if (vpxFile.exists()) {
      return vpxFile.getAbsolutePath();
    }
    return null;
  }

  /**
   * Read-only check of the VPinballX.ini and the folders of a VPX emulator (#1135).
   */
  @GetMapping("/settingscheck/{emulatorId}")
  public VpxSettingsCheck settingsCheck(@PathVariable("emulatorId") int emulatorId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null || !emulator.isVpxEmulator()) {
      throw new ResponseStatusException(NOT_FOUND, "No VPX emulator with id " + emulatorId);
    }
    return vpxSettingsCheckService.check(emulator, gameService.getKnownGames(emulatorId));
  }

  /**
   * Read-only check of the games folder of a VPX emulator: damaged tables and leftover folders and files.
   */
  @GetMapping("/tablesfolder/{emulatorId}")
  public TablesFolderCheck tablesFolderCheck(@PathVariable("emulatorId") int emulatorId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null || !emulator.isVpxEmulator() || emulator.getGamesFolder() == null) {
      throw new ResponseStatusException(NOT_FOUND, "No VPX emulator with id " + emulatorId);
    }
    return tablesFolderCheckService.check(emulator.getGamesFolder(), gameService.getKnownGames(emulatorId));
  }

  /**
   * The plugins configured in the VPinballX.ini of a VPX emulator (VPX 10.9).
   */
  @GetMapping("/plugins/{emulatorId}")
  public VpxPlugins plugins(@PathVariable("emulatorId") int emulatorId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null || !emulator.isVpxEmulator()) {
      throw new ResponseStatusException(NOT_FOUND, "No VPX emulator with id " + emulatorId);
    }
    try {
      return vpxPluginsService.getPlugins(emulator);
    }
    catch (IOException e) {
      LOG.error("Failed to read the plugins of \"{}\": {}", emulator.getName(), e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to read the VPinballX.ini: " + e.getMessage(), e);
    }
  }

  /**
   * Enables or disables a plugin in the VPinballX.ini and returns the new plugin list.
   */
  @PostMapping("/plugins/{emulatorId}/{pluginId}/{enabled}")
  public VpxPlugins setPluginEnabled(@PathVariable("emulatorId") int emulatorId, @PathVariable("pluginId") String pluginId,
                                     @PathVariable("enabled") boolean enabled) {
    try {
      vpxPluginsService.setPluginEnabled(getVpxEmulator(emulatorId), pluginId, enabled);
      if (!enabled) {
        keepPinVolLinkDisabled(pluginId);
      }
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
    return plugins(emulatorId);
  }

  /**
   * PinVol (Ltek) would enable and install its plugin again with its next start.
   */
  private void keepPinVolLinkDisabled(String pluginId) {
    if (VpxPlugins.PINVOL_LINK.equalsIgnoreCase(pluginId)) {
      pinVolService.disablePluginRepair(true);
    }
  }

  /**
   * The installed and the latest versions of the plugins that are not part of VPX (B2S Pro, B2SLegacy, PinVolLink).
   */
  @GetMapping("/backglassplugins/{emulatorId}")
  public List<BackglassPluginStatus> getBackglassPlugins(@PathVariable("emulatorId") int emulatorId) {
    return backglassPluginInstaller.getStatus(getVpxEmulator(emulatorId));
  }

  /**
   * Installs the latest release of the plugin or updates the installed one.
   */
  @PostMapping("/backglassplugins/{emulatorId}/{pluginId}/install")
  public BackglassPluginStatus installBackglassPlugin(@PathVariable("emulatorId") int emulatorId, @PathVariable("pluginId") String pluginId) {
    GameEmulator emulator = getVpxEmulator(emulatorId);
    try {
      backglassPluginInstaller.install(emulator, pluginId);
      return backglassPluginInstaller.getStatus(emulator, pluginId);
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
  }

  @PostMapping("/backglassplugins/{emulatorId}/{pluginId}/uninstall")
  public BackglassPluginStatus uninstallBackglassPlugin(@PathVariable("emulatorId") int emulatorId, @PathVariable("pluginId") String pluginId) {
    GameEmulator emulator = getVpxEmulator(emulatorId);
    try {
      backglassPluginInstaller.uninstall(emulator, pluginId);
      keepPinVolLinkDisabled(pluginId);
      return backglassPluginInstaller.getStatus(emulator, pluginId);
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
  }

  /**
   * Writes the recommended renderer priorities of the display windows whose priorities tie into the VPinballX.ini
   * (VPX 10.9) and returns the new check.
   */
  @PostMapping("/settingscheck/{emulatorId}/priorities")
  public VpxSettingsCheck applyRecommendedPriorities(@PathVariable("emulatorId") int emulatorId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null || !emulator.isVpxEmulator()) {
      throw new ResponseStatusException(NOT_FOUND, "No VPX emulator with id " + emulatorId);
    }
    try {
      vpxSettingsCheckService.applyRecommendedPriorities(emulator);
    }
    catch (Exception e) {
      throw settingsError(e);
    }
    return vpxSettingsCheckService.check(emulator, gameService.getKnownGames(emulatorId));
  }

  /**
   * Writes the given renderer priorities (by display window and renderer id) into the VPinballX.ini (VPX 10.9) and
   * returns the new check.
   */
  @PostMapping("/settingscheck/{emulatorId}/priorities/custom")
  public VpxSettingsCheck savePriorities(@PathVariable("emulatorId") int emulatorId,
                                         @RequestBody Map<VpxSettingsCheck.DisplayWindow, Map<String, Integer>> priorities) {
    GameEmulator emulator = getVpxEmulator(emulatorId);
    try {
      vpxSettingsCheckService.savePriorities(emulator, priorities);
    }
    catch (Exception e) {
      throw settingsError(e);
    }
    return vpxSettingsCheckService.check(emulator, gameService.getKnownGames(emulatorId));
  }

  /**
   * Enables or disables a display window (VPX 10.9) for all tables and returns the new check, see
   * {@link VpxSettingsCheckService#setWindowOutput}.
   */
  @PostMapping("/settingscheck/{emulatorId}/window/{window}/{outputMode}")
  public VpxSettingsCheck setWindowOutput(@PathVariable("emulatorId") int emulatorId, @PathVariable("window") VpxSettingsCheck.DisplayWindow window,
                                          @PathVariable("outputMode") int outputMode) {
    GameEmulator emulator = getVpxEmulator(emulatorId);
    try {
      vpxSettingsCheckService.setWindowOutput(emulator, window, outputMode);
    }
    catch (Exception e) {
      throw settingsError(e);
    }
    return vpxSettingsCheckService.check(emulator, gameService.getKnownGames(emulatorId));
  }

  /**
   * Changes the screen and the display mode (windowed, borderless fullscreen) of a floating display window (VPX 10.9) for
   * all tables and returns the new check, see {@link VpxSettingsCheckService#setWindowPlacement}.
   */
  @PostMapping("/settingscheck/{emulatorId}/window/{window}/placement/{monitorId}/{fullScreenMode}")
  public VpxSettingsCheck setWindowPlacement(@PathVariable("emulatorId") int emulatorId, @PathVariable("window") VpxSettingsCheck.DisplayWindow window,
                                             @PathVariable("monitorId") int monitorId, @PathVariable("fullScreenMode") int fullScreenMode) {
    GameEmulator emulator = getVpxEmulator(emulatorId);
    try {
      vpxSettingsCheckService.setWindowPlacement(emulator, window, monitorId, fullScreenMode);
    }
    catch (Exception e) {
      throw settingsError(e);
    }
    return vpxSettingsCheckService.check(emulator, gameService.getKnownGames(emulatorId));
  }

  /**
   * The ScoreView part of the settings check only, without checking the folders and tables. With a gameId, the
   * settings in the ini of the table are used too.
   */
  @GetMapping("/settingscheck/{emulatorId}/scoreview")
  public VpxSettingsCheck.DisplayCheck getScoreViewCheck(@PathVariable("emulatorId") int emulatorId,
                                                         @RequestParam(value = "gameId", defaultValue = "-1") int gameId) {
    GameEmulator emulator = getVpxEmulator(emulatorId);
    Game game = getEmulatorGame(emulatorId, gameId);
    if (game == null) {
      return vpxSettingsCheckService.checkScoreView(emulator);
    }
    try {
      VpxSettingsCheck.DisplayCheck check = VpxSettingsCheckService.checkScoreView(vpxSettingsService.getCachedIniValues(emulator), emulator, game);
      check.setTablePriorities(nixieLayoutService.isTableRendererSet(emulator, game));
      return check;
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
  }

  /**
   * Gives B2S the highest renderer priority on the ScoreView, see
   * {@link VpxSettingsCheckService#prioritizeB2SOnScoreView}. If a gameId is given and the ini of this table sets the
   * priorities, they are changed there, for this table only.
   */
  @PostMapping("/settingscheck/{emulatorId}/b2sscoreview")
  public boolean prioritizeB2SOnScoreView(@PathVariable("emulatorId") int emulatorId,
                                          @RequestParam(value = "gameId", defaultValue = "-1") int gameId) {
    GameEmulator emulator = getVpxEmulator(emulatorId);
    Game game = getEmulatorGame(emulatorId, gameId);
    try {
      if (game != null && nixieLayoutService.isTableRendererSet(emulator, game)) {
        return nixieLayoutService.prioritizeB2S(emulator, game);
      }
      return vpxSettingsCheckService.prioritizeB2SOnScoreView(emulator);
    }
    catch (Exception e) {
      throw settingsError(e);
    }
  }

  /**
   * Fixes a finding of the settings check in the VPinballX.ini, see {@link VpxSettingsCheckService#fix}.
   */
  @PostMapping("/settingscheck/{emulatorId}/fix/{code}")
  public boolean fixSetting(@PathVariable("emulatorId") int emulatorId, @PathVariable("code") VpxSettingsCheck.Code code) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null || !emulator.isVpxEmulator()) {
      throw new ResponseStatusException(NOT_FOUND, "No VPX emulator with id " + emulatorId);
    }
    if (SystemService.isVPXRunning()) {
      throw new ResponseStatusException(CONFLICT, "VPX is running and overwrites the VPinballX.ini when it exits. Close it first.");
    }
    try {
      return vpxSettingsCheckService.fix(emulator, code);
    }
    catch (Exception e) {
      LOG.error("Failed to fix {} of \"{}\": {}", code, emulator.getName(), e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage(), e);
    }
  }

  /**
   * Sets the fallback folder of a plugin in the VPinballX.ini and returns the new check, see
   * {@link VpxSettingsCheckService#setPluginFolder}.
   */
  @PostMapping("/settingscheck/{emulatorId}/folder/{kind}")
  public VpxSettingsCheck setPluginFolder(@PathVariable("emulatorId") int emulatorId, @PathVariable("kind") VpxSettingsCheck.FolderKind kind,
                                          @RequestBody Map<String, String> values) {
    GameEmulator emulator = getVpxEmulator(emulatorId);
    try {
      vpxSettingsCheckService.setPluginFolder(emulator, kind, values.get("folder"));
    }
    catch (Exception e) {
      throw settingsError(e);
    }
    return vpxSettingsCheckService.check(emulator, gameService.getKnownGames(emulatorId));
  }

  /**
   * The score displays of the Nixie plugin (VPX 10.9), for all tables of the emulator and the given table (optional).
   */
  @GetMapping("/nixie/{emulatorId}")
  public NixieSettings getNixieSettings(@PathVariable("emulatorId") int emulatorId, @RequestParam(value = "gameId", defaultValue = "-1") int gameId) {
    try {
      return nixieLayoutService.getSettings(getVpxEmulator(emulatorId), getEmulatorGame(emulatorId, gameId));
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
  }

  /**
   * Saves the score displays for the given table, or for all tables of the emulator without a gameId.
   */
  @PostMapping("/nixie/{emulatorId}")
  public NixieSettings saveNixieLayout(@PathVariable("emulatorId") int emulatorId, @RequestParam(value = "gameId", defaultValue = "-1") int gameId,
                                       @RequestBody NixieLayout layout) {
    try {
      nixieLayoutService.save(getVpxEmulator(emulatorId), getEmulatorGame(emulatorId, gameId), layout);
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
    return getNixieSettings(emulatorId, gameId);
  }

  /**
   * Writes the .nix file of the table with a single display, see {@link NixieLayoutService#saveTableLayout}.
   */
  @PostMapping("/nixie/{emulatorId}/tablelayout/{gameId}")
  public NixieSettings saveNixieTableLayout(@PathVariable("emulatorId") int emulatorId, @PathVariable("gameId") int gameId, @RequestBody NixieTableLayout layout) {
    try {
      nixieLayoutService.saveTableLayout(getVpxEmulator(emulatorId), requireEmulatorGame(emulatorId, gameId), layout);
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
    return getNixieSettings(emulatorId, gameId);
  }

  /**
   * The background image of the .nix file of the table, see {@link NixieLayoutService#getBackgroundImage}.
   */
  @GetMapping("/nixie/{emulatorId}/tablelayout/{gameId}/image")
  public ResponseEntity<Resource> getNixieBackgroundImage(@PathVariable("emulatorId") int emulatorId, @PathVariable("gameId") int gameId) {
    try {
      File image = nixieLayoutService.getBackgroundImage(requireEmulatorGame(emulatorId, gameId));
      if (image == null) {
        return ResponseEntity.notFound().build();
      }
      return ResponseEntity.ok()
          .contentType(MediaType.APPLICATION_OCTET_STREAM)
          .cacheControl(CacheControl.noStore())
          .body(new FileSystemResource(image));
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
  }

  /**
   * @return true if the DMD image of the backglass hides the .nix layout of the table on the ScoreView
   */
  @GetMapping("/nixie/{gameId}/hidden")
  public boolean isNixieLayoutHidden(@PathVariable("gameId") int gameId) {
    Game game = gameService.getGame(gameId);
    return game != null && game.isVpxGame() && backglassService.isNixieLayoutHidden(game);
  }

  /**
   * Lets the Nixie plugin draw the ScoreView of this table, in the ini of the table.
   */
  @PostMapping("/nixie/{gameId}/prioritize")
  public boolean prioritizeNixie(@PathVariable("gameId") int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null || game.getGameFile() == null) {
      throw new ResponseStatusException(NOT_FOUND, "No table with id " + gameId);
    }
    try {
      return nixieLayoutService.prioritizeNixie(getVpxEmulator(game.getEmulatorId()), game);
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
  }

  @PostMapping("/nixie/{emulatorId}/reset")
  public NixieSettings resetNixieLayout(@PathVariable("emulatorId") int emulatorId, @RequestParam(value = "gameId", defaultValue = "-1") int gameId) {
    try {
      nixieLayoutService.reset(getVpxEmulator(emulatorId), getEmulatorGame(emulatorId, gameId));
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
    return getNixieSettings(emulatorId, gameId);
  }

  /**
   * The windows that can show a DMD (VPX 10.9), for all tables of the emulator and the given table (optional).
   */
  @GetMapping("/dmdwindows/{emulatorId}")
  public DmdWindows getDmdWindows(@PathVariable("emulatorId") int emulatorId, @RequestParam(value = "gameId", defaultValue = "-1") int gameId) {
    try {
      return dmdWindowsService.getDmdWindows(getVpxEmulator(emulatorId), getEmulatorGame(emulatorId, gameId));
    }
    catch (RuntimeException e) {
      throw settingsError(e);
    }
  }

  @PostMapping("/dmdwindows/{emulatorId}/{target}/{value}")
  public DmdWindows updateDmdWindow(@PathVariable("emulatorId") int emulatorId, @PathVariable("target") DmdWindows.Target target,
                                    @PathVariable("value") int value, @RequestParam(value = "gameId", defaultValue = "-1") int gameId) {
    try {
      Game game = getEmulatorGame(emulatorId, gameId);
      dmdWindowsService.update(getVpxEmulator(emulatorId), game, target, value);
      if (target == DmdWindows.Target.VPinMame && game != null && game.getRom() != null) {
        // the registry settings are shared by all tables with this ROM
        for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
          gameCachingService.invalidateByRom(emulator.getId(), game.getRom());
        }
      }
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
    return getDmdWindows(emulatorId, gameId);
  }

  /**
   * The plugin settings for all tables of a VPX 10.9 emulator.
   */
  @GetMapping("/pluginsettings/{emulatorId}")
  public VpxPluginSettings getPluginSettings(@PathVariable("emulatorId") int emulatorId) {
    try {
      return vpxPluginSettingsService.getSettings(getVpxEmulator(emulatorId));
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
  }

  @PostMapping("/pluginsettings/{emulatorId}/{setting}/{value}")
  public VpxPluginSettings updatePluginSetting(@PathVariable("emulatorId") int emulatorId, @PathVariable("setting") VpxPluginSettings.Setting setting,
                                               @PathVariable("value") int value) {
    try {
      return vpxPluginSettingsService.update(getVpxEmulator(emulatorId), setting, value);
    }
    catch (IOException | RuntimeException e) {
      throw settingsError(e);
    }
  }

  private GameEmulator getVpxEmulator(int emulatorId) {
    GameEmulator emulator = emulatorService.getGameEmulator(emulatorId);
    if (emulator == null || !emulator.isVpxEmulator()) {
      throw new ResponseStatusException(NOT_FOUND, "No VPX emulator with id " + emulatorId);
    }
    return emulator;
  }

  /** never falls back to "all tables" if a table was requested */
  private Game getEmulatorGame(int emulatorId, int gameId) {
    if (gameId <= 0) {
      return null;
    }
    Game game = gameService.getGame(gameId);
    if (game == null || game.getEmulatorId() != emulatorId || game.getGameFile() == null) {
      throw new ResponseStatusException(NOT_FOUND, "No table with id " + gameId);
    }
    return game;
  }

  @NonNull
  private Game requireEmulatorGame(int emulatorId, int gameId) {
    Game game = getEmulatorGame(emulatorId, gameId);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No table with id " + gameId);
    }
    return game;
  }

  private static ResponseStatusException settingsError(Exception e) {
    if (e instanceof ResponseStatusException status) {
      return status;
    }
    LOG.error("VPX settings failed: {}", e.getMessage(), e);
    return new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage(), e);
  }

  @GetMapping("/checksum/{id}")
  public String checksum(@PathVariable("id") int id) {
    return vpxService.getChecksum(gameService.getGame(id));
  }

  @GetMapping("/tableinfo/{id}")
  public TableInfo tableInfo(@PathVariable("id") int id) {
    return vpxService.getTableInfo(gameService.getGame(id));
  }

  @GetMapping("/sources/{id}")
  public String sources(@PathVariable("id") int id) {
    return vpxService.getSources(gameService.getGame(id));
  }

  @PutMapping("/sources/{id}")
  public boolean saveSources(@PathVariable("id") int id, @RequestBody Map<String, Object> values) {
    String source = (String) values.get("source");
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    return vpxService.importVBS(gameService.getGame(id), source, serverSettings.isKeepVbsFiles());
  }

  @PutMapping("/nvoffset/{gameId}")
  public int setNvOffset(@PathVariable("gameId") int gameId, @RequestBody Map<String, Object> values) throws Exception {
    int nvOffset = (Integer) values.get("nvOffset");
    Game game = gameService.getGame(gameId);
    ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
    boolean replaced = vpxService.setNvOffset(game, nvOffset, serverSettings.isKeepVbsFiles());
    if (replaced) {
      gameCachingService.scanGame(game.getId(), true);
      gameCachingService.invalidate(game.getId());
      return gameCachingService.getGame(game.getId()).getNvOffset();
    }
    return -1;
  }


  @GetMapping("/screenshot/{id}")
  public ResponseEntity<Resource> handleRequestWithName(@PathVariable("id") int id) throws IOException {
    try {
      Game game = gameService.getGame(id);
      if (game != null) {
        File file = game.getGameFile();
        byte[] bytes = VPXUtil.readScreenshot(file);
        if (bytes == null || bytes.length == 0) {
          InputStream in = ResourceLoader.class.getResourceAsStream("empty-preview.png");
          bytes = IOUtils.toByteArray(in);
        }

        ByteArrayResource bytesResource = new ByteArrayResource(bytes);
        HttpHeaders responseHeaders = new HttpHeaders();
        responseHeaders.set(CONTENT_LENGTH, String.valueOf(bytes.length));
        responseHeaders.set(CONTENT_TYPE, "image/png");
        responseHeaders.set("Access-Control-Allow-Origin", "*");
        responseHeaders.set("Access-Control-Expose-Headers", "origin, range");
        responseHeaders.set("Cache-Control", "public, max-age=3600");
        return ResponseEntity.ok().headers(responseHeaders).body(bytesResource);
      }
      return ResponseEntity.notFound().build();
    }
    catch (Exception e) {
      LOG.error("Screenshot extraction failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Screenshot extraction failed: " + e.getMessage());
    }
  }

  @GetMapping("/pov/{id}")
  public POV getPov(@PathVariable("id") int id) {
    return vpxService.getPOV(gameService.getGame(id));
  }

  @PutMapping("/pov/{id}")
  public boolean put(@PathVariable("id") int id, @RequestBody Map<String, Object> values) {
    return vpxService.savePOVPreference(gameService.getGame(id), values);
  }

  @PostMapping("/pov/{id}")
  public POV create(@PathVariable("id") int id, @RequestBody Map<String, Object> values) {
    return vpxService.create(gameService.getGame(id));
  }

  @DeleteMapping("/pov/{id}")
  public boolean delete(@PathVariable("id") int id) {
    return vpxService.delete(gameService.getGame(id));
  }

  @PostMapping("/music/upload/{emulatorId}")
  public UploadDescriptor uploadMusic(@RequestParam(value = "file", required = false) MultipartFile file,
                                      @RequestParam("objectId") Integer gameId,
                                      @PathVariable("emulatorId") Integer emulatorId) {
    UploadDescriptor descriptor = universalUploadService.create(file);
    descriptor.setEmulatorId(emulatorId);
    descriptor.setGameId(gameId);
    try {
      descriptor.upload();
      universalUploadService.importArchiveBasedAssets(descriptor, null, AssetType.MUSIC);
      return descriptor;
    }
    catch (Exception e) {
      LOG.error("POV upload failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Music upload failed: " + e.getMessage());
    }
    finally {
      descriptor.finalizeUpload();
    }
  }

  @PostMapping("/pov/upload")
  public UploadDescriptor povUpload(@RequestParam(value = "file", required = false) MultipartFile file,
                                    @RequestParam("objectId") Integer gameId) {
    UploadDescriptor descriptor = universalUploadService.create(file, gameId);
    try {
      descriptor.upload();
      universalUploadService.importFileBasedAssets(descriptor, AssetType.POV);
      if (descriptor.getError() == null) {
        gameService.resetUpdate(gameId, VpsDiffTypes.pov);
      }
      return descriptor;
    }
    catch (Exception e) {
      LOG.error("POV upload failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "POV upload failed: " + e.getMessage());
    }
    finally {
      descriptor.finalizeUpload();
    }
  }

  @PostMapping("/vbs/upload")
  public UploadDescriptor vbsUpload(@RequestParam(value = "file", required = false) MultipartFile file,
                                    @RequestParam("objectId") Integer gameId) {
    UploadDescriptor descriptor = universalUploadService.create(file, gameId);
    try {
      descriptor.upload();
      universalUploadService.importFileBasedAssets(descriptor, AssetType.VBS);
      return descriptor;
    }
    catch (Exception e) {
      LOG.error("vbs upload failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "vbs upload failed: " + e.getMessage());
    }
    finally {
      descriptor.finalizeUpload();
    }
  }

  /**
   * Nixie (.nix) or ScoreView (.scv) plugin layout of VPX 10.8.1+, installed next to the table and named after the table
   * file. The file itself or an archive containing it.
   */
  @PostMapping("/layout/upload")
  public UploadDescriptor tableLayoutUpload(@RequestParam(value = "file", required = false) MultipartFile file,
                                            @RequestParam("objectId") Integer gameId,
                                            @RequestParam(value = "assetType", required = false) String assetTypeName) {
    UploadDescriptor descriptor = universalUploadService.create(file, gameId);
    try {
      descriptor.upload();
      AssetType assetType = assetTypeName != null ? AssetType.fromExtension(null, assetTypeName)
          : AssetType.fromExtension(null, FilenameUtils.getExtension(descriptor.getOriginalUploadFileName()));
      if (!AssetType.NIX.equals(assetType) && !AssetType.SCV.equals(assetType)) {
        throw new IllegalArgumentException("Not a .nix or .scv upload: " + descriptor.getOriginalUploadFileName());
      }
      universalUploadService.importFileBasedAssets(descriptor, assetType);
      return descriptor;
    }
    catch (Exception e) {
      LOG.error("Table layout upload failed: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Table layout upload failed: " + e.getMessage());
    }
    finally {
      descriptor.finalizeUpload();
    }
  }
}
