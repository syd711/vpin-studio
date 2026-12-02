package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.restclient.util.SystemCommandExecutor;
import de.mephisto.vpin.server.util.MD5ChecksumUtil;
import de.mephisto.vpin.server.textedit.TextFileContent;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.poi.poifs.filesystem.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

public class VPXUtil {
  private final static Logger LOG = LoggerFactory.getLogger(VPXUtil.class);
  private final static String VPX_TOOL_EXE = "vpxtool.exe";
  /** The Linux/macOS release of https://github.com/francisdb/vpxtool, installed manually into the resources folder */
  private final static String VPX_TOOL = "vpxtool";

  public static String readScript(@NonNull File file) {
    long extractionStart = System.currentTimeMillis();
    try {
      byte[] content = readBytes(file);

      int index = 0;
      List<Integer> indexes = new ArrayList<>();
      for (byte b : content) {
        if (b == 4) {
          indexes.add(index);
        }
        index++;
      }

      int start = indexes.get(indexes.size() - 2) + 12;
      int end = indexes.get(indexes.size() - 1);
      if (start < end) {
        byte[] scriptData = Arrays.copyOfRange(content, start, end);
        return new String(scriptData);
      }
      return new String(content);
    }
    catch (Exception e) {
      return String.valueOf(e.getMessage());
    }
    finally {
      LOG.info("Script extraction for {} took {}ms.", file.getAbsolutePath(), (System.currentTimeMillis() - extractionStart));
    }
  }

  public static byte[] readScreenshot(@NonNull File file) throws Exception {
    POIFSFileSystem fs = null;
    try {
      fs = new POIFSFileSystem(file, true);
      DirectoryEntry root = fs.getRoot();
      DirectoryEntry tableInfo = (DirectoryEntry) root.getEntry("TableInfo");
      if (tableInfo.hasEntry("Screenshot")) {
        DocumentNode screenshot = (DocumentNode) tableInfo.getEntry("Screenshot");
        DocumentInputStream documentInputStream = new DocumentInputStream(screenshot);
        byte[] infoContent = new byte[documentInputStream.available()];
        documentInputStream.read(infoContent);
        documentInputStream.close();
        LOG.info("Extracted screenshot from file {}, size: {}", file.getAbsolutePath(), FileUtils.readableFileSize(infoContent.length));
        return infoContent;
      }
      return null;
    }
    catch (Exception e) {
      LOG.error("Reading table screenshot failed for {}, cause: {}", file.getAbsolutePath(), e.getMessage());
      return null;
    }
    finally {
      try {
        if (fs != null) {
          fs.close();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to close vpx file stream: {}", e.getMessage(), e);
      }
    }
  }

  @NonNull
  public static Map<String, Object> readTableInfo(@NonNull File file) throws Exception {
    Map<String, Object> result = new HashMap<>();
    POIFSFileSystem fs = null;
    try {
      fs = new POIFSFileSystem(file, true);
      DirectoryEntry root = fs.getRoot();
      DirectoryEntry tableInfo = (DirectoryEntry) root.getEntry("TableInfo");
      Set<String> infoEntries = tableInfo.getEntryNames();
      for (String infoEntry : infoEntries) {
        DocumentNode infoNode = (DocumentNode) tableInfo.getEntry(infoEntry);
        POIFSDocument document = new POIFSDocument(infoNode);
        DocumentInputStream documentInputStream = new DocumentInputStream(document);
        byte[] infoContent = new byte[documentInputStream.available()];
        documentInputStream.read(infoContent);

        List<Byte> collect = new ArrayList<>();
        for (byte b : infoContent) {
          if (b == 0) {
            continue;
          }
          collect.add(b);
        }

        Byte[] bytes = collect.toArray(new Byte[collect.size()]);
        byte[] primitive = ArrayUtils.toPrimitive(bytes);
        if (infoEntry.equals("Screenshot")) {
          result.put(infoEntry, primitive);
        }
        else {
          result.put(infoEntry, new String(primitive, StandardCharsets.UTF_8));
        }
      }
    }
    catch (Exception e) {
      LOG.error("Reading table info failed for {}, cause: {}", file.getAbsolutePath(), e.getMessage());
      throw new Exception("Reading table info failed for " + file.getAbsolutePath() + ", cause: " + e.getMessage());
    }
    finally {
      try {
        if (fs != null) {
          fs.close();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to close vpx file stream: {}", e.getMessage(), e);
      }
    }

    return result;
  }

  public static byte[] readBytes(@NonNull File file) throws Exception {
    byte[] content = new byte[0];
    POIFSFileSystem fs = null;
    try {
      fs = new POIFSFileSystem(file, true);
      DirectoryEntry root = fs.getRoot();
      DirectoryEntry gameStg = (DirectoryEntry) root.getEntry("GameStg");
      DocumentNode gameData = (DocumentNode) gameStg.getEntry("GameData");

      POIFSDocument document = new POIFSDocument(gameData);
      DocumentInputStream documentInputStream = new DocumentInputStream(document);
      content = new byte[documentInputStream.available()];
      documentInputStream.read(content);
      documentInputStream.close();

    }
    catch (Exception e) {
      LOG.error("Reading script failed for {} failed: {}", file.getAbsolutePath(), e.getMessage());
      throw new Exception("Reading script failed for " + file.getAbsolutePath() + " failed: " + e.getMessage());
    }
    finally {
      try {
        if (fs != null) {
          fs.close();
        }
      }
      catch (Exception e) {
        LOG.error("Failed to close vpx file stream: {}", e.getMessage(), e);
      }
    }

    return content;
  }

  /**
   * Imports the script into the table, encoded in windows-1252 (the ANSI codepage VPX expects) when possible.
   */
  public static void importVBS(@NonNull File vpxFile, String vbs, boolean keepVbsFile) throws IOException {
    importVBS(vpxFile, vbs, null, keepVbsFile);
  }

  /**
   * Imports the script into the table.
   *
   * @param charset the charset the script was exported with, see {@link #exportVBSContent(File, boolean)};
   *                null for windows-1252. UTF-8 is used when the charset cannot encode the script.
   * @throws IOException when vpxtool failed or did not update the table
   */
  public static void importVBS(@NonNull File vpxFile, String vbs, @Nullable Charset charset, boolean keepVbsFile) throws IOException {
    File vbsFile = new File(vpxFile.getParentFile(), FilenameUtils.getBaseName(vpxFile.getName()) + ".vbs");
    long lastModified = vpxFile.lastModified();
    long length = vpxFile.length();
    try {
      if (vbsFile.exists() && !vbsFile.delete()) {
        throw new IOException("Failed to delete existing script file " + vbsFile.getAbsolutePath());
      }
      Charset scriptCharset = TextFileContent.charsetFor(vbs, charset != null ? charset : TextFileContent.WINDOWS_1252);
      Files.write(vbsFile.toPath(), vbs.getBytes(scriptCharset));

      SystemCommandExecutor executor = vpxTool("importvbs", vpxFile);
      int exitCode = executor.executeCommand();
      StringBuilder err = executor.getStandardErrorFromCommand();
      String error = err != null ? err.toString().trim() : "";

      boolean unchanged = vpxFile.lastModified() == lastModified && vpxFile.length() == length;
      if (exitCode != 0 || unchanged) {
        throw new IOException("vpxtool failed to import the script into \"" + vpxFile.getName() + "\""
            + (exitCode != 0 ? " (exit code " + exitCode + ")" : "") + (error.isEmpty() ? "" : ": " + error));
      }
      if (!error.isEmpty()) {
        LOG.warn("vpxtool importvbs for {} reported: {}", vpxFile.getAbsolutePath(), error);
      }
      LOG.info("Imported script into {} ({})", vpxFile.getAbsolutePath(), scriptCharset);
    }
    catch (IOException e) {
      LOG.error("Importing VBS failed for {}: {}", vpxFile.getAbsolutePath(), e.getMessage(), e);
      throw e;
    }
    catch (Exception e) {
      LOG.error("Importing VBS failed for {}: {}", vpxFile.getAbsolutePath(), e.getMessage(), e);
      throw new IOException("Importing the script into \"" + vpxFile.getName() + "\" failed: " + e.getMessage(), e);
    }
    finally {
      if (!keepVbsFile && vbsFile.exists() && !vbsFile.delete()) {
        LOG.error("Failed to delete VBS import file {}", vbsFile.getAbsolutePath());
      }
    }
  }

  public static String exportVBS(@NonNull File vpxFile, boolean keepVbsFile) throws Exception {
    return exportVBSContent(vpxFile, keepVbsFile).text();
  }

  /**
   * Extracts the script of the table. VPX scripts are usually stored in the ANSI codepage, the charset is detected
   * (UTF-8, windows-1252) and returned with the text, so that the script can be imported unchanged.
   */
  public static TextFileContent exportVBSContent(@NonNull File vpxFile, boolean keepVbsFile) throws Exception {
    String error = null;
    try {
      File vbsFile = new File(vpxFile.getParentFile(), FilenameUtils.getBaseName(vpxFile.getName()) + ".vbs");
      if (vbsFile.exists()) {
        vbsFile.delete();
      }
      SystemCommandExecutor executor = vpxTool("extractvbs", vpxFile);
      executor.executeCommand();

      StringBuilder standardErrorFromCommand = executor.getStandardErrorFromCommand();
      if (standardErrorFromCommand != null) {
        error = standardErrorFromCommand.toString();
      }

      TextFileContent script = TextFileContent.read(vbsFile);
      if (!keepVbsFile && !vbsFile.delete()) {
        LOG.error("Failed to delete VBS export file {}", vbsFile.getAbsolutePath());
      }
      return script;
    }
    catch (Exception e) {
      LOG.error("Exporting VBS failed for {}: {} - {}", vpxFile.getAbsolutePath(), error, e.getMessage(), e);
      throw new Exception("Exporting VBS failed for \"" + vpxFile.getAbsolutePath() + "\": " + (error != null && !error.isBlank() ? error : e.getMessage()));
    }
  }

  static List<String> vpxToolCommand(@NonNull String command, @NonNull File vpxFile, @NonNull File resourcesFolder, boolean windows) {
    return vpxToolCommand(resourcesFolder, windows, command, vpxFile);
  }

  /**
   * @param args the vpxtool arguments, {@link File} arguments are passed as absolute paths
   */
  static List<String> vpxToolCommand(@NonNull File resourcesFolder, boolean windows, @NonNull Object... args) {
    List<String> cmds = new ArrayList<>();
    // executed directly outside Windows: the executable needs an absolute path
    cmds.add(windows ? VPX_TOOL_EXE : new File(resourcesFolder, VPX_TOOL).getAbsolutePath());
    for (Object arg : args) {
      if (arg instanceof File file) {
        // cmd.exe needs the quotes, when executed directly they would become part of the argument
        cmds.add(windows ? "\"" + file.getAbsolutePath() + "\"" : file.getAbsolutePath());
      }
      else {
        cmds.add(String.valueOf(arg));
      }
    }
    return cmds;
  }

  /**
   * Runs vpxtool with the given arguments and waits for it to finish.
   * Note that the exit code is not available, callers have to check the generated files.
   *
   * @param args the vpxtool arguments, {@link File} arguments are passed as absolute paths
   * @return the error output of the command, empty if there was none
   */
  @NonNull
  public static String runVpxTool(@NonNull Object... args) throws Exception {
    SystemCommandExecutor executor = vpxTool(args);
    executor.executeCommand();
    StringBuilder err = executor.getStandardErrorFromCommand();
    return err != null ? err.toString().trim() : "";
  }

  private static SystemCommandExecutor vpxTool(@NonNull String command, @NonNull File vpxFile) {
    return vpxTool(new Object[]{command, vpxFile});
  }

  private static SystemCommandExecutor vpxTool(@NonNull Object... args) {
    File resourcesFolder = new File("./resources");
    boolean windows = OSUtil.isWindows();
    if (!windows && !new File(resourcesFolder, VPX_TOOL).canExecute()) {
      LOG.error("{} not found in {}, install the release for this platform from https://github.com/francisdb/vpxtool/releases",
          VPX_TOOL, resourcesFolder.getAbsolutePath());
    }
    List<String> cmds = vpxToolCommand(resourcesFolder, windows, args);
    LOG.info("vpxtool CMD: {}", String.join(" ", cmds));
    SystemCommandExecutor executor = new SystemCommandExecutor(cmds, windows);
    executor.setDir(resourcesFolder);
    return executor;
  }

  public static String getChecksum(File gameFile) {
    if (gameFile != null && gameFile.exists()) {
      String s = readScript(gameFile);
      return MD5ChecksumUtil.checksum(s);
    }
    return null;
  }
}
