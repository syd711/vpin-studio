package de.mephisto.vpin.server.dmd;

import de.mephisto.vpin.restclient.components.ComponentSummary;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.dmd.DMDPackage;
import de.mephisto.vpin.restclient.dmd.DMDPackageTypes;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.SystemUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.validation.GameValidationCode;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 *
 */
@Service
public class DMDService implements InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(DMDService.class);

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  /**
   * Returns the DMD project folder of the game, or null if the configured project folder does not
   * resolve to a real subfolder of the table folder (e.g. ".", "..", empty or absolute paths).
   */
  @Nullable
  public File getDmdFolder(Game game) {
    String projectFolder = game.getDMDProjectFolder();
    if (StringUtils.isBlank(projectFolder)) {
      return null;
    }
    File tablesFolder = game.getGameFile().getParentFile();
    File dmdFolder = new File(tablesFolder, projectFolder);
    if (!FileUtils.isStrictlyBelow(tablesFolder, dmdFolder)) {
      LOG.warn("Ignoring invalid DMD project folder \"{}\" of {}, it is not a subfolder of \"{}\"", projectFolder, game, tablesFolder.getAbsolutePath());
      return null;
    }
    return dmdFolder;
  }


  public boolean delete(@NonNull Game game) {
    try {
      DMDPackage dmdPackage = getDMDPackage(game);
      if (dmdPackage != null && dmdPackage.isValid()) {
        File dir = getDmdFolder(game);
        if (dir != null && dir.exists()) {
          if (!isDeletableDmdFolder(game, dir)) {
            return false;
          }
          return SystemUtil.deleteFileOrFolder(dir);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to delete DMD directory for {}: {}", game, e.getMessage(), e);
    }
    return false;
  }

  /**
   * Final safety check before a DMD folder is deleted: it must be a folder strictly below the folder of the
   * table file and must not contain any table files (e.g. the folder of another table).
   */
  private boolean isDeletableDmdFolder(@NonNull Game game, @NonNull File dir) {
    File tableFolder = game.getGameFile().getParentFile();
    if (!dir.isDirectory() || !FileUtils.isStrictlyBelow(tableFolder, dir)) {
      LOG.error("Refusing to delete DMD folder \"{}\" of {}, it is not a subfolder of \"{}\"", dir.getAbsolutePath(), game, tableFolder.getAbsolutePath());
      return false;
    }
    try (Stream<Path> walk = Files.walk(dir.toPath())) {
      if (walk.anyMatch(p -> Strings.CI.endsWith(p.getFileName().toString(), ".vpx"))) {
        LOG.error("Refusing to delete DMD folder \"{}\" of {}, it contains table files", dir.getAbsolutePath(), game);
        return false;
      }
    }
    catch (IOException e) {
      LOG.error("Refusing to delete DMD folder \"{}\" of {}, failed to check its content: {}", dir.getAbsolutePath(), game, e.getMessage());
      return false;
    }
    return true;
  }

  @Nullable
  public DMDPackage getDMDPackage(@NonNull Game game) {
    if (game.getDMDType() != null && !DMDPackageTypes.Standard.equals(game.getDMDType())) {
      DMDPackage dmdPackage = new DMDPackage();
      dmdPackage.setDmdPackageTypes(game.getDMDType());

      File dmdFolder = getDmdFolder(game);
      if (dmdFolder != null) {
        dmdPackage.setName(game.getDMDProjectFolder());

        if (dmdFolder.exists()) {
          dmdPackage.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(dmdFolder.lastModified()), ZoneId.systemDefault()));
          try {
            Path base = dmdFolder.toPath();
            List<File> dmdFiles = Files.walk(base)
                .filter(Files::isRegularFile)
                .map(Path::toFile)
                .collect(Collectors.toList());
            if (!dmdFiles.isEmpty()) {
              dmdPackage.setFiles(dmdFiles.stream()
                  .map(f -> base.relativize(f.toPath()).toString())
                  .collect(Collectors.toList()));
              dmdFiles.forEach(f -> dmdPackage.setSize(dmdPackage.getSize() + f.length()));
            }
          }
          catch (IOException e) {
            LOG.error("Failed to list DMD files for {}: {}", game, e.getMessage(), e);
          }
        }
        else {
          ValidationState st = new ValidationState();
          st.setCode(GameValidationCode.CODE_NO_DMDFOLDER);
          st.setOptions(List.of(game.getDMDProjectFolder()));
          dmdPackage.getValidationStates().add(st);
        }
        return dmdPackage;
      }
    }
    return null;
  }

  /**
   * @return the error message if the package was not installed, null otherwise
   */
  @Nullable
  public String installDMDPackage(@NonNull File archive, UploaderAnalysis analysis, @NonNull Game game) {
    File tableFolder = game.getGameFile().getParentFile();
    File dmdFolder = StringUtils.isNotBlank(game.getDMDProjectFolder()) ? getDmdFolder(game) :
        analysis.getDMDInstallPath() != null ? new File(tableFolder, analysis.getDMDInstallPath()) :
            null;

    if (dmdFolder == null || !FileUtils.isStrictlyBelow(tableFolder, dmdFolder)) {
      LOG.error("Skipped DMD extraction for {}, there is no valid DMD folder in the table script or the archive.", game);
      return ServerMessages.msg("upload.error.dmd_no_folder");
    }
    if (!PackageUtil.unpackTargetFolder(archive, dmdFolder, analysis.getDMDPath(), Collections.emptyList(), null)) {
      return ServerMessages.msg("upload.error.dmd_failed");
    }
    return null;
  }

  public ComponentSummary getFreezySummary() {
    Set<File> iniFiles = dmdDeviceIniService.getDmdDeviceIniFiles();
    if (iniFiles.size() <= 1) {
      return FreezySummarizer.summarizeFreezy(iniFiles.isEmpty() ? vPinMameService.getDmdDeviceIni() : iniFiles.iterator().next());
    }

    // emulators with their own VPinMAME folder: list the settings of every file below its path
    ComponentSummary result = new ComponentSummary();
    result.setType(ComponentType.freezy);
    for (File iniFile : iniFiles) {
      ComponentSummary summary = FreezySummarizer.summarizeFreezy(iniFile);
      result.addEntry(DMDDeviceIniService.DMD_DEVICE_INI, iniFile.getAbsolutePath());
      result.getEntries().addAll(summary.getEntries());
      if (summary.getError() != null) {
        result.setError(summary.getError());
      }
    }
    return result;
  }

  @Override
  public void afterPropertiesSet() {
  }
}
