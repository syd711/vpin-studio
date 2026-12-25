package de.mephisto.vpin.server.wovp;

import de.mephisto.vpin.connectors.wovp.patcher.WovpPatchStatus;
import de.mephisto.vpin.connectors.wovp.patcher.WovpTablePatcher;
import de.mephisto.vpin.restclient.wovp.WovpPatchResult;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.vpx.VPXUtil;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Applies the WoVP telemetry patch to VPX tables, the Java port of the "WoVP Challenges Patcher".
 * <p>
 * The table is extracted with vpxtool into a temporary folder, patched by {@link WovpTablePatcher},
 * assembled again and finally copied over the original table file.
 * The same vpxtool is used for extracting and assembling, since the extracted formats differ between versions.
 */
@Service
public class WovpPatchService {
  private final static Logger LOG = LoggerFactory.getLogger(WovpPatchService.class);

  private static final String TABLE_NAME = "table";

  @Autowired
  private GameService gameService;

  /**
   * @param backup creates a "&lt;table&gt;.vpx.bak" copy of the original table first. An existing backup is never overwritten.
   */
  @NonNull
  public WovpPatchResult patch(int gameId, boolean backup) {
    return run(gameId, backup, true);
  }

  @NonNull
  public WovpPatchResult unpatch(int gameId, boolean backup) {
    return run(gameId, backup, false);
  }

  /**
   * Removes the WoVP telemetry from a table whose challenge has finished.
   * The "&lt;table&gt;.vpx.bak" created when the table was patched is deleted once the telemetry has been removed.
   */
  @NonNull
  public WovpPatchResult removeTelemetry(int gameId) {
    WovpPatchResult result = run(gameId, false, false);
    if (result.getStatus() == WovpPatchStatus.UNPATCHED) {
      Game game = gameService.getGame(gameId);
      if (game != null) {
        deleteBackup(getBackupFile(game.getGameFile()));
        File scriptFile = getScriptOverride(game);
        if (scriptFile != null) {
          deleteBackup(getScriptBackupFile(scriptFile));
        }
      }
    }
    return result;
  }

  private static void deleteBackup(@NonNull File backupFile) {
    if (backupFile.exists()) {
      if (FileUtils.deleteQuietly(backupFile)) {
        LOG.info("Deleted WoVP backup {}", backupFile.getAbsolutePath());
      }
      else {
        LOG.warn("Failed to delete WoVP backup {}", backupFile.getAbsolutePath());
      }
    }
  }

  /**
   * @return the .vbs file VPX loads instead of the script of the table, null if there is none.
   */
  @Nullable
  public static File getScriptOverride(@NonNull Game game) {
    File file = game.getEffectiveVBSFile();
    return file != null && file.isFile() ? file : null;
  }

  /**
   * @return the script VPX runs: the .vbs file next to the table or the one embedded in the table.
   */
  @Nullable
  public static String readEffectiveScript(@NonNull Game game) {
    File override = getScriptOverride(game);
    return override != null ? readScriptFile(override) : VPXUtil.readScript(game.getGameFile());
  }

  @Nullable
  private static String readScriptFile(@NonNull File file) {
    try {
      return new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
    }
    catch (IOException e) {
      LOG.error("Failed to read script {}: {}", file.getAbsolutePath(), e.getMessage(), e);
      return null;
    }
  }

  /**
   * @return the backup of a .vbs file next to the table. Not just ".bak", which may be a file of the user.
   */
  @NonNull
  public static File getScriptBackupFile(@NonNull File scriptFile) {
    return new File(scriptFile.getParentFile(), scriptFile.getName() + ".wovp.bak");
  }

  /**
   * @return true if there is a backup of the table or its .vbs file, i.e. the telemetry has not been removed yet.
   */
  public static boolean hasBackup(@NonNull Game game) {
    File scriptFile = getScriptOverride(game);
    return getBackupFile(game.getGameFile()).exists() || (scriptFile != null && getScriptBackupFile(scriptFile).exists());
  }

  /**
   * @return the backup file that is created next to the table when it is patched, may not exist.
   */
  @NonNull
  public static File getBackupFile(@NonNull File gameFile) {
    return new File(gameFile.getParentFile(), gameFile.getName() + ".bak");
  }

  /**
   * Fast check based on the script embedded in the table and the .vbs file next to it, no extraction needed.
   *
   * @return true if the telemetry works: if there is a .vbs file, both must contain it.
   */
  public boolean isPatched(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game != null && game.isVpxGame() && game.getGameFile().exists()) {
      File override = getScriptOverride(game);
      return WovpTablePatcher.isPatched(VPXUtil.readScript(game.getGameFile()))
          && (override == null || WovpTablePatcher.isPatched(readScriptFile(override)));
    }
    return false;
  }

  /**
   * @return true if the table or the .vbs file next to it contains the telemetry.
   */
  public boolean isTelemetryPresent(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game != null && game.isVpxGame() && game.getGameFile().exists()) {
      File override = getScriptOverride(game);
      return WovpTablePatcher.isPatched(VPXUtil.readScript(game.getGameFile()))
          || (override != null && WovpTablePatcher.isPatched(readScriptFile(override)));
    }
    return false;
  }

  /**
   * Fast check based on the script embedded in the table and the .vbs file next to it, no extraction needed.
   *
   * @return true if the table contains the current version of the telemetry script, false for unpatched tables and
   * tables patched with an outdated version that {@link #patch(int, boolean)} would update.
   */
  public boolean isPatchUpToDate(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game != null && game.isVpxGame() && game.getGameFile().exists()) {
      File override = getScriptOverride(game);
      return WovpTablePatcher.isCurrentPatch(VPXUtil.readScript(game.getGameFile()))
          && (override == null || WovpTablePatcher.isCurrentPatch(readScriptFile(override)));
    }
    return false;
  }

  /**
   * VPX does not run the script of the table if there is a .vbs file for it, so the telemetry must be part of this file too.
   *
   * @return null if there is no .vbs file
   */
  @Nullable
  private static WovpPatchStatus processScriptOverride(@NonNull Game game, boolean backup, boolean patch) throws IOException {
    File scriptFile = getScriptOverride(game);
    if (scriptFile == null) {
      return null;
    }
    if (!patch) {
      return WovpTablePatcher.unpatchScriptFile(scriptFile);
    }
    File backupFile = getScriptBackupFile(scriptFile);
    if (backup && !backupFile.exists() && !WovpTablePatcher.isPatched(readScriptFile(scriptFile))) {
      Files.copy(scriptFile.toPath(), backupFile.toPath());
      LOG.info("Created backup {}", backupFile.getAbsolutePath());
    }
    return WovpTablePatcher.patchScriptFile(scriptFile);
  }

  @NonNull
  private WovpPatchResult run(int gameId, boolean backup, boolean patch) {
    WovpPatchResult result = new WovpPatchResult(gameId, WovpPatchStatus.FAILED);
    Game game = gameService.getGame(gameId);
    if (game == null) {
      result.setMessage("No table found for id " + gameId);
      return result;
    }
    if (!game.isVpxGame()) {
      result.setMessage("\"" + game.getGameDisplayName() + "\" is not a VPX table.");
      return result;
    }
    File gameFile = game.getGameFile();
    if (!gameFile.exists()) {
      result.setMessage("Table file " + gameFile.getAbsolutePath() + " not found.");
      return result;
    }

    long start = System.currentTimeMillis();
    File tempDir = null;
    try {
      LOG.info("WoVP {} of \"{}\" ({})", patch ? "patch" : "unpatch", game.getGameDisplayName(), gameFile.getAbsolutePath());
      tempDir = Files.createTempDirectory("wovp_patch_").toFile();

      // older vpxtool versions do not support an output folder and extract next to the table file,
      // so the table is copied into the temp folder first.
      File tempTable = new File(tempDir, TABLE_NAME + ".vpx");
      Files.copy(gameFile.toPath(), tempTable.toPath());
      File extractDir = new File(tempDir, TABLE_NAME);

      // 1. extract
      String err = VPXUtil.runVpxTool("extract", "-f", tempTable);
      if (!new File(extractDir, "gameitems.json").isFile()) {
        throw new IOException("Extraction failed: " + StringUtils.defaultIfBlank(err, "no gameitems.json found"));
      }

      // 2. patch
      WovpPatchStatus status = patch ? WovpTablePatcher.patch(extractDir) : WovpTablePatcher.unpatch(extractDir);
      result.setStatus(status);
      if (status == WovpPatchStatus.ALREADY_PATCHED || status == WovpPatchStatus.NOT_PATCHED) {
        WovpPatchStatus scriptStatus = processScriptOverride(game, backup, patch);
        if (scriptStatus != null && scriptStatus != status) {
          result.setStatus(scriptStatus);
          gameService.reload(gameId);
          LOG.info("WoVP {} of the .vbs file of \"{}\" finished with {}", patch ? "patch" : "unpatch", game.getGameDisplayName(), scriptStatus);
          return result;
        }
        LOG.info("WoVP {} of \"{}\" skipped: {}", patch ? "patch" : "unpatch", game.getGameDisplayName(), status);
        return result;
      }

      // 3. assemble into a temporary file, the original is only touched once everything succeeded
      File patchedTable = new File(tempDir, "patched.vpx");
      err = VPXUtil.runVpxTool("assemble", "-f", extractDir, patchedTable);
      if (!patchedTable.isFile() || patchedTable.length() == 0) {
        throw new IOException("Assembling failed: " + StringUtils.defaultIfBlank(err, "no table file created"));
      }

      // 4. finalize, an update has no original to back up: the table already contains the outdated telemetry
      if (backup && status != WovpPatchStatus.UPDATED) {
        File backupFile = getBackupFile(gameFile);
        if (backupFile.exists()) {
          LOG.info("Existing backup {} has been kept.", backupFile.getAbsolutePath());
        }
        else {
          Files.copy(gameFile.toPath(), backupFile.toPath());
          LOG.info("Created backup {}", backupFile.getAbsolutePath());
        }
        result.setBackupFile(backupFile.getAbsolutePath());
      }
      Files.copy(patchedTable.toPath(), gameFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
      processScriptOverride(game, backup, patch);
      gameService.reload(gameId);

      LOG.info("WoVP {} of \"{}\" finished with {} in {}ms.", patch ? "patch" : "unpatch", game.getGameDisplayName(), status, System.currentTimeMillis() - start);
      return result;
    }
    catch (Exception e) {
      LOG.error("WoVP {} of \"{}\" failed: {}", patch ? "patch" : "unpatch", game.getGameDisplayName(), e.getMessage(), e);
      result.setStatus(WovpPatchStatus.FAILED);
      result.setMessage(e.getMessage());
      return result;
    }
    finally {
      if (tempDir != null) {
        FileUtils.deleteQuietly(tempDir);
      }
    }
  }
}
