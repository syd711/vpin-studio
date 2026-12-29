package de.mephisto.vpin.restclient.emulators;

import de.mephisto.vpin.restclient.vpx.VpxBuild;
import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.validation.GameEmulatorValidationCode;
import de.mephisto.vpin.restclient.validation.ValidationState;

import java.util.ArrayList;
import java.util.List;

public class GameEmulatorRepresentation {
  private EmulatorType type;
  private String safeName;
  private String name;
  private String description;
  private String installationDirectory;
  private String gamesDirectory;
  private String mediaDirectory;
  private String romDirectory;
  /**
   * The VPinMAME roms folder that applies if no romDirectory is configured. Display only, never persisted.
   */
  private String defaultRomDirectory;
  /**
   * The server keeps roms, nvram and cfg files next to each table (Linux standalone installs without a
   * VPinMAME folder). Uploads of these assets need a table then instead of an emulator.
   */
  private boolean perTableFileStructure;
  /**
   * The file version of the emulator executable, e.g. "10.8.1.3788" for VPX, null if unknown.
   */
  private String emulatorVersion;
  /**
   * The build of the VPX installation, which decides about the matching release artifact, null if unknown.
   */
  private VpxBuild vpxBuild;
  /**
   * True if tables can be stored in the VPX 10.8.1 per table file layout (VPX 10.8.1 or newer, or a standalone
   * installation). Tables moved to such an emulator get their own folder holding all their files.
   */
  private boolean perTableFileStructureSupported;
  /**
   * The id of the emulator the installer creates in Standalone mode, it can't be deleted
   */
  public static final int STANDALONE_DEFAULT_ID = 1;

  private int id = -1;
  private boolean enabled;
  private String keepDisplays;

  private String exeName;
  private String exeParameters;
  private String gameExt;

  private GameEmulatorScript launchScript;
  private GameEmulatorScript exitScript;

  public String[] vpsEmulatorFeatures;

  private List<ValidationState> validationStates = new ArrayList<>();

  public List<ValidationState> getValidationStates() {
    return validationStates;
  }

  public void setValidationStates(List<ValidationState> validationStates) {
    this.validationStates = validationStates;
  }

  public String getKeepDisplays() {
    return keepDisplays;
  }

  public void setKeepDisplays(String keepDisplays) {
    this.keepDisplays = keepDisplays;
  }

  public String getGameExt() {
    return gameExt;
  }

  public void setGameExt(String gameExt) {
    this.gameExt = gameExt;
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

  public boolean isFpEmulator() {
    return type.isFpEmulator();
  }

  public boolean isFxEmulator() {
    return type.isZenEmulator();
  }
  public boolean isZaccariaEmulator() {
    return type.isZaccariaEmulator();
  }

  public boolean isVpxEmulator() {
    return type.isVpxEmulator();
  }

  /**
   * VPX 10.9 shows the backglasses with its B2S plugin instead of the B2S server, which only knows a few of the
   * B2S settings (grill, dual mode, LED type).
   *
   * @return true for a VPX emulator of version 10.9 or newer
   */
  @JsonIgnore
  public boolean isB2SPluginEmulator() {
    return isVpxEmulator() && isVersionAtLeast(emulatorVersion, 10, 9);
  }

  /**
   * @return true for a VPX emulator of version 10.9 or newer
   */
  @JsonIgnore
  public boolean isVpx109Emulator() {
    return isVpxEmulator() && isVersionAtLeast(emulatorVersion, 10, 9);
  }

  /**
   * The other validation issues, e.g. an empty tables folder or wrong ini values, don't affect the installation itself.
   *
   * @return true if the installation folder is not set or does not exist
   */
  @JsonIgnore
  public boolean isInstallationMissing() {
    return validationStates != null && validationStates.stream()
        .anyMatch(s -> s.getCode() == GameEmulatorValidationCode.CODE_NO_INSTALLATION_DIRECTORY);
  }

  /**
   * Visual Pinball 9 has no VPinballX.ini and is not updated by the VPX component. The component manager also only lists
   * emulators with an existing installation folder.
   *
   * @return true if the component manager can manage the installation of this emulator
   */
  @JsonIgnore
  public boolean isManagedByComponentManager() {
    return EmulatorType.VisualPinball.equals(type) && installationDirectory != null && !installationDirectory.isEmpty() && !isInstallationMissing();
  }

  static boolean isVersionAtLeast(String version, int major, int minor) {
    if (version == null || version.isBlank()) {
      return false;
    }
    String[] segments = version.trim().split("\\.");
    try {
      int vMajor = Integer.parseInt(segments[0].replaceAll("\\D.*", ""));
      int vMinor = segments.length > 1 ? Integer.parseInt(segments[1].replaceAll("\\D.*", "")) : 0;
      return vMajor > major || (vMajor == major && vMinor >= minor);
    }
    catch (NumberFormatException e) {
      return false;
    }
  }
  public boolean isMameEmulator() {
    return type.isMameEmulator();
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getSafeName() {
    return safeName;
  }

  public void setSafeName(String safeName) {
    this.safeName = safeName;
  }

  public EmulatorType getType() {
    return type;
  }

  public void setType(EmulatorType type) {
    this.type = type;
  }
  
  public String getMediaDirectory() {
    return mediaDirectory;
  }

  public void setMediaDirectory(String mediaDirectory) {
    this.mediaDirectory = mediaDirectory;
  }

  public String getExeName() {
    return exeName;
  }

  public void setExeName(String exeName) {
    this.exeName = exeName;
  }

  public String getExeParameters() {
    return exeParameters;
  }

  public void setExeParameters(String exeParameters) {
    this.exeParameters = exeParameters;
  }

  public String getInstallationDirectory() {
    return installationDirectory;
  }

  public void setInstallationDirectory(String installationDirectory) {
    this.installationDirectory = installationDirectory;
  }

  public String getGamesDirectory() {
    return gamesDirectory;
  }

  public void setGamesDirectory(String gamesDirectory) {
    this.gamesDirectory = gamesDirectory;
  }

  public int getId() {
    return id;
  }

  public void setId(int id) {
    this.id = id;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String[] getVpsEmulatorFeatures() {
    return vpsEmulatorFeatures;
  }

  public void setVpsEmulatorFeatures(String[] vpsEmulatorFeatures) {
    this.vpsEmulatorFeatures = vpsEmulatorFeatures;
  } 

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof GameEmulatorRepresentation)) return false;

    GameEmulatorRepresentation that = (GameEmulatorRepresentation) o;

    return id == that.id;
  }

  @Override
  public int hashCode() {
    return id;
  }

  @Override
  public String toString() {
    return this.name;
  }
}
