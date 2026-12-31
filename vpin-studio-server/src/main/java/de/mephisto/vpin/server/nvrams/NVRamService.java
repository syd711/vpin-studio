package de.mephisto.vpin.server.nvrams;

import com.google.common.annotations.VisibleForTesting;
import de.mephisto.vpin.commons.SystemInfo;
import de.mephisto.vpin.restclient.highscores.NVRamList;
import de.mephisto.vpin.server.system.SystemService;
import net.nvrams.mapping.map.NVRamMapParser;
import net.nvrams.mapping.spike.Spike2RankedScores;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.Arrays;
import java.util.Locale;

/**
 * @see de.mephisto.vpin.server.ServerUpdatePreProcessing
 */
@Service
public class NVRamService {
  private final static Logger LOG = LoggerFactory.getLogger(NVRamService.class);

  @Autowired
  private SystemService systemService;

  private NVRamMapParser mapParser;

  public NVRamList getResettedNVRams() {
    NVRamList result = new NVRamList();
    File nvRamsFolder = systemService.getResettedNVRamsFolder();
    if (nvRamsFolder.exists()) {
      File[] nvramFiles = nvRamsFolder.listFiles((dir, name) -> name.endsWith(".nv"));
      if (nvramFiles != null) {
        Arrays.stream(nvramFiles).forEach(file -> result.getEntries().add(FilenameUtils.getBaseName(file.getName())));
      }
    }
    return result;
  }

  public boolean copyResettedNvRam(File nvRamFile) {
    try {
      File resettedNvRam = new File(systemService.getResettedNVRamsFolder(), nvRamFile.getName());
      if (resettedNvRam.exists()) {
        FileUtils.copyFile(resettedNvRam, nvRamFile);
        LOG.info("Copied resetted nvram file \"{}\" to \"{}\"", resettedNvRam.getAbsolutePath(), nvRamFile.getAbsolutePath());
        return true;
      }
    } catch (IOException e) {
      LOG.error("Failed to copy resetted nvram file {}: {}", nvRamFile.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
    return true;
  }

  /**
   * Whether the scores of the nvram file can be reset without changing the settings of the ROM. This requires a resetted
   * nvram file and a map with checksum protected scores for most ROMs.
   * Supported SPIKE-2 ROMs use a validated template-free zero reset.
   */
  public boolean isScoresOnlyResetSupported(@NonNull File nvRamFile) {
    try {
      createNvRamWithResettedScores(nvRamFile, Files.readAllBytes(nvRamFile.toPath()));
      return true;
    }
    catch (IOException e) {
      LOG.info("The scores of {} can't be reset separately: {}", nvRamFile.getAbsolutePath(), e.getMessage());
      return false;
    }
  }

  /**
   * Resets ranked scores, preserving the other contents. For supported SPIKE-2
   * ROMs the scores become zero; other ROMs keep the existing template behavior.
   */
  public boolean resetScoresOnly(@NonNull File nvRamFile) {
    Path target = nvRamFile.toPath();
    Path temp = null;
    try {
      byte[] current = Files.readAllBytes(target);
      byte[] reset = createNvRamWithResettedScores(nvRamFile, current);
      temp = Files.createTempFile(target.toAbsolutePath().getParent(), ".scores-", ".tmp");
      Files.write(temp, reset);
      if (!Arrays.equals(current, Files.readAllBytes(target)) || !Arrays.equals(reset, Files.readAllBytes(temp))) {
        throw new IOException("NVRAM changed during score reset");
      }
      // A POSIX temporary file is normally owner-only. Keep the access mode of the original NVRAM.
      if (Files.getFileAttributeView(target, PosixFileAttributeView.class) != null) {
        Files.setPosixFilePermissions(temp, Files.getPosixFilePermissions(target));
      }
      Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      LOG.info("Resetted the scores of nvram file {}", nvRamFile.getAbsolutePath());
      return true;
    }
    catch (IOException e) {
      LOG.error("Failed to reset the scores of nvram file {}: {}", nvRamFile.getAbsolutePath(), e.getMessage(), e);
      return false;
    }
    finally {
      if (temp != null) {
        FileUtils.deleteQuietly(temp.toFile());
      }
    }
  }

  private byte[] createNvRamWithResettedScores(@NonNull File nvRamFile, byte[] current) throws IOException {
    // "<rom> v<NVOffset>.nv" is another file of the same ROM
    String rom = FilenameUtils.getBaseName(nvRamFile.getName()).replaceFirst(" v\\d+$", "").toLowerCase(Locale.ROOT);
    if (Spike2RankedScores.isSupportedRom(rom)) {
      return Spike2RankedScores.resetScores(rom, current);
    }
    File resettedNvRam = new File(systemService.getResettedNVRamsFolder(), rom + ".nv");
    if (!resettedNvRam.exists()) {
      throw new IOException("No resetted nvram file found for ROM " + rom);
    }
    byte[] resetted = Files.readAllBytes(resettedNvRam.toPath());
    synchronized (this) {
      if (mapParser == null) {
        mapParser = new NVRamMapParser(SystemInfo.RESOURCES + "maps/");
      }
      return mapParser.resetScores(rom, current, resetted);
    }
  }

  @VisibleForTesting
  void setMapParser(@NonNull NVRamMapParser mapParser) {
    this.mapParser = mapParser;
  }
}
