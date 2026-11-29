package de.mephisto.vpin.server.vr;

import org.apache.commons.io.FileUtils;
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
import java.util.Map;

/**
 * Swaps a global config file (DMDDevice.ini, VPinballX.ini) with the VR version stored in resources/vr/&lt;emulatorId&gt;/
 * while the VR mode is active.
 * <p>
 * At rest:       &lt;file&gt; = desktop file, resources/vr/&lt;id&gt;/&lt;file&gt; = VR file
 * While swapped: &lt;file&gt; = copy of the VR file, &lt;file&gt;.desktop = parked desktop file (only if one existed)
 * <p>
 * Swapping out writes the active file back to its VR source, so changes made during the VR session are kept.
 * Every active swap is recorded in a journal ("active path|VR source path" per line): the journal knows which VR
 * file has been applied, which matters when several emulators share the same config file, and it allows restoring
 * a swap after a crash.
 */
public class VRFileSwapper {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static final String DESKTOP_SUFFIX = ".desktop";

  /**
   * Backup suffix used by older versions, the file holds the desktop version.
   */
  public static final String LEGACY_BACKUP_SUFFIX = ".vr";

  private static final String SEPARATOR = "|";

  private final File journalFile;

  public VRFileSwapper(@NonNull File journalFile) {
    this.journalFile = journalFile;
  }

  @NonNull
  public static File getParkedDesktopFile(@NonNull File activeFile) {
    return new File(activeFile.getParentFile(), activeFile.getName() + DESKTOP_SUFFIX);
  }

  /**
   * Puts a copy of the VR file in place of the active file.
   *
   * @return true if the VR file is active afterwards
   */
  public synchronized boolean swapIn(@NonNull File activeFile, @NonNull File vrSourceFile) {
    if (isSwapped(activeFile)) {
      LOG.info("[VR file] VR file is already active for {}, skipping swap.", activeFile.getAbsolutePath());
      return true;
    }
    if (!vrSourceFile.exists()) {
      LOG.info("[VR file] No VR file {} found, keeping {}", vrSourceFile.getAbsolutePath(), activeFile.getAbsolutePath());
      return false;
    }
    File parkedFile = getParkedDesktopFile(activeFile);
    File legacyBackup = new File(activeFile.getAbsolutePath() + LEGACY_BACKUP_SUFFIX);
    if (parkedFile.exists() || legacyBackup.exists()) {
      LOG.error("[VR file] Cannot swap in VR file for {}, a parked desktop file already exists.", activeFile.getAbsolutePath());
      return false;
    }

    LOG.info("[VR file] Swapping in {} for {}", vrSourceFile.getAbsolutePath(), activeFile.getAbsolutePath());
    addToJournal(activeFile, vrSourceFile);

    if (activeFile.exists() && !rename(activeFile, parkedFile)) {
      removeFromJournal(activeFile);
      return false;
    }

    try {
      FileUtils.copyFile(vrSourceFile, activeFile);
    }
    catch (IOException e) {
      LOG.error("[VR file] Failed to copy {} → {}: {}", vrSourceFile.getAbsolutePath(), activeFile.getAbsolutePath(), e.getMessage(), e);
      //roll back
      if (activeFile.exists() && !activeFile.delete()) {
        LOG.error("[VR file] Failed to delete incomplete copy {}", activeFile.getAbsolutePath());
      }
      if (parkedFile.exists() && !activeFile.exists()) {
        rename(parkedFile, activeFile);
      }
      if (!parkedFile.exists()) {
        removeFromJournal(activeFile);
      }
      return false;
    }

    LOG.info("[VR file] VR file is active for {}", activeFile.getAbsolutePath());
    return true;
  }

  /**
   * Reverts a swap: the active file is written back to its VR source and the desktop file is restored.
   * This also works when the active file has gone missing in the meantime.
   *
   * @return true if the desktop file is active afterwards
   */
  public synchronized boolean swapOut(@NonNull File activeFile) {
    String source = readJournal().get(activeFile.getAbsolutePath());
    if (source == null) {
      return restoreLegacyBackup(activeFile);
    }

    File vrSourceFile = new File(source);
    File parkedFile = getParkedDesktopFile(activeFile);
    LOG.info("[VR file] Swapping out VR file for {}", activeFile.getAbsolutePath());

    if (activeFile.exists()) {
      //keep the changes made during the VR session
      try {
        FileUtils.copyFile(activeFile, vrSourceFile);
        LOG.info("[VR file] Saved {} → {}", activeFile.getAbsolutePath(), vrSourceFile.getAbsolutePath());
      }
      catch (IOException e) {
        LOG.error("[VR file] Failed to save {} → {}, keeping the swap: {}", activeFile.getAbsolutePath(), vrSourceFile.getAbsolutePath(), e.getMessage(), e);
        return false;
      }
      if (!activeFile.delete()) {
        LOG.error("[VR file] Failed to delete {}, keeping the swap.", activeFile.getAbsolutePath());
        return false;
      }
    }

    if (parkedFile.exists() && !rename(parkedFile, activeFile)) {
      return false;
    }

    removeFromJournal(activeFile);
    LOG.info("[VR file] Desktop file is active for {}", activeFile.getAbsolutePath());
    return true;
  }

  /**
   * Writes new content of the VR file to the active file, if this VR file is currently swapped in.
   *
   * @return true if the active file has been updated
   */
  public synchronized boolean refresh(@NonNull File activeFile, @NonNull File vrSourceFile) {
    String source = readJournal().get(activeFile.getAbsolutePath());
    if (source == null || !new File(source).getAbsolutePath().equalsIgnoreCase(vrSourceFile.getAbsolutePath())) {
      return false;
    }
    try {
      FileUtils.copyFile(vrSourceFile, activeFile);
      LOG.info("[VR file] Updated active VR file {} from {}", activeFile.getAbsolutePath(), vrSourceFile.getAbsolutePath());
      return true;
    }
    catch (IOException e) {
      LOG.error("[VR file] Failed to update {}: {}", activeFile.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
  }

  public synchronized boolean isSwapped(@NonNull File activeFile) {
    return readJournal().containsKey(activeFile.getAbsolutePath());
  }

  /**
   * @return the VR file that is currently active for the given file, null if the desktop file is active
   */
  @Nullable
  public synchronized File getActiveSource(@NonNull File activeFile) {
    String source = readJournal().get(activeFile.getAbsolutePath());
    return source != null ? new File(source) : null;
  }

  @NonNull
  public synchronized List<File> getActiveSwaps() {
    List<File> result = new ArrayList<>();
    for (String path : readJournal().keySet()) {
      result.add(new File(path));
    }
    return result;
  }

  public synchronized void restoreAll() {
    List<File> activeSwaps = getActiveSwaps();
    if (!activeSwaps.isEmpty()) {
      LOG.info("[VR file] Restoring {} active VR file swap(s)", activeSwaps.size());
    }
    for (File activeFile : activeSwaps) {
      swapOut(activeFile);
    }
  }

  /**
   * Older versions renamed the desktop file to &lt;file&gt;.vr without a journal, the active VR copy is dropped.
   */
  private boolean restoreLegacyBackup(@NonNull File activeFile) {
    File legacyBackup = new File(activeFile.getAbsolutePath() + LEGACY_BACKUP_SUFFIX);
    if (!legacyBackup.exists()) {
      return false;
    }
    LOG.info("[VR file] Restoring legacy desktop backup {}", legacyBackup.getAbsolutePath());
    if (activeFile.exists() && !activeFile.delete()) {
      LOG.error("[VR file] Failed to delete {}", activeFile.getAbsolutePath());
      return false;
    }
    return rename(legacyBackup, activeFile);
  }

  private static boolean rename(@NonNull File from, @NonNull File to) {
    if (from.renameTo(to)) {
      LOG.info("[VR file] Renamed {} → {}", from.getAbsolutePath(), to.getAbsolutePath());
      return true;
    }
    LOG.error("[VR file] Failed to rename {} → {}", from.getAbsolutePath(), to.getAbsolutePath());
    return false;
  }

  //------------------------------------- Journal ---------------------------------------------------------------------

  @NonNull
  private Map<String, String> readJournal() {
    Map<String, String> entries = new LinkedHashMap<>();
    if (journalFile.exists()) {
      try {
        for (String line : FileUtils.readLines(journalFile, StandardCharsets.UTF_8)) {
          int index = line.indexOf(SEPARATOR);
          if (index > 0) {
            entries.put(line.substring(0, index).trim(), line.substring(index + 1).trim());
          }
        }
      }
      catch (IOException e) {
        LOG.error("[VR file] Failed to read swap journal {}: {}", journalFile.getAbsolutePath(), e.getMessage(), e);
      }
    }
    return entries;
  }

  private void addToJournal(@NonNull File activeFile, @NonNull File vrSourceFile) {
    Map<String, String> entries = readJournal();
    entries.put(activeFile.getAbsolutePath(), vrSourceFile.getAbsolutePath());
    writeJournal(entries);
  }

  private void removeFromJournal(@NonNull File activeFile) {
    Map<String, String> entries = readJournal();
    if (entries.remove(activeFile.getAbsolutePath()) != null) {
      writeJournal(entries);
    }
  }

  private void writeJournal(@NonNull Map<String, String> entries) {
    try {
      if (entries.isEmpty()) {
        if (journalFile.exists() && !journalFile.delete()) {
          LOG.error("[VR file] Failed to delete swap journal {}", journalFile.getAbsolutePath());
        }
        return;
      }
      List<String> lines = new ArrayList<>();
      entries.forEach((k, v) -> lines.add(k + SEPARATOR + v));
      FileUtils.writeLines(journalFile, StandardCharsets.UTF_8.name(), lines);
    }
    catch (IOException e) {
      LOG.error("[VR file] Failed to write swap journal {}: {}", journalFile.getAbsolutePath(), e.getMessage(), e);
    }
  }
}
