package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.vpmu.VpmuRomSet;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.restclient.vpmu.VpmuScriptUpdate;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.textedit.TextFileContent;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.server.vpx.VPXUtil;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The start of the scripts of VPMU tables. Older ones load the system script of the machine themselves:
 * {@code LoadVPMALT "", "spike2.vbs", 3.61}. VPMU shows a notice then and will drop the support for it. Newer ones create its
 * controller, which adds the script itself and then does the same as LoadVPMALT (options, B2S and DOF).
 */
@Service
public class VpmuScriptService {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuScriptService.class);

  /** not in a comment */
  private static final Pattern OLD_START = Pattern.compile("(?im)^[^'\\r\\n]*\\bLoadVPMALT\\b[^'\\r\\n]*\"(spike2|cgc)\\.vbs\"");
  /** the call is a line of its own, maybe with a comment */
  private static final Pattern REPLACEABLE = Pattern.compile("(?im)^([ \\t]*)((?:Call[ \\t]+)?LoadVPMALT\\b[ \\t]*\\(?[ \\t]*\"[^\"\\r\\n]*\"[ \\t]*,"
      + "[ \\t]*\"(?:spike2|cgc)\\.vbs\"[ \\t]*,[ \\t]*[\\d.]+[ \\t]*\\)?)[ \\t]*('[^\\r\\n]*)?$");
  private static final Pattern GAME_NAME = Pattern.compile("(?im)^[^'\\r\\n]*\\bcGameName[ \\t]*=");
  private static final Pattern CONTROLLER_SCRIPT = Pattern.compile("(?im)^[^'\\r\\n]*GetTextFile[ \\t]*\\([ \\t]*\"controller\\.vbs\"");
  private static final String NEW_START = "Set Controller = CreateObject(\"VPMU.Controller\") : Controller.GameName = cGameName";

  private record CachedScript(File file, long lastModified, long length, @Nullable String oldScript) {
  }

  /** reading the script of a table on every validation is too slow */
  private final Map<Integer, CachedScript> cache = new ConcurrentHashMap<>();

  /**
   * @return the system script the table loads itself, e.g. "spike2.vbs", null if its script is up-to-date
   */
  @Nullable
  public String getOldScript(@NonNull Game game) {
    VpmuRomSet set = VpmuRomSets.find(game.getRom());
    if (set == null || !set.playedByVpmu() || !game.isVpxGame()) {
      return null;
    }
    File file = getScriptFile(game);
    if (!file.isFile()) {
      return null;
    }
    CachedScript cached = cache.get(game.getId());
    if (cached == null || !cached.file().equals(file) || cached.lastModified() != file.lastModified() || cached.length() != file.length()) {
      cached = new CachedScript(file, file.lastModified(), file.length(), findOldScript(VPXUtil.readEffectiveScript(game)));
      cache.put(game.getId(), cached);
    }
    return cached.oldScript();
  }

  @NonNull
  private static File getScriptFile(@NonNull Game game) {
    File override = game.getEffectiveVBSFile();
    return override != null && override.isFile() ? override : game.getGameFile();
  }

  @Nullable
  static String findOldScript(@NonNull String script) {
    Matcher matcher = OLD_START.matcher(script);
    return matcher.find() ? matcher.group(1).toLowerCase(Locale.ROOT) + ".vbs" : null;
  }

  /**
   * Writes the new script into the .vbs file of the table, which VPX runs instead of the script of the table. The table itself is
   * not changed: the update is undone by deleting the file, or by restoring the backup of the former one.
   *
   * @throws IllegalArgumentException if the script has another structure and has to be changed by the user
   */
  @NonNull
  public synchronized VpmuScriptUpdate updateScript(@NonNull Game game) throws Exception {
    File source = getScriptFile(game);
    TextFileContent content = source.equals(game.getGameFile()) ? VPXUtil.exportVBSContent(source) : TextFileContent.read(source);
    String script = convert(content.text());
    if (script == null) {
      throw new IllegalArgumentException(ServerMessages.msg("vpmu.error.script"));
    }

    File target = game.getVBSFile();
    File backup = null;
    if (target.isFile()) {
      backup = new File(target.getParentFile(), target.getName() + ".vpmu.bak");
      for (int i = 1; backup.exists(); i++) {
        backup = new File(target.getParentFile(), target.getName() + ".vpmu" + i + ".bak");
      }
      Files.copy(target.toPath(), backup.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
    }
    File temp = new File(target.getParentFile(), target.getName() + ".studio-new");
    try {
      Files.write(temp.toPath(), new TextFileContent(script, content.charset(), content.bom()).bytes());
      Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
    finally {
      Files.deleteIfExists(temp.toPath());
    }
    LOG.info("Updated the VPMU start of \"{}\" in {}, backup: {}", game.getGameDisplayName(), target.getAbsolutePath(), backup);
    return new VpmuScriptUpdate(target.getAbsolutePath(), backup != null ? backup.getAbsolutePath() : null);
  }

  /**
   * @return the script with the new start, null if it can not be replaced safely: the controller needs the name of the game and
   * the functions of the controller.vbs
   */
  @Nullable
  static String convert(@NonNull String script) {
    Matcher matcher = REPLACEABLE.matcher(script);
    if (!matcher.find()) {
      return null;
    }
    String before = script.substring(0, matcher.start());
    String after = script.substring(matcher.end());
    if (!GAME_NAME.matcher(before).find() || !CONTROLLER_SCRIPT.matcher(before).find() || findOldScript(before) != null || findOldScript(after) != null) {
      return null;
    }
    return before + matcher.group(1) + NEW_START + " ' VPin Studio: was " + matcher.group(2).strip()
        + (matcher.group(3) != null ? " " + matcher.group(3) : "") + after;
  }
}
