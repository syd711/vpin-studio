package de.mephisto.vpin.server.vr;

import de.mephisto.vpin.restclient.vr.VRProfile;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Swaps the table specific .ini file of a VPX table with its VR variant while the table is played in VR mode.
 * VPX 10.9 reads the VR variant itself, see {@link VRIniOverrides#setTableProfile}, the files are only swapped if its
 * VPinballX.ini can't be changed.
 * <p>
 * At rest:       &lt;table&gt;.ini = desktop ini, &lt;table&gt;.vr.ini = VR ini
 * While swapped: &lt;table&gt;.ini = VR ini,      &lt;table&gt;.ini.desktop = parked desktop ini (only if one existed)
 * <p>
 * Every active swap is recorded in a journal file (one absolute .ini path per line), so swaps that were never
 * reverted by a game exit event (crash, server restart, launch from Studio) can be restored later.
 * <p>
 * With a VPX profile, the replaced ini is the &lt;table&gt;&lt;profile&gt;.ini, while the VR ini keeps its name. The
 * journal line then also has the path of the VR ini, separated by a tab.
 */
public class VRTableIniSwapper {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final String VR_INI_SUFFIX = ".vr.ini";
  public static final String DESKTOP_INI_SUFFIX = ".desktop";
  private static final String JOURNAL_SEPARATOR = "\t";
  private static final Pattern VR_INI_NAME = Pattern.compile("\\.vr(-[a-z0-9-]+)?\\.ini$", Pattern.CASE_INSENSITIVE);

  private final File journalFile;

  public VRTableIniSwapper(@NonNull File journalFile) {
    this.journalFile = journalFile;
  }

  @NonNull
  public static File getVRIniFile(@NonNull File iniFile) {
    return getVRIniFile(iniFile, VR_INI_SUFFIX);
  }

  /**
   * @param suffix the suffix of a VR profile, see {@link #getSuffix(String)}
   */
  @NonNull
  public static File getVRIniFile(@NonNull File iniFile, @NonNull String suffix) {
    return new File(iniFile.getParentFile(), FilenameUtils.getBaseName(iniFile.getName()) + suffix);
  }

  /**
   * @return the suffix of the VR inis of a VR profile: ".vr.ini" for the default profile, ".vr-&lt;id&gt;.ini" for the others
   */
  @NonNull
  public static String getSuffix(@Nullable String profileId) {
    return profileId == null || VRProfile.DEFAULT_ID.equals(profileId) ? VR_INI_SUFFIX : ".vr-" + profileId + ".ini";
  }

  /**
   * @return the suffix if the file is a VR ini of any profile, null otherwise
   */
  @Nullable
  public static String findSuffix(@Nullable String fileName) {
    Matcher matcher = fileName != null ? VR_INI_NAME.matcher(fileName) : null;
    return matcher != null && matcher.find() ? matcher.group().toLowerCase(Locale.ROOT) : null;
  }

  /**
   * @return the existing VR inis of all profiles for the given table ini
   */
  @NonNull
  public static List<File> findVRIniFiles(@NonNull File iniFile) {
    String baseName = FilenameUtils.getBaseName(iniFile.getName());
    File[] files = iniFile.getAbsoluteFile().getParentFile().listFiles(f -> {
      String suffix = findSuffix(f.getName());
      return suffix != null && f.isFile() && f.getName().substring(0, f.getName().length() - suffix.length()).equalsIgnoreCase(baseName);
    });
    return files != null ? List.of(files) : List.of();
  }

  @NonNull
  public static File getParkedDesktopIniFile(@NonNull File iniFile) {
    return new File(iniFile.getParentFile(), iniFile.getName() + DESKTOP_INI_SUFFIX);
  }

  /**
   * Puts the VR ini of the table in place of the table ini.
   *
   * @return true if the VR ini is active afterwards
   */
  public synchronized boolean swapIn(@NonNull File iniFile) {
    return swapIn(iniFile, getVRIniFile(iniFile));
  }

  /**
   * Puts the given VR ini in place of the ini VPX reads for the table.
   *
   * @return true if the VR ini is active afterwards
   */
  public synchronized boolean swapIn(@NonNull File iniFile, @NonNull File vrIniFile) {
    File parkedFile = getParkedDesktopIniFile(iniFile);

    if (isSwapped(iniFile)) {
      LOG.info("[VR ini] VR ini is already active for {}, skipping swap.", iniFile.getAbsolutePath());
      return true;
    }
    if (!vrIniFile.exists()) {
      LOG.info("[VR ini] No VR ini {} found, keeping {}", vrIniFile.getAbsolutePath(), iniFile.getAbsolutePath());
      return false;
    }
    if (parkedFile.exists()) {
      LOG.error("[VR ini] Cannot swap in VR ini for {}, the parked desktop ini {} already exists.", iniFile.getAbsolutePath(), parkedFile.getAbsolutePath());
      return false;
    }

    LOG.info("[VR ini] Swapping in VR ini for {}", iniFile.getAbsolutePath());
    addToJournal(iniFile, vrIniFile);

    if (iniFile.exists()) {
      if (!rename(iniFile, parkedFile)) {
        removeFromJournal(iniFile);
        return false;
      }
    }
    else {
      LOG.info("[VR ini] No desktop ini {} exists, nothing to park.", iniFile.getAbsolutePath());
    }

    if (!rename(vrIniFile, iniFile)) {
      //roll back the parked desktop ini
      if (parkedFile.exists()) {
        rename(parkedFile, iniFile);
      }
      removeFromJournal(iniFile);
      return false;
    }

    LOG.info("[VR ini] VR ini is active for {}", iniFile.getAbsolutePath());
    return true;
  }

  /**
   * Reverts a swap done by {@link #swapIn(File)}: the active ini goes back to the VR ini
   * (keeping all changes made during the VR session) and the desktop ini is restored.
   *
   * @return true if a swap was reverted
   */
  public synchronized boolean swapOut(@NonNull File iniFile) {
    if (!isSwapped(iniFile)) {
      LOG.info("[VR ini] No active VR ini swap for {}, nothing to restore.", iniFile.getAbsolutePath());
      return false;
    }
    restore(iniFile);
    return true;
  }

  /**
   * Reverts all swaps found in the journal.
   */
  public synchronized void restoreAll() {
    List<File> activeSwaps = getActiveSwaps();
    if (activeSwaps.isEmpty()) {
      return;
    }
    LOG.info("[VR ini] Restoring {} active VR ini swap(s)", activeSwaps.size());
    for (File iniFile : activeSwaps) {
      restore(iniFile);
    }
  }

  public synchronized boolean isSwapped(@NonNull File iniFile) {
    return readJournal().containsKey(iniFile.getAbsolutePath());
  }

  /**
   * @return the ini the given VR ini is currently in place of, null if it is not swapped in
   */
  @Nullable
  public synchronized File findSwappedIni(@NonNull File vrIniFile) {
    for (Map.Entry<String, String> entry : readJournal().entrySet()) {
      if (entry.getValue().equals(vrIniFile.getAbsolutePath())) {
        return new File(entry.getKey());
      }
    }
    return null;
  }

  @NonNull
  public synchronized List<File> getActiveSwaps() {
    List<File> result = new ArrayList<>();
    for (String path : readJournal().keySet()) {
      result.add(new File(path));
    }
    return result;
  }

  /**
   * Restores the at-rest state, regardless of how far the swap-in got.
   */
  private void restore(@NonNull File iniFile) {
    String vrIniPath = readJournal().get(iniFile.getAbsolutePath());
    File vrIniFile = vrIniPath != null ? new File(vrIniPath) : getVRIniFile(iniFile);
    File parkedFile = getParkedDesktopIniFile(iniFile);
    LOG.info("[VR ini] Swapping out VR ini for {}", iniFile.getAbsolutePath());

    //the active ini is the VR ini, move it back
    if (!vrIniFile.exists() && iniFile.exists()) {
      if (!rename(iniFile, vrIniFile)) {
        LOG.error("[VR ini] Failed to restore VR ini {}, keeping the swap journal entry.", vrIniFile.getAbsolutePath());
        return;
      }
    }

    //restore the parked desktop ini
    if (parkedFile.exists()) {
      if (iniFile.exists()) {
        LOG.error("[VR ini] Cannot restore parked desktop ini {}, {} still exists, keeping the swap journal entry.", parkedFile.getAbsolutePath(), iniFile.getAbsolutePath());
        return;
      }
      if (!rename(parkedFile, iniFile)) {
        return;
      }
    }
    else {
      LOG.info("[VR ini] No parked desktop ini {} found, nothing to restore.", parkedFile.getAbsolutePath());
    }

    removeFromJournal(iniFile);
    LOG.info("[VR ini] Desktop ini is active for {}", iniFile.getAbsolutePath());
  }

  private static boolean rename(@NonNull File from, @NonNull File to) {
    if (from.renameTo(to)) {
      LOG.info("[VR ini] Renamed {} → {}", from.getAbsolutePath(), to.getAbsolutePath());
      return true;
    }
    LOG.error("[VR ini] Failed to rename {} → {}", from.getAbsolutePath(), to.getAbsolutePath());
    return false;
  }

  //------------------------------------- Journal ---------------------------------------------------------------------

  /**
   * @return the paths of the VR inis by the paths of the inis they replace
   */
  @NonNull
  private Map<String, String> readJournal() {
    Map<String, String> entries = new LinkedHashMap<>();
    if (journalFile.exists()) {
      try {
        for (String line : FileUtils.readLines(journalFile, StandardCharsets.UTF_8)) {
          if (!line.isBlank()) {
            String[] paths = line.trim().split(JOURNAL_SEPARATOR, 2);
            entries.put(paths[0], paths.length > 1 ? paths[1] : getVRIniFile(new File(paths[0])).getAbsolutePath());
          }
        }
      }
      catch (IOException e) {
        LOG.error("[VR ini] Failed to read swap journal {}: {}", journalFile.getAbsolutePath(), e.getMessage(), e);
      }
    }
    return entries;
  }

  private void addToJournal(@NonNull File iniFile, @NonNull File vrIniFile) {
    Map<String, String> entries = readJournal();
    entries.put(iniFile.getAbsolutePath(), vrIniFile.getAbsolutePath());
    writeJournal(entries);
  }

  private void removeFromJournal(@NonNull File iniFile) {
    Map<String, String> entries = readJournal();
    if (entries.remove(iniFile.getAbsolutePath()) != null) {
      writeJournal(entries);
    }
  }

  private void writeJournal(@NonNull Map<String, String> entries) {
    try {
      if (entries.isEmpty()) {
        if (journalFile.exists() && !journalFile.delete()) {
          LOG.error("[VR ini] Failed to delete swap journal {}", journalFile.getAbsolutePath());
        }
        return;
      }
      List<String> lines = new ArrayList<>();
      entries.forEach((ini, vrIni) -> lines.add(
          getVRIniFile(new File(ini)).getAbsolutePath().equals(vrIni) ? ini : ini + JOURNAL_SEPARATOR + vrIni));
      FileUtils.writeLines(journalFile, StandardCharsets.UTF_8.name(), lines);
    }
    catch (IOException e) {
      LOG.error("[VR ini] Failed to write swap journal {}: {}", journalFile.getAbsolutePath(), e.getMessage(), e);
    }
  }
}
