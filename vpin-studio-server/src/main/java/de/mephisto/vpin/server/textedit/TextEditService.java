package de.mephisto.vpin.server.textedit;

import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.directb2s.DirectB2sScreenRes;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.dmd.DMDDeviceIniService;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VPXUtil;
import de.mephisto.vpin.server.vpx.VpxTableInfoFile;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static org.springframework.http.HttpStatus.*;

@Service
public class TextEditService {
  private final static Logger LOG = LoggerFactory.getLogger(TextEditService.class);

  private static final ObjectMapper JSON = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

  /**
   * Shown for tables without an information file, it is only created when the user saves it
   */
  static final String EMPTY_TABLE_INFO = "{\n  \"Info\" : {\n  }\n}";

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameCachingService gameCachingService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private VPinMameRomAliasService VPinMameRomAliasService;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  @Autowired
  private DOFLinxService dofLinxService;

  @Autowired
  private VPXService vpxService;

  @Autowired
  private BackglassService backglassService;

  public TextEditorFile getText(TextEditorFile textEditorFile) throws Exception {
    try {
      TextEditorFileTypes type = getType(textEditorFile);
      switch (type) {
        case DmdDeviceIni: {
          return load(textEditorFile, dmdDeviceIniService.getDmdDeviceIniFile(textEditorFile.getEmulatorId()));
        }
        case DOFLinxINI: {
          return load(textEditorFile, dofLinxService.getDOFLinxINI());
        }
        case VPinballXIni: {
          return load(textEditorFile, vpxService.getVPXFile(getVpxEmulator(textEditorFile)));
        }
        case ScreenResTxt: {
          return load(textEditorFile, getScreenResFile());
        }
        case VPMAliasTxt: {
          GameEmulator emulator = getEmulator(textEditorFile);
          TextEditorFile alias = VPinMameRomAliasService.loadAliasFile(emulator);
          alias.setFile(TextEditorFileTypes.VPMAliasTxt);
          alias.setEmulatorId(textEditorFile.getEmulatorId());
          return alias;
        }
        case PinMameAliasTxt: {
          File aliasFile = getPluginAliasFile(textEditorFile);
          if (aliasFile.exists()) {
            return load(textEditorFile, aliasFile);
          }
          textEditorFile.setContent("");
          textEditorFile.setPath(aliasFile.getAbsolutePath());
          textEditorFile.setVersion(TextFileContent.version(aliasFile));
          return textEditorFile;
        }
        case TableInfo: {
          Game game = getGame(textEditorFile);
          File infoFile = getTableInfoFile(game);
          if (infoFile.isFile()) {
            return load(textEditorFile, infoFile);
          }
          // the file of the folder belongs to another table too: this one gets its own, starting with the same values
          File shared = VpxTableInfoFile.find(game.getGameFile());
          textEditorFile.setContent(shared != null ? TextFileContent.read(shared).normalizedText() : EMPTY_TABLE_INFO);
          textEditorFile.setPath(infoFile.getAbsolutePath());
          textEditorFile.setVersion(TextFileContent.version(infoFile));
          return textEditorFile;
        }
        case VBScript: {
          Game game = getGame(textEditorFile);
          File override = getScriptOverride(game);
          if (override != null) {
            return load(textEditorFile, override);
          }
          File gameFile = game.getGameFile();
          TextFileContent script = VPXUtil.exportVBSContent(gameFile);
          textEditorFile.setContent(script.normalizedText());
          textEditorFile.setCharset(script.charset().name());
          textEditorFile.setLineSeparator(script.lineSeparator());
          textEditorFile.setPath(gameFile.getAbsolutePath());
          // the size of the script, the last modified date and the version of the table file it is stored in
          textEditorFile.setSize(script.bytes().length);
          textEditorFile.setLastModified(lastModified(gameFile));
          textEditorFile.setVersion(TextFileContent.version(gameFile));
          return textEditorFile;
        }
        case LOCAL_GAME_FILE: {
          File f = getLocalFile(textEditorFile);
          if (!f.exists()) {
            throw new ResponseStatusException(NOT_FOUND, "No such file: " + f.getAbsolutePath());
          }
          return load(textEditorFile, f);
        }
        default: {
          throw new ResponseStatusException(BAD_REQUEST, "Unknown file type: " + type);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Error reading text file: {}", e.getMessage(), e);
      throw e;
    }
  }

  public TextEditorFile save(TextEditorFile textEditorFile) {
    try {
      TextEditorFileTypes type = getType(textEditorFile);
      if (textEditorFile.getContent() == null) {
        throw new ResponseStatusException(BAD_REQUEST, "No content to save");
      }

      switch (type) {
        case DmdDeviceIni: {
          return write(textEditorFile, dmdDeviceIniService.getDmdDeviceIniFile(textEditorFile.getEmulatorId()));
        }
        case DOFLinxINI: {
          return write(textEditorFile, dofLinxService.getDOFLinxINI());
        }
        case VPinballXIni: {
          return write(textEditorFile, vpxService.getVPXFile(getVpxEmulator(textEditorFile)));
        }
        case ScreenResTxt: {
          return write(textEditorFile, getScreenResFile());
        }
        case LOCAL_GAME_FILE: {
          return write(textEditorFile, getLocalFile(textEditorFile));
        }
        case VPMAliasTxt: {
          GameEmulator emulator = getEmulator(textEditorFile);
          File aliasFile = new File(VPinMameRomAliasService.loadAliasFile(emulator).getPath());
          checkVersion(textEditorFile, aliasFile);
          VPinMameRomAliasService.writeAliasFile(emulator, sortAliasLines(textEditorFile.getContent()));
          TextEditorFile alias = VPinMameRomAliasService.loadAliasFile(emulator);
          alias.setFile(TextEditorFileTypes.VPMAliasTxt);
          alias.setEmulatorId(textEditorFile.getEmulatorId());
          return alias;
        }
        case PinMameAliasTxt: {
          File aliasFile = getPluginAliasFile(textEditorFile);
          checkVersion(textEditorFile, aliasFile);
          VPinMameRomAliasService.writePluginAliasFile(aliasFile, textEditorFile.getContent());
          textEditorFile.setForce(false);
          return load(textEditorFile, aliasFile);
        }
        case TableInfo: {
          Game game = getGame(textEditorFile);
          File infoFile = getTableInfoFile(game);
          checkTableInfo(textEditorFile.getContent());
          checkVersion(textEditorFile, infoFile);
          // JSON is always UTF-8
          String lineSeparator = infoFile.isFile() ? TextFileContent.read(infoFile).lineSeparator() : System.lineSeparator();
          String json = TextFileContent.withLineSeparator(textEditorFile.getContent(), lineSeparator);
          TextFileContent.writeBytes(infoFile, json.getBytes(StandardCharsets.UTF_8), true);
          LOG.info("Written {}", infoFile.getAbsolutePath());
          textEditorFile.setForce(false);
          gameCachingService.invalidate(game.getId());
          return load(textEditorFile, infoFile);
        }
        case VBScript: {
          ServerSettings serverSettings = preferencesService.getJsonPreference(PreferenceNames.SERVER_SETTINGS, ServerSettings.class);
          Game game = getGame(textEditorFile);
          File gameFile = game.getGameFile();
          if ("vbs".equalsIgnoreCase(FilenameUtils.getExtension(textEditorFile.getPath()))) {
            // a script override has been loaded, see getScriptOverride
            File override = game.getEffectiveVBSFile();
            if (override == null || !override.getAbsoluteFile().equals(new File(textEditorFile.getPath()).getAbsoluteFile())) {
              throw new ResponseStatusException(NOT_FOUND, "\"" + textEditorFile.getPath() + "\" is no longer the script VPX uses for this table.");
            }
            TextEditorFile written = write(textEditorFile, override);
            LOG.info("Saved script {}, rescanning the table.", override.getAbsolutePath());
            gameService.scanGame(game.getId(), true);
            return written;
          }
          checkVersion(textEditorFile, gameFile);

          String lineSeparator = textEditorFile.getLineSeparator() != null ? textEditorFile.getLineSeparator() : TextFileContent.CRLF;
          String script = TextFileContent.withLineSeparator(textEditorFile.getContent(), lineSeparator);
          Charset charset = toCharset(textEditorFile.getCharset());
          VPXUtil.importVBS(gameFile, script, charset, serverSettings.isKeepVbsFiles());

          textEditorFile.setSize(script.getBytes(TextFileContent.charsetFor(script, charset != null ? charset : TextFileContent.WINDOWS_1252)).length);
          textEditorFile.setLastModified(lastModified(gameFile));
          textEditorFile.setVersion(TextFileContent.version(gameFile));
          textEditorFile.setForce(false);
          LOG.info("Saved script of {}, rescanning the table.", gameFile.getAbsolutePath());
          gameService.scanGame(game.getId(), true);
          return textEditorFile;
        }
        default: {
          throw new ResponseStatusException(BAD_REQUEST, "Unknown file type: " + type);
        }
      }
    }
    catch (IOException e) {
      LOG.error("Error writing text file: {}", e.getMessage(), e);
      throw new ResponseStatusException(INTERNAL_SERVER_ERROR, e.getMessage());
    }
  }

  //---------------------------------------------- helpers

  private static TextEditorFileTypes getType(TextEditorFile textEditorFile) {
    if (textEditorFile.getFile() == null) {
      throw new ResponseStatusException(BAD_REQUEST, "The file type is missing");
    }
    return textEditorFile.getFile();
  }

  private TextEditorFile load(TextEditorFile textEditorFile, File file) throws IOException {
    TextFileContent content = TextFileContent.read(file);
    textEditorFile.setContent(content.normalizedText());
    textEditorFile.setCharset(content.charset().name());
    textEditorFile.setLineSeparator(content.lineSeparator());
    textEditorFile.setPath(file.getAbsolutePath());
    textEditorFile.setSize(file.length());
    textEditorFile.setLastModified(lastModified(file));
    textEditorFile.setVersion(TextFileContent.version(file));
    return textEditorFile;
  }

  /**
   * Writes the text in the encoding and with the line separators the file already has, the previous version is kept
   * as .bak.
   */
  private TextEditorFile write(TextEditorFile textEditorFile, File file) throws IOException {
    checkVersion(textEditorFile, file);
    TextFileContent.write(file, textEditorFile.getContent(), true);
    LOG.info("Written {}", file.getAbsolutePath());
    TextFileContent written = TextFileContent.read(file);
    textEditorFile.setPath(file.getAbsolutePath());
    textEditorFile.setCharset(written.charset().name());
    textEditorFile.setLineSeparator(written.lineSeparator());
    textEditorFile.setSize(file.length());
    textEditorFile.setLastModified(lastModified(file));
    textEditorFile.setVersion(TextFileContent.version(file));
    textEditorFile.setForce(false);
    return textEditorFile;
  }

  /**
   * Rejects the save with 409 when the file has been changed since it was loaded (VPX rewrites its ini files on exit,
   * an external editor may have been open for a long time).
   */
  private static void checkVersion(TextEditorFile textEditorFile, File file) {
    String expected = textEditorFile.getVersion();
    if (textEditorFile.isForce() || expected == null) {
      return;
    }
    String current = TextFileContent.version(file);
    if (!expected.equals(current)) {
      LOG.info("Rejected saving {}: changed since it was loaded ({} vs. {})", file.getAbsolutePath(), expected, current);
      throw new ResponseStatusException(CONFLICT, "The file \"" + file.getName() + "\" has been changed since it was opened.");
    }
  }

  private static OffsetDateTime lastModified(File file) {
    return OffsetDateTime.ofInstant(Instant.ofEpochMilli(file.lastModified()), ZoneId.systemDefault());
  }

  @Nullable
  private static Charset toCharset(@Nullable String name) {
    if (StringUtils.isEmpty(name)) {
      return null;
    }
    try {
      return Charset.forName(name);
    }
    catch (Exception e) {
      LOG.warn("Unknown charset \"{}\", using the default", name);
      return null;
    }
  }

  private Game getGame(TextEditorFile textEditorFile) {
    int gameId;
    try {
      gameId = Integer.parseInt(textEditorFile.getFileId());
    }
    catch (NumberFormatException e) {
      throw new ResponseStatusException(BAD_REQUEST, "Invalid table id: " + textEditorFile.getFileId());
    }
    Game game = frontendService.getOriginalGame(gameId);
    if (game == null || game.getGameFile() == null || !game.getGameFile().exists()) {
      LOG.error("No table found for id {}", gameId);
      throw new ResponseStatusException(NOT_FOUND, "The table (id " + gameId + ") was not found, it may have been deleted or renamed.");
    }
    return game;
  }

  /**
   * The .vbs VPX runs instead of the script of the table, so this is the one to edit. A copy of the table script next
   * to the table ("Keep .vbs files") is no override: the table script is edited then and the copy is updated.
   */
  @Nullable
  private static File getScriptOverride(Game game) {
    File vbsFile = game.getEffectiveVBSFile();
    if (vbsFile == null || !vbsFile.isFile()) {
      return null;
    }
    boolean copy = vbsFile.equals(game.getVBSFile()) && !VPXUtil.isScriptOverride(game.getGameFile(), vbsFile);
    return copy ? null : vbsFile;
  }

  /**
   * @return the information file the Studio writes for the table, it may not exist
   */
  private static File getTableInfoFile(Game game) {
    if (!game.isVpxGame()) {
      throw new ResponseStatusException(BAD_REQUEST, "\"" + game.getGameFileName() + "\" is no VPX table.");
    }
    GameEmulator emulator = game.getEmulator();
    return VpxTableInfoFile.resolveTarget(game.getGameFile(), emulator != null ? emulator.getGamesFolder() : null);
  }

  /**
   * An information file that can't be read is ignored by VPX and replaced by the next change of the table, so it must
   * not be saved.
   */
  private static void checkTableInfo(String content) {
    JsonNode root;
    try {
      root = JSON.readTree(content);
    }
    catch (JacksonException e) {
      String line = e.getLocation() != null && e.getLocation().getLineNr() > 0 ? " in line " + e.getLocation().getLineNr() : "";
      throw new ResponseStatusException(BAD_REQUEST, "Invalid JSON" + line + ": " + e.getOriginalMessage());
    }
    if (!root.isObject() || (root.has("Info") && !root.get("Info").isObject())) {
      throw new ResponseStatusException(BAD_REQUEST, "The file must be a JSON object, and its \"Info\" entry too.");
    }
  }

  private File getPluginAliasFile(TextEditorFile textEditorFile) {
    File aliasFile = VPinMameRomAliasService.getPluginAliasFile(getGame(textEditorFile));
    if (aliasFile == null) {
      throw new ResponseStatusException(NOT_FOUND, "The PinMAME plugin has no PinMAME folder.");
    }
    return aliasFile;
  }

  private File getScreenResFile() {
    DirectB2sScreenRes screenRes = backglassService.getGlobalScreenRes();
    if (screenRes == null) {
      throw new ResponseStatusException(NOT_FOUND, "The screenres.txt of the B2S server was not found.");
    }
    return new File(screenRes.getScreenresFilePath());
  }

  private GameEmulator getEmulator(TextEditorFile textEditorFile) {
    GameEmulator emulator = emulatorService.getGameEmulator(textEditorFile.getEmulatorId());
    if (emulator == null) {
      throw new ResponseStatusException(NOT_FOUND, "No emulator found for id " + textEditorFile.getEmulatorId());
    }
    return emulator;
  }

  /**
   * The VPX emulator whose VPinballX.ini is edited, null for the default ini
   */
  @Nullable
  private GameEmulator getVpxEmulator(TextEditorFile textEditorFile) {
    if (textEditorFile.getEmulatorId() > 0) {
      GameEmulator emulator = emulatorService.getGameEmulator(textEditorFile.getEmulatorId());
      if (emulator != null && emulator.isVpxEmulator()) {
        return emulator;
      }
    }
    return null;
  }

  //---------------------------------------------- local files

  /**
   * @return the file of a LOCAL_GAME_FILE request, only files inside the known folders (emulators, tables, VPinMAME,
   * frontend, VPX settings, Studio resources) can be read and written
   */
  File getLocalFile(TextEditorFile textEditorFile) {
    if (StringUtils.isEmpty(textEditorFile.getPath())) {
      throw new ResponseStatusException(BAD_REQUEST, "The file path is missing");
    }
    File file = new File(textEditorFile.getPath());
    if (!isAllowed(file, getAllowedFolders())) {
      LOG.warn("Rejected text editor access to {}", file.getAbsolutePath());
      throw new ResponseStatusException(FORBIDDEN, "Access to \"" + file.getAbsolutePath() + "\" is not allowed.");
    }
    return file;
  }

  List<File> getAllowedFolders() {
    List<File> folders = new ArrayList<>();
    folders.add(new File(SystemInfo.RESOURCES));
    for (GameEmulator emulator : emulatorService.getGameEmulators()) {
      addFolder(folders, emulator.getInstallationDirectory());
      addFolder(folders, emulator.getGamesDirectory());
      addFolder(folders, emulator.getMameDirectory());
      if (emulator.isVpxEmulator()) {
        addFolder(folders, vpxService.getVPXFile(emulator).getParentFile());
      }
    }
    addFolder(folders, vpxService.getVPXFile().getParentFile());
    addFolder(folders, vPinMameService.getMameFolder());
    addFolder(folders, dofLinxService.getDOFLinxINI().getParentFile());
    try {
      addFolder(folders, frontendService.getFrontendInstallationFolder());
    }
    catch (Exception e) {
      LOG.info("No frontend folder for the text editor: {}", e.getMessage());
    }
    return folders;
  }

  private static void addFolder(List<File> folders, @Nullable String path) {
    if (!StringUtils.isEmpty(path)) {
      addFolder(folders, new File(path));
    }
  }

  private static void addFolder(List<File> folders, @Nullable File folder) {
    if (folder != null && !folder.getPath().isEmpty() && !folder.getPath().equals(".") && !folder.getPath().equals("./")) {
      folders.add(folder);
    }
  }

  static boolean isAllowed(File file, List<File> folders) {
    Path path;
    try {
      path = file.getCanonicalFile().toPath();
    }
    catch (IOException e) {
      return false;
    }
    for (File folder : folders) {
      try {
        if (path.startsWith(folder.getCanonicalFile().toPath())) {
          return true;
        }
      }
      catch (IOException e) {
        // ignore folder
      }
    }
    return false;
  }

  //---------------------------------------------- VPMAlias.txt

  /**
   * Sorts the alias entries case-insensitively. Comment and blank lines stay attached to the entry that follows them,
   * a leading header and trailing comments stay where they are.
   */
  static String sortAliasLines(String content) {
    String[] lines = TextFileContent.normalize(content).split("\n", -1);
    List<String> header = new ArrayList<>();
    List<List<String>> entries = new ArrayList<>();
    List<String> pending = new ArrayList<>();

    int i = 0;
    while (i < lines.length && isAliasCommentOrBlank(lines[i])) {
      header.add(lines[i]);
      i++;
    }
    for (; i < lines.length; i++) {
      pending.add(lines[i]);
      if (!isAliasCommentOrBlank(lines[i])) {
        entries.add(pending);
        pending = new ArrayList<>();
      }
    }
    entries.sort(Comparator.comparing(block -> block.getLast().trim().toLowerCase(Locale.ROOT)));

    List<String> result = new ArrayList<>(header);
    entries.forEach(result::addAll);
    result.addAll(pending);
    return String.join("\n", result);
  }

  private static boolean isAliasCommentOrBlank(String line) {
    String trimmed = line.trim();
    return trimmed.isEmpty() || trimmed.startsWith(";") || trimmed.startsWith("#") || trimmed.startsWith("'") || trimmed.startsWith("//");
  }
}
