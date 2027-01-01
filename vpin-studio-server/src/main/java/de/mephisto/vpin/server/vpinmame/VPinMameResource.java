package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.vpinmame.PinMamePluginInfo;
import de.mephisto.vpin.restclient.vpinmame.RomRepairResult;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameValidationService;
import de.mephisto.vpin.server.games.UniversalUploadService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

@RestController
@RequestMapping(API_SEGMENT + "mame")
public class VPinMameResource {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private GameService gameService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private UniversalUploadService universalUploadService;

  @Autowired
  private GameCachingService gameCachingService;

  @Autowired
  private GameValidationService gameValidationService;

  @Autowired
  private VPinMameRomAliasService vPinMameRomAliasService;

  @Autowired
  private RomSetService romSetService;

  @Autowired
  private FolderLookupService folderLookupService;

  @GetMapping("/dmddevice.ini") 
  public File getDmdDeviceIni(@RequestParam(value = "emulatorId", defaultValue = "0") int emulatorId) {
    return dmdDeviceIniService.getDmdDeviceIniFile(emulatorId);
  }

  @GetMapping("/setup")
  public Boolean runSetupFile() {
    return vPinMameService.runSetupExe();
  }

  @GetMapping("/flexsetup")
  public Boolean runFlexSetupFile() {
    return vPinMameService.runFlexSetupExe();
  }

  @GetMapping("/options/{rom}")
  public VPinMameOptions getOptions(@PathVariable("rom") String rom) {
    return vPinMameService.getOptions(rom);
  }

  @PostMapping("/options")
  public VPinMameOptions saveOptions(@RequestBody VPinMameOptions options) {
    VPinMameOptions updatedOptions = vPinMameService.saveOptions(options);
    List<GameEmulator> vpxGameEmulators = emulatorService.getVpxGameEmulators();
    for (GameEmulator vpxGameEmulator : vpxGameEmulators) {
      gameCachingService.invalidateByRom(vpxGameEmulator.getId(), options.getRom());
    }
    return updatedOptions;
  }

  @DeleteMapping("/options/{rom}")
  public Boolean deleteOptions(@PathVariable("rom") String rom) {
    return vPinMameService.deleteOptions(rom);
  }

  @GetMapping("/plugin/{gameId}")
  public PinMamePluginInfo getPluginInfo(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    PinMamePluginInfo info = new PinMamePluginInfo();
    info.setPluginUsed(gameValidationService.isVpx109PinMamePluginUsed(game));
    if (info.isPluginUsed()) {
      File aliasFile = vPinMameRomAliasService.getPluginAliasFile(game);
      info.setAliasFile(aliasFile != null ? aliasFile.getAbsolutePath() : null);
    }
    if (!StringUtils.isEmpty(game.getRom()) && game.getEmulator() != null) {
      File romFile = vPinMameService.getRomFile(game);
      info.setRomFileExists(romFile != null && romFile.exists());
      // the highscore type of a table that has not been played yet may be unknown
      info.setRomRequired(game.isRomRequired() || (game.getHighscoreType() == null && RomSets.get(game.getRom()) != null));
      info.setRomFile((romFile != null ? romFile : new File(folderLookupService.getRomFolder(game), game.getRom() + ".zip")).getAbsolutePath());
    }
    return info;
  }

  /**
   * The names of the other tables that use the same ROM file. Tables with the same ROM name may have their own copy.
   */
  @GetMapping("/rom/usages/{gameId}")
  public List<String> getRomUsages(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    File romFile = game.getEmulator() != null ? vPinMameService.getRomFile(game) : null;
    if (romFile == null) {
      return List.of();
    }
    List<String> result = new ArrayList<>(getOtherTables(game, game.getRom(), g -> romFile.equals(vPinMameService.getRomFile(g))));
    // VPMU plays some ROMs from the file of another one
    String file = FilenameUtils.getBaseName(romFile.getName());
    VpmuRomSets.getAll().stream().filter(set -> set.romFileName().equalsIgnoreCase(file) && !set.name().equalsIgnoreCase(game.getRom()))
        .forEach(set -> result.addAll(getOtherTables(game, set.name(), g -> romFile.equals(vPinMameService.getRomFile(g)))));
    return result;
  }

  @DeleteMapping("/rom/{gameId}")
  public Boolean deleteRom(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    String rom = game.getRom();
    if (StringUtils.isEmpty(rom) || game.getEmulator() == null) {
      throw new ResponseStatusException(NOT_FOUND, "Table " + gameId + " has no ROM");
    }
    File romFile = vPinMameService.getRomFile(game);
    if (!vPinMameService.deleteRom(game)) {
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to delete " + romFile);
    }
    LOG.info("Deleted ROM file {} of \"{}\"", romFile, game.getGameDisplayName());
    invalidateByRom(rom);
    return true;
  }

  /**
   * The names of the other tables that use the same ROM alias.
   */
  @GetMapping("/alias/usages/{gameId}")
  public List<String> getAliasUsages(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    String alias = game.getRomAlias();
    return getOtherTables(game, alias, g -> alias.equalsIgnoreCase(g.getRomAlias()));
  }

  @DeleteMapping("/alias/{gameId}")
  public Boolean deleteAlias(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    String rom = game.getRom();
    String alias = game.getRomAlias();
    if (StringUtils.isBlank(alias) || game.getEmulator() == null) {
      throw new ResponseStatusException(NOT_FOUND, "Table " + gameId + " has no ROM alias");
    }
    boolean deleted = vPinMameRomAliasService.deleteAlias(game.getEmulator(), game.getGameFolder(), alias);
    // also after a failure, the alias may have been removed from one of the files
    invalidateByRom(alias);
    invalidateByRom(rom);
    if (!deleted) {
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to remove the alias " + alias);
    }
    return true;
  }

  private List<String> getOtherTables(Game game, @Nullable String rom, Predicate<Game> filter) {
    List<String> result = new ArrayList<>();
    if (!StringUtils.isBlank(rom)) {
      for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
        gameCachingService.getGamesByRom(emulator.getId(), rom).stream()
            .filter(g -> g.getId() != game.getId() && filter.test(g))
            .map(Game::getGameDisplayName)
            .forEach(result::add);
      }
    }
    return result;
  }

  private void invalidateByRom(String rom) {
    for (GameEmulator emulator : emulatorService.getVpxGameEmulators()) {
      gameCachingService.invalidateByRom(emulator.getId(), rom);
    }
  }

  /**
   * Searches the missing files of the ROM of the table in all ROM folders and copies them.
   */
  @PostMapping("/rom/repair/{gameId}")
  public RomRepairResult repairRom(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    if (game.getRom() == null || game.getEmulator() == null) {
      throw new ResponseStatusException(NOT_FOUND, "Table " + gameId + " has no ROM");
    }
    try {
      RomRepairResult result = romSetService.repair(game, gameService.getKnownGames(-1));
      if (RomRepairResult.Status.REPAIRED.equals(result.getStatus())) {
        for (GameEmulator vpxGameEmulator : emulatorService.getVpxGameEmulators()) {
          gameCachingService.invalidateByRom(vpxGameEmulator.getId(), game.getRom());
        }
      }
      return result;
    }
    catch (IOException e) {
      LOG.error("Failed to repair ROM \"{}\": {}", game.getRom(), e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, "Failed to copy the ROM files: " + e.getMessage());
    }
  }

  @DeleteMapping("/soundmode/{gameId}")
  public Boolean resetSoundMode(@PathVariable("gameId") int gameId) {
    Game game = getGame(gameId);
    // same order as the PinSound validation
    String rom = vPinMameService.resetPinSoundMode(game.getRomAlias(), game.getRom(), game.getScannedRom());
    if (rom == null) {
      return false;
    }
    for (GameEmulator vpxGameEmulator : emulatorService.getVpxGameEmulators()) {
      gameCachingService.invalidateByRom(vpxGameEmulator.getId(), rom);
    }
    return true;
  }

  private Game getGame(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(NOT_FOUND, "No table found for id " + gameId);
    }
    return game;
  }

  @GetMapping("/clearcache")
  public boolean clearCache() {
    return gameService.clearMameCaches();
  }

  @GetMapping("/clearcachefor/{rom}")
  public boolean clearCacheFor(@PathVariable("rom") String rom) {
    return gameService.clearMameCacheFor(rom) && gameService.clearAliasCache();
  }


  @PostMapping("/upload/rom/{emuId}")
  public UploadDescriptor uploadRom(@PathVariable("emuId") int emuId,
                                    @RequestParam(value = "objectId", required = false, defaultValue = "-1") int gameId,
                                    @RequestParam(value = "file", required = false) MultipartFile file) {
    UploadDescriptor descriptor = universalUploadService.create(file);
    descriptor.setEmulatorId(emuId);
    descriptor.setGameId(gameId);

    try {
      descriptor.upload();
      universalUploadService.importArchiveBasedAssets(descriptor, null, AssetType.ROM);
      return descriptor;
    }
    catch (Exception e) {
      LOG.error("{} upload failed: {}", AssetType.ROM.name(), e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, AssetType.ROM + " upload failed: " + e.getMessage());
    } finally {
      descriptor.finalizeUpload();
    }
  }


  @PostMapping("/upload/cfg/{emuId}")
  public UploadDescriptor uploadCfg(@PathVariable("emuId") int emuId,
                                    @RequestParam(value = "objectId", required = false, defaultValue = "-1") int gameId,
                                    @RequestParam(value = "file", required = false) MultipartFile file) {
    UploadDescriptor descriptor = universalUploadService.create(file);
    descriptor.setEmulatorId(emuId);
    descriptor.setGameId(gameId);

    try {
      descriptor.upload();
      universalUploadService.importArchiveBasedAssets(descriptor, null, AssetType.CFG);
      return descriptor;
    }
    catch (Exception e) {
      LOG.error("{} upload failed: {}", AssetType.CFG.name(), e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, AssetType.CFG + " upload failed: " + e.getMessage());
    } finally {
      descriptor.finalizeUpload();
    }
  }


  @PostMapping("/upload/nvram/{emuId}")
  public UploadDescriptor uploadNvRam(@PathVariable("emuId") int emuId,
                                    @RequestParam(value = "objectId", required = false, defaultValue = "-1") int gameId,
                                    @RequestParam(value = "file", required = false) MultipartFile file) {
    UploadDescriptor descriptor = universalUploadService.create(file);
    descriptor.setEmulatorId(emuId);
    descriptor.setGameId(gameId);

    try {
      descriptor.upload();
      universalUploadService.importArchiveBasedAssets(descriptor, null, AssetType.NV);
      return descriptor;
    }
    catch (Exception e) {
      LOG.error("{} upload failed: {}", AssetType.NV.name(), e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, AssetType.NV + " upload failed: " + e.getMessage());
    } finally {
      descriptor.finalizeUpload();
    }
  }
}
