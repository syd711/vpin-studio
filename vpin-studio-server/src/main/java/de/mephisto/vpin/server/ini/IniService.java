package de.mephisto.vpin.server.ini;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.ini.IniRepresentation;
import de.mephisto.vpin.restclient.ini.IniSectionRepresentation;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

@Service
public class IniService {
  private final static Logger LOG = LoggerFactory.getLogger(IniService.class);

  @Autowired
  private GameService gameService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  public boolean delete(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game != null) {
      File iniFile = game.getEffectiveIniFile();
      if (Game.isFolderIni(iniFile, game.getGameFile(), game.getIniProfile())) {
        // other tables of the folder read it too
        LOG.warn("Skipped deletion of \"{}\", it is the folder ini of \"{}\", not its table ini.", iniFile.getAbsolutePath(), game.getGameDisplayName());
        return false;
      }
      if (iniFile.exists() && iniFile.delete()) {
        gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.INI, null);
        return true;
      }
    }
    return false;
  }

  public IniRepresentation getIniFile(int gameId) throws Exception {
    IniRepresentation iniRepresentation = new IniRepresentation();
    Game game = gameService.getGame(gameId);
    File iniFile = game.getEffectiveIniFile();
    if (iniFile.exists()) {
      iniRepresentation.setFileName(iniFile.getName());

      VpxIni.readSections(iniFile).forEach((name, values) -> {
        IniSectionRepresentation sectionRepresentation = new IniSectionRepresentation();
        sectionRepresentation.setName(name);
        sectionRepresentation.getValues().putAll(values);
        iniRepresentation.getSections().add(sectionRepresentation);
      });
    }
    return iniRepresentation;
  }

  /**
   * Only writes the values that have been changed, the rest of the file (comments, quotes, ...) is kept.
   */
  public boolean save(int gameId, IniRepresentation iniRepresentation) throws Exception {
    Game game = gameService.getGame(gameId);
    File iniFile = game.getEffectiveIniFile();
    if (iniFile.exists()) {
      // changes of one table never go into a folder ini other tables read too, the table gets its own copy of it
      iniFile = game.prepareTableIniFile();
      Map<String, Map<String, String>> current = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      current.putAll(VpxIni.readSections(iniFile));
      for (IniSectionRepresentation section : iniRepresentation.getSections()) {
        Map<String, String> currentValues = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        currentValues.putAll(current.getOrDefault(section.getName(), Map.of()));

        Map<String, String> changed = new LinkedHashMap<>();
        section.getValues().forEach((key, v) -> {
          String value = v != null ? v.toString() : "";
          if (!value.equals(currentValues.get(key))) {
            changed.put(key, VpxIni.quoteOuterSpaces(value));
          }
        });
        if (!changed.isEmpty()) {
          VpxIni.setValues(iniFile, section.getName(), changed);
        }
      }
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.INI, null);
      return true;
    }
    return false;
  }
}
