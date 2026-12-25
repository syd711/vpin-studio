package de.mephisto.vpin.server.vps;

import de.mephisto.vpin.connectors.vps.VPS;
import de.mephisto.vpin.connectors.vps.VpsDiffer;
import de.mephisto.vpin.connectors.vps.matcher.ScriptHints;
import de.mephisto.vpin.connectors.vps.matcher.ScriptHintsParser;
import de.mephisto.vpin.connectors.vps.matcher.VpsAutomatcher;
import de.mephisto.vpin.connectors.vps.matcher.VpsMatch;
import de.mephisto.vpin.connectors.vps.model.VPSChanges;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.vps.VpsDownloadProgress;
import de.mephisto.vpin.restclient.vps.VpsSettings;
import de.mephisto.vpin.restclient.vpx.TableInfo;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameDetails;
import de.mephisto.vpin.server.games.GameDetailsRepositoryService;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.util.Version;
import de.mephisto.vpin.server.vpsdb.VpsDbEntry;
import de.mephisto.vpin.server.vpsdb.VpsEntryService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VPXUtil;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

@Service
public class VpsService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private VPXService vpxService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private GameDetailsRepositoryService gameDetailsRepositoryService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private VpsEntryService vpsEntryService;

  /**
   * Internal VPS database
   */
  private VPS vpsDatabase;

  private VpsAutomatcher automatcher = new VpsAutomatcher(null);

  /**
   * Match game and fill associated TableDetail with VPS Database mapping
   *
   * @return non null array of ids if matching was done
   */
  public VpsMatch autoMatch(Game game, boolean overwrite) {
    TableInfo tableInfo = vpxService.getTableInfo(game);
    return autoMatch(vpsDatabase, game, tableInfo, false, overwrite, game.isFxGame());
  }

  /**
   * Match game and return a GameVpsMatch with the VPS Database mapping
   *
   * @return GameVpsMatch of ids
   */
  public VpsMatch autoMatch(VPS vpsDatabase, Game game, @Nullable TableInfo tableInfo, boolean checkall, boolean overwrite, boolean useDisplayName) {
    VpsMatch vpsMatch = new VpsMatch();
    vpsMatch.setGameId(game.getId());
    vpsMatch.setExtTableId(game.getExtTableId());
    vpsMatch.setExtTableVersionId(game.getExtTableVersionId());
    vpsMatch.setVersion(game.getVersion());

    String gameFileName = game.getGameFileName();
    if (useDisplayName) {
      gameFileName = game.getGameDisplayName();
    }
    try {
      gameFileName = FilenameUtils.getBaseName(gameFileName);
    }
    catch (Exception e) {
      //may happen for FX games
      LOG.warn("Failed to determine base name: {}", e.getMessage());
    }

    String[] tableFormats = game.getEmulator().getVpsEmulatorFeatures();
    File gamefile = game.getGameFile();
    long lastmodified = gamefile != null && gamefile.exists() ? gamefile.lastModified() : -1;

    automatcher.autoMatch(vpsMatch, vpsDatabase, tableFormats, gameFileName, game.getRom(),
        tableInfo != null ? tableInfo.getTableName() : null,
        tableInfo != null ? tableInfo.getAuthorName() : null,
        tableInfo != null ? tableInfo.getTableVersion() : null,
        lastmodified, overwrite, isMatchRequired(vpsMatch, overwrite) ? getScriptHints(game) : null);
    return vpsMatch;
  }

  private static boolean isMatchRequired(VpsMatch vpsMatch, boolean overwrite) {
    return overwrite || StringUtils.isEmpty(vpsMatch.getExtTableId()) || StringUtils.isEmpty(vpsMatch.getExtTableVersionId());
  }

  /**
   * The hints are stored by the table scan. For tables scanned by an older version, only the script is read here once,
   * a complete scan would also reset the ROM and all other scanned values.
   */
  @Nullable
  private ScriptHints getScriptHints(@NonNull Game game) {
    File gameFile = game.getGameFile();
    if (!game.isVpxGame() || gameFile == null || !gameFile.exists()) {
      return null;
    }

    try {
      GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(game.getId());
      ScriptHints hints = gameDetails != null ? ScriptHints.parse(gameDetails.getScriptHints()) : null;
      if (hints == null) {
        hints = ScriptHintsParser.parse(VPXUtil.readEffectiveScript(game));
        if (hints != null && gameDetails != null) {
          gameDetails.setScriptHints(hints.serialize());
          gameDetailsRepositoryService.saveAndFlush(gameDetails);
          LOG.info("Stored VPS hints of the script of \"{}\": {}", game.getGameDisplayName(), hints);
        }
      }
      return hints;
    }
    catch (Exception e) {
      LOG.error("Failed to read the VPS hints of \"{}\": {}", game.getGameDisplayName(), e.getMessage(), e);
      return null;
    }
  }

  /**
   * Checks the available table data for updates again the VPS.
   *
   * @param game the game to check
   */
  public void applyVersionInfo(@NonNull Game game) {
    String gameVersion = game.getVersion();
    game.setUpdateAvailable(false);

    if (StringUtils.isEmpty(gameVersion)) {
      return;
    }

    VpsTableVersion tableVersion = getVpsVersion(game);
    if (tableVersion == null) {
      return;
    }

    String vpsVersion = tableVersion.getVersion();
    game.setExtVersion(vpsVersion);

    if (!StringUtils.isEmpty(vpsVersion)) {
      if (gameVersion.equalsIgnoreCase(vpsVersion)) {
        return;
      }

      try {
        Version versionVps = new Version(vpsVersion);
        Version versionTable = new Version(gameVersion);
        boolean updateAvailable = versionVps.compareTo(versionTable) > 0;
        game.setUpdateAvailable(updateAvailable);
        return;
      }
      catch (Exception e) {
        //ignore
      }
    }

    game.setUpdateAvailable(true);
  }

  private VpsTableVersion getVpsVersion(@NonNull Game game) {
    return getVpsVersion(game.getExtTableId(), game.getExtTableVersionId());
  }

  public VpsTableVersion getVpsVersion(@Nullable String vpsTableId, @Nullable String vpsVersionId) {
    if (StringUtils.isEmpty(vpsTableId) || StringUtils.isEmpty(vpsVersionId)) {
      return null;
    }

    VpsTable vpsTable = vpsDatabase.getTableById(vpsTableId);
    if (vpsTable == null) {
      return null;
    }

    // Not needed ?
    //augmentTable(vpsTable);

    VpsTableVersion tableVersion = vpsTable.getTableVersionById(vpsVersionId);
    if (tableVersion == null || StringUtils.isEmpty(tableVersion.getVersion())) {
      return null;
    }

    return tableVersion;
  }

  private void augmentTable(VpsTable vpsTable, VpsDbEntry vpsDbEntry) {
    if (vpsTable != null && vpsDbEntry != null) {
      vpsTable.setComment(vpsDbEntry.getComment());
    }
  }

  public List<VpsTable> getTables() {
    List<VpsDbEntry> entries = vpsEntryService.getAllVpsEntries();
    Map<String, VpsDbEntry> entriesById = entries.stream().collect(Collectors.toMap(v -> v.getVpsTableId(), v -> v));
    vpsDatabase.getTables().forEach(v -> augmentTable(v, entriesById.get(v.getId())));
    return vpsDatabase.getTables();
  }

  /**
   * @return all features that are used by the table versions of the VPS database
   */
  public Set<String> getTableFeatures() {
    return vpsDatabase.getTables().stream()
        .filter(t -> t.getTableFiles() != null)
        .flatMap(t -> t.getTableFiles().stream())
        .filter(v -> v.getFeatures() != null)
        .flatMap(v -> v.getFeatures().stream())
        .filter(f -> !StringUtils.isBlank(f))
        .map(String::trim)
        .collect(Collectors.toSet());
  }

  /**
   * @return false as long as the VPS database has not been downloaded
   */
  public boolean isLoaded() {
    return !vpsDatabase.getTables().isEmpty();
  }

  public VpsTable getTableById(@Nullable String extTableId) {
    if (extTableId == null) {
      return null;
    }
    VpsTable tableById = vpsDatabase.getTableById(extTableId);
    if (tableById != null) {
      VpsDbEntry vpsDbEntry = vpsEntryService.getVpsEntry(tableById.getId());
      augmentTable(tableById, vpsDbEntry);
    }
    return tableById;
  }

  public List<VpsTable> find(String term, String rom) {
    return vpsDatabase.find(term, rom);
  }

  public boolean update(List<Game> games) {
    VpsSettings vpsSettings = preferencesService.getJsonPreference(PreferenceNames.VPS_SETTINGS, VpsSettings.class);
    List<String> denyList = new ArrayList<>();
    if (!StringUtils.isEmpty(vpsSettings.getAuthorDenyList())) {
      String[] split = vpsSettings.getAuthorDenyList().split(",");
      for (String s : split) {
        if (!StringUtils.isEmpty(s)) {
          denyList.add(s.trim());
        }
      }
    }


    List<VpsDiffer> update = vpsDatabase.update(denyList);
    applyVPSDiff(update, games);
    return update.isEmpty();
  }

  public boolean reload() {
    return vpsDatabase.reload();
  }

  public VpsDownloadProgress getDownloadProgress() {
    VpsDownloadProgress progress = new VpsDownloadProgress();
    progress.setActive(vpsDatabase.isDownloading());
    progress.setDone(vpsDatabase.getDownloadedBytes());
    progress.setTotal(vpsDatabase.getTotalBytes());
    return progress;
  }

  public OffsetDateTime getChangeDate() {
    return vpsDatabase.getChangeDate();
  }

  private void applyVPSDiff(List<VpsDiffer> diff, List<Game> games) {
    for (VpsDiffer tableDiff : diff) {
      try {
        List<Game> collect = games.stream().filter(g -> String.valueOf(g.getExtTableId()).equals(tableDiff.getId())).toList();
        for (Game game : collect) {
          GameDetails gameDetails = gameDetailsRepositoryService.findByPupId(game.getId());
          if (gameDetails != null) {
            VPSChanges changes = tableDiff.getTableChanges();
            String json = changes.toJson();
            List<String> changeTypes = changes.getChanges().stream().map(c -> c.getDiffType().name()).collect(Collectors.toList());
            LOG.info("Updating change list for \"{}\" ({} entries): {}", game.getGameDisplayName(), tableDiff.getChanges().getChanges().size(), String.join(", ", changeTypes));
            gameDetails.setUpdates(json);
            gameDetailsRepositoryService.saveAndFlush(gameDetails);
            gameLifecycleService.notifyGameUpdated(game.getId());
          }
        }
      }
      catch (Exception e) {
        LOG.error("Failed to update game details for VPS changes: {}", e.getMessage(), e);
      }
    }
  }


  public VpsTable save(VpsTable vpsTable) {
    vpsEntryService.save(vpsTable);
    return getTableById(vpsTable.getId());
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    try {
      // create and load from file the VPS Database
      this.vpsDatabase = new VPS();
      this.vpsDatabase.reload();
    }
    catch (Exception e) {
      LOG.info("Failed to initialize VPS service: {}", e.getMessage(), e);
    }
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
