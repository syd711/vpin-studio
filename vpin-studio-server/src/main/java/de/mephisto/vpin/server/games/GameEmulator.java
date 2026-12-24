package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.vpx.VpxBuild;
import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.connectors.vps.model.VpsFeatures;
import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.validation.ValidationState;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class GameEmulator {
  private final static String VPREG_STG = "VPReg.stg";

  private EmulatorType type;
  /**
   * The internal folder name, not used for display
   */
  private String safeName;
  private String name;
  private String description;
  private String installationDirectory;
  private String gamesDirectory;
  private String mediaDirectory;
  private String backglassDirectory;

  private String mameDirectory;
  private String romDirectory;
  /**
   * The VPinMAME roms folder that applies if no romDirectory is configured. Display only, never persisted.
   */
  private String defaultRomDirectory;
  /**
   * PinMAME files (roms, nvram, cfg) live next to each table instead of in a shared VPinMAME folder,
   * see FolderLookupService. Uploads of these assets need a table then, not an emulator.
   */
  private boolean perTableFileStructure;
  /**
   * The file version of the emulator executable, e.g. "10.8.1.3788" for VPX, null if unknown (always on non-Windows platforms).
   */
  private String emulatorVersion;
  /**
   * The build of the VPX installation, null if unknown.
   */
  private VpxBuild vpxBuild;
  /**
   * True if tables can be stored in the VPX 10.8.1 per table file layout, i.e. VPX 10.8.1 or newer, or a standalone
   * installation that always uses this layout.
   */
  private boolean perTableFileStructureSupported;

  private String keepDisplays;

  private int id;
  private boolean enabled;

  private String exeName;
  private String exeParameters;
  private String gameExt;
  private List<String> gameExtensions = new ArrayList<>();

  private GameEmulatorScript launchScript = new GameEmulatorScript();
  private GameEmulatorScript exitScript = new GameEmulatorScript();

  private List<ValidationState> validationStates = new ArrayList<>();

  public List<ValidationState> getValidationStates() {
    return validationStates;
  }

  public void setValidationStates(List<ValidationState> validationStates) {
    this.validationStates = validationStates;
  }

  /**
   * optional database name, used by pinballY for instance
   */
  private String database;

  public String getDatabase() {
    return database;
  }

  public void setDatabase(String database) {
    this.database = database;
  }

  public String getBackglassDirectory() {
    if(backglassDirectory == null) {
      return getGamesDirectory();
    }
    return backglassDirectory;
  }

  public void setBackglassDirectory(String backglassDirectory) {
    this.backglassDirectory = backglassDirectory;
  }

  public void setType(EmulatorType type) {
    this.type = type;
  }

  public String getKeepDisplays() {
    return keepDisplays;
  }

  public void setKeepDisplays(String keepDisplays) {
    this.keepDisplays = keepDisplays;
  }

  public void setSafeName(String safeName) {
    this.safeName = safeName;
  }

  public void setName(String name) {
    this.name = name;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public void setInstallationDirectory(String installationDirectory) {
    this.installationDirectory = installationDirectory;
  }

  public void setGamesDirectory(String gamesDirectory) {
    this.gamesDirectory = gamesDirectory;
  }

  public void setMediaDirectory(String mediaDirectory) {
    this.mediaDirectory = mediaDirectory;
  }

  public void setId(int id) {
    this.id = id;
  }

  public void setExeName(String exeName) {
    this.exeName = exeName;
  }

  public void setExeParameters(String exeParameters) {
    this.exeParameters = exeParameters;
  }

  /**
   * The raw frontend value is kept as is, so that saving the emulator does not change the frontend setting.
   * Popper allows a list here (e.g. "vpx,bat"); file name lookups must use {@link #getGameExtensions()}.
   */
  public void setGameExt(String gameExt) {
    this.gameExt = gameExt;
    this.gameExtensions = parseGameExtensions(gameExt);
  }

  /**
   * All extensions of the frontend value, cleaned up: " .vpx " becomes "vpx", "vpx,bat" becomes [vpx, bat].
   */
  @JsonIgnore
  @NonNull
  public List<String> getGameExtensions() {
    return gameExtensions;
  }

  /**
   * The first extension of the frontend value, or an empty string.
   */
  @JsonIgnore
  @NonNull
  public String getPrimaryGameExt() {
    return gameExtensions.isEmpty() ? "" : gameExtensions.getFirst();
  }

  /**
   * True if the file name ends with one of the game extensions (case-insensitive).
   */
  public boolean isGameFile(@Nullable String fileName) {
    if (fileName == null) {
      return false;
    }
    String ext = FilenameUtils.getExtension(fileName);
    return gameExtensions.stream().anyMatch(e -> e.equalsIgnoreCase(ext));
  }

  @NonNull
  static List<String> parseGameExtensions(@Nullable String gameExt) {
    List<String> result = new ArrayList<>();
    if (gameExt == null) {
      return result;
    }
    for (String part : gameExt.split("[,;|\\s]+")) {
      String ext = StringUtils.stripStart(part.trim(), ".*").trim();
      if (!ext.isEmpty() && result.stream().noneMatch(ext::equalsIgnoreCase)) {
        result.add(ext);
      }
    }
    return result;
  }

  public EmulatorType getType() {
    return type;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public GameEmulatorScript getLaunchScript() {
    return launchScript;
  }

  public void setLaunchScript(GameEmulatorScript launchScript) {
    this.launchScript = launchScript;
  }

  public GameEmulatorScript getExitScript() {
    return exitScript;
  }

  public void setExitScript(GameEmulatorScript exitScript) {
    this.exitScript = exitScript;
  }

  @JsonIgnore
  public boolean isVpxEmulator() {
    return type.isVpxEmulator();
  }

  @JsonIgnore
  public boolean isFpEmulator() {
    return type.isFpEmulator();
  }

  @JsonIgnore
  public boolean isZenEmulator() {
    return type.isZenEmulator();
  }

  @JsonIgnore
  public boolean isPupGameImportSupported() {
    return type.isPupGameImportSupported();
  }

  @JsonIgnore
  public boolean isZaccariaEmulator() {
    return type.isZaccariaEmulator();
  }

  @JsonIgnore
  public boolean isMameEmulator() {
    return type.isMameEmulator();
  }

  @JsonIgnore
  public boolean isOtherEmulator() {
    return type.isOther();
  }

  public String getGameFileName(@NonNull File file) {
    return file.getAbsolutePath().substring(getGamesFolder().getAbsolutePath().length() + 1);
  }

  public String getGameExt() {
    return gameExt;
  }

  public String getMediaDirectory() {
    return mediaDirectory;
  }

  public String getMameDirectory() {
    return mameDirectory;
  }

  public void setMameDirectory(String mameDirectory) {
    this.mameDirectory = mameDirectory;
  }

  public String getEmulatorVersion() {
    return emulatorVersion;
  }

  public VpxBuild getVpxBuild() {
    return vpxBuild;
  }

  public void setVpxBuild(VpxBuild vpxBuild) {
    this.vpxBuild = vpxBuild;
  }

  public void setEmulatorVersion(String emulatorVersion) {
    this.emulatorVersion = emulatorVersion;
  }

  public boolean isPerTableFileStructureSupported() {
    return perTableFileStructureSupported;
  }

  public void setPerTableFileStructureSupported(boolean perTableFileStructureSupported) {
    this.perTableFileStructureSupported = perTableFileStructureSupported;
  }

  public boolean isPerTableFileStructure() {
    return perTableFileStructure;
  }

  public void setPerTableFileStructure(boolean perTableFileStructure) {
    this.perTableFileStructure = perTableFileStructure;
  }

  public String getInstallationDirectory() {
    return installationDirectory;
  }

  public String getRomDirectory() {
    return romDirectory;
  }

  public void setRomDirectory(String romDirectory) {
    this.romDirectory = romDirectory;
  }

  public String getDefaultRomDirectory() {
    return defaultRomDirectory;
  }

  public void setDefaultRomDirectory(String defaultRomDirectory) {
    this.defaultRomDirectory = defaultRomDirectory;
  }

  @Nullable
  public String getGamesDirectory() {
    return gamesDirectory;
  }

  public String getSafeName() {
    return safeName;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public String getExeName() {
    return exeName;
  }

  public int getId() {
    return id;
  }

  public boolean isValid() {
    return !StringUtils.isEmpty(installationDirectory) && getInstallationFolder().exists();
  }

  @Nullable
  @JsonIgnore
  public File getExe() {
    if (exeName != null) {
      File exe = new File(exeName);
      // a launcher outside the installation folder is stored with its absolute path
      return exe.isAbsolute() ? exe : new File(getInstallationFolder(), exeName);
    }
    return null;
  }

  public String getExeParameters() {
    return exeParameters;
  }

  @NonNull
  @JsonIgnore
  public File getMameFolder() {
    String dir = getMameDirectory();
    if (!StringUtils.isEmpty(dir)) {
      return new File(dir);
    }
    return new File("./");
  }

  @NonNull
  @JsonIgnore
  public File getInstallationFolder() {
    if (!StringUtils.isEmpty(installationDirectory)) {
      return new File(installationDirectory);
    }
    return new File("./");
  }

  @NonNull
  @JsonIgnore
  public File getGamesFolder() {
    if (getGamesDirectory() != null) {
      return new File(getGamesDirectory());
    }
    return new File("./");
  }

  @Nullable
  @JsonIgnore
  public File getTableBackupsFolder() {
    if (isVpxEmulator() && !StringUtils.isEmpty(getGamesDirectory())) {
      return new File(new File(getGamesDirectory()).getParentFile(), "Tables (Backups)/");
    }
    return null;
  }


  public String[] getVpsEmulatorFeatures() {
    if (this.type != null) {
      switch (this.type) {
        case VisualPinball9: {
          return new String[]{VpsFeatures.VP9};
        }
        case VisualPinball: {
          return new String[]{VpsFeatures.VPX};
        }
        case FuturePinball: {
          return new String[]{VpsFeatures.FP};
        }
        case ZenFX: {
          return new String[]{VpsFeatures.FX, VpsFeatures.FX2, VpsFeatures.FX3};
        }
        case ZenFX2: {
          return new String[]{VpsFeatures.FX, VpsFeatures.FX2, VpsFeatures.FX3};
        }
        case ZenFX3: {
          return new String[]{VpsFeatures.FX, VpsFeatures.FX2, VpsFeatures.FX3};
        }
        case PinballM: {
          return new String[]{VpsFeatures.FX, VpsFeatures.FX2, VpsFeatures.FX3};
        }
        case Zaccaria: {
          return new String[]{VpsFeatures.Zaccaria};
        }
      }
    }
    return new String[]{VpsFeatures.VPX};
  }


  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof GameEmulator)) return false;

    GameEmulator that = (GameEmulator) o;

    return id == that.id;
  }

  @Override
  public int hashCode() {
    return id;
  }

  @Override
  public String toString() {
    return "\"" + this.name + "\" (ID: " + this.id + "/" + this.safeName + " [" + gamesDirectory + "])";
  }
}
