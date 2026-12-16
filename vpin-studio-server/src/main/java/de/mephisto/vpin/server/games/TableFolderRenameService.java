package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.games.descriptors.TableFolderRenameResult;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.TableFolderRenamer;
import de.mephisto.vpin.server.vr.VRService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Renames the folder of a VPX table. VPX 10.8.1 and newer keep every table in its own folder, the files shared by the
 * tables of a folder are named after it, see {@link TableFolderRenamer}. The game file names of all tables in the
 * folder are updated. Either everything is renamed or nothing.
 */
@Service
public class TableFolderRenameService {
  private final static Logger LOG = LoggerFactory.getLogger(TableFolderRenameService.class);

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private BackglassService backglassService;

  @Lazy
  @Autowired
  private VRService vrService;

  public synchronized TableFolderRenameResult rename(int gameId, @Nullable String folderName) {
    TableFolderRenameResult result = new TableFolderRenameResult();
    try {
      result.setGameIds(renameFolder(gameId, folderName != null ? folderName.trim() : ""));
    }
    catch (Exception e) {
      LOG.error("Failed to rename the table folder of game {} to \"{}\": {}", gameId, folderName, e.getMessage(), e);
      result.setError(e.getMessage());
    }
    return result;
  }

  private List<Integer> renameFolder(int gameId, @NonNull String name) throws Exception {
    Game game = frontendService.getOriginalGame(gameId);
    if (game == null || !game.isVpxGame() || game.getGameFile() == null) {
      throw new Exception("No VPX table found for id " + gameId + ".");
    }
    if (!FileUtils.isValidFolderName(name)) {
      throw new Exception("\"" + name + "\" is no valid folder name.");
    }

    File folder = game.getGameFolder().getAbsoluteFile();
    if (!FolderLookupService.isOwnTableFolder(folder, game.getEmulator().getGamesFolder())
        || !FileUtils.isStrictlyBelow(game.getEmulator().getGamesFolder(), folder)) {
      throw new Exception("\"" + game.getGameDisplayName() + "\" has no table folder of its own.");
    }
    if (folder.getName().equals(name)) {
      return List.of(gameId);
    }

    List<FolderGame> games = resolveGames(folder, name);
    checkNotRunning(games.stream().map(g -> g.game().getId()).toList());

    //the swapped VR ini is tracked by its absolute path
    for (FolderGame g : games) {
      if (g.game().isVpxGame() && !vrService.restoreTableIni(g.game())) {
        throw new Exception("The VR settings of \"" + g.game().getGameDisplayName() + "\" are in use.");
      }
    }

    TableFolderRenamer renamer = new TableFolderRenamer(folder, name);
    renamer.rename();

    Deque<FolderGame> updated = new ArrayDeque<>();
    try {
      for (FolderGame g : games) {
        updated.push(g);
        saveGameFileName(g, g.newFileName());

        //the connectors only log database errors
        TableDetails saved = frontendService.getTableDetails(g.game().getId());
        if (saved == null || !g.newFileName().equals(saved.getGameFileName())) {
          throw new Exception("Failed to update the game file name of \"" + g.game().getGameDisplayName() + "\".");
        }
        LOG.info("Updated game file name \"{}\" to \"{}\"", g.oldFileName(), g.newFileName());
      }
    }
    catch (Exception e) {
      //the files first, the information file of the table is written when its details are saved
      renamer.undo();
      while (!updated.isEmpty()) {
        FolderGame g = updated.pop();
        try {
          saveGameFileName(g, g.oldFileName());
        }
        catch (Exception ex) {
          LOG.error("Failed to revert the game file name of \"{}\": {}", g.game().getGameDisplayName(), ex.getMessage(), ex);
        }
      }
      throw e;
    }

    Set<Integer> emulatorIds = new HashSet<>();
    for (FolderGame g : games) {
      if (emulatorIds.add(g.game().getEmulatorId())) {
        backglassService.tableFolderRenamed(g.game().getEmulatorId(), g.oldFolder(), g.newFolder());
      }
    }
    return games.stream().map(g -> g.game().getId()).toList();
  }

  /**
   * A table of the folder. The folders are the paths seen by the emulator of the table: several emulators may reach the
   * same folder through different paths.
   */
  private record FolderGame(Game game, TableDetails tableDetails, String oldFileName, String newFileName, File oldFolder, File newFolder) {
  }

  /**
   * Several versions of a table may share the folder, also as tables of another emulator with the same games folder.
   * Must be called before the folder is renamed, as the paths are resolved on disk.
   */
  private List<FolderGame> resolveGames(@NonNull File folder, @NonNull String name) throws Exception {
    Path folderPath = folder.getCanonicalFile().toPath();
    List<FolderGame> result = new ArrayList<>();
    for (Game game : frontendService.getGames()) {
      if (game.getGameFile() == null || game.getEmulator() == null || !FileUtils.isStrictlyBelow(folder, game.getGameFile())) {
        continue;
      }
      TableDetails tableDetails = frontendService.getTableDetails(game.getId());
      if (tableDetails == null) {
        throw new Exception("Failed to read the table details of \"" + game.getGameDisplayName() + "\".");
      }

      File gameFile = game.getGameFile().getAbsoluteFile();
      Path relativePath = folderPath.relativize(gameFile.getCanonicalFile().toPath());
      File oldFolder = gameFile;
      for (int i = 0; i < relativePath.getNameCount(); i++) {
        oldFolder = oldFolder.getParentFile();
      }
      File newFolder = new File(oldFolder.getParentFile(), name);
      String newFileName = game.getEmulator().getGameFileName(new File(newFolder, relativePath.toString()));
      result.add(new FolderGame(game, tableDetails, tableDetails.getGameFileName(), newFileName, oldFolder, newFolder));
    }
    return result;
  }

  private void saveGameFileName(@NonNull FolderGame folderGame, @NonNull String gameFileName) {
    int gameId = folderGame.game().getId();
    folderGame.tableDetails().setGameFileName(gameFileName);
    frontendService.saveTableDetails(gameId, folderGame.tableDetails());
    //the changed details are compared with themselves there, so the cached game has to be refreshed explicitly
    gameLifecycleService.notifyGameUpdated(gameId);
  }

  private void checkNotRunning(@NonNull List<Integer> gameIds) throws Exception {
    GameStatus status = frontendStatusService.getGameStatus();
    if ((status != null && status.isActive() && gameIds.contains(status.getGameId())) || SystemService.isVPXRunning()) {
      throw new Exception("The folder can't be renamed while a table is running.");
    }
  }
}
