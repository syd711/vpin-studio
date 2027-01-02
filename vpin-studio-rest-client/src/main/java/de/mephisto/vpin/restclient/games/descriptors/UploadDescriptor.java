package de.mephisto.vpin.restclient.games.descriptors;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

public class UploadDescriptor {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private UploadType uploadType;
  private String tempFilename;
  private String originalUploadedFileName;
  private String error;
  /** the upload has been installed, but may not work as expected */
  private String warning;
  private int gameId;
  private int emulatorId;
  private boolean folderBasedImport;
  private boolean autoFill;
  private String subfolderName;
  /**
   * True if the subfolder name was not chosen for this table file, e.g. the VPS name: other versions of the table have the
   * same one, so a new folder with a unique name is created if it already exists.
   */
  private boolean uniqueSubfolder;
  /**
   * The VPS table to link a new table with, null if the server should match it.
   */
  private String vpsTableId;
  /**
   * The version of {@link #vpsTableId} to link a new table with, null if the server should match it.
   */
  private String vpsVersionId;
  private MultipartFile file;
  private String rom;
  private boolean async;
  private String patchVersion;

  /**
   * Whether the medias folder of a table archive (VPX 10.8.1 layout) is also copied into the media folders of the
   * frontend. The table folder always gets it.
   */
  private boolean importMedias = true;

  /**
   * Whether the ROM, NVRAM, ... of the shared VPinMAME folder are copied next to the table, null to use the server setting,
   * see {@link de.mephisto.vpin.restclient.preferences.ServerSettings#isCopySharedRomFiles()}.
   */
  @Nullable
  private Boolean copySharedRomFiles;

  /**
   * Whether a replaced table keeps its .ini and .nix files, the ones of the upload are only installed if it has none.
   */
  private boolean keepTableSettings = false;

  private boolean backupRestoreMode = false;

  private List<String> excludedFiles = new ArrayList<>();
  private List<String> excludedFolders = new ArrayList<>();
  private List<String> enablePlugins = new ArrayList<>();

  private final List<File> tempFiles = new ArrayList<>();

  @Nullable
  public Boolean getCopySharedRomFiles() {
    return copySharedRomFiles;
  }

  public void setCopySharedRomFiles(@Nullable Boolean copySharedRomFiles) {
    this.copySharedRomFiles = copySharedRomFiles;
  }

  public boolean isImportMedias() {
    return importMedias;
  }

  public void setImportMedias(boolean importMedias) {
    this.importMedias = importMedias;
  }

  public boolean isKeepTableSettings() {
    return keepTableSettings;
  }

  public void setKeepTableSettings(boolean keepTableSettings) {
    this.keepTableSettings = keepTableSettings;
  }

  public boolean isBackupRestoreMode() {
    return backupRestoreMode;
  }

  public void setBackupRestoreMode(boolean backupRestoreMode) {
    this.backupRestoreMode = backupRestoreMode;
  }

  public String getPatchVersion() {
    return patchVersion;
  }

  public void setPatchVersion(String patchVersion) {
    this.patchVersion = patchVersion;
  }

  public boolean isAsync() {
    return async;
  }

  public void setAsync(boolean async) {
    this.async = async;
  }

  @JsonIgnore
  public List<File> getTempFiles() {
    return tempFiles;
  }

  public void upload() throws Exception {
    String name = FilenameUtils.getBaseName(getOriginalUploadFileName());
    //temp filenames must be larger 3 chars
    if (name.length() < 3) {
      name = name + "_temp";
    }
    String suffix = FilenameUtils.getExtension(getOriginalUploadFileName());
    File uploadTempFile = File.createTempFile(name, "." + suffix);

    setTempFilename(uploadTempFile.getAbsolutePath());

    try {
      if (uploadTempFile.exists() && !uploadTempFile.delete()) {
        throw new UnsupportedOperationException("Failed to delete existing target file " + uploadTempFile.getAbsolutePath());
      }

      BufferedInputStream in = new BufferedInputStream(file.getInputStream());
      FileOutputStream fileOutputStream = new FileOutputStream(uploadTempFile);
      IOUtils.copy(in, fileOutputStream);
      in.close();
      fileOutputStream.close();
      LOG.info("Written uploaded file: " + uploadTempFile.getAbsolutePath());
    }
    catch (Exception e) {
      LOG.error("Failed to store asset: " + e.getMessage(), e);
      throw e;
    }
  }

  public void finalizeUpload() {
    File tempFile = new File(getTempFilename());
    if (!isBackupRestoreMode() && tempFile.exists() && !isAsync()) {
      if (tempFile.delete()) {
        LOG.info("Finalized upload, deleted \"" + tempFile.getAbsolutePath() + "\"");
      }
      else {
        LOG.error("Finalizing upload failed, could not delete \"" + tempFile.getAbsolutePath() + "\"");
      }
    }

    for (File temp : getTempFiles()) {
      if (temp.exists()) {
        if (temp.delete()) {
          LOG.info("Finalized upload, deleted \"" + temp.getAbsolutePath() + "\"");
        }
        else {
          LOG.error("Finalizing upload failed, could not delete \"" + temp.getAbsolutePath() + "\"");
        }
      }
    }
  }

  public boolean isFileAsset(AssetType assetType) {
    String suffix = FilenameUtils.getExtension(originalUploadedFileName);
    if (AssetType.DIRECTB2S.equals(assetType)) {
      return BackglassFileType.isBackglassExtension(suffix);
    }
    return suffix.equalsIgnoreCase(assetType.name().toLowerCase());
  }

  /**
   * The VPX plugins that are enabled in the VPinballX.ini of the emulator before the table is installed.
   */
  public List<String> getEnablePlugins() {
    return enablePlugins;
  }

  public void setEnablePlugins(List<String> enablePlugins) {
    this.enablePlugins = enablePlugins;
  }

  /**
   * @return true if an existing table is replaced or cloned by an upload: its NVRAM and .cfg files are kept then. A restored
   * backup replaces them.
   */
  @JsonIgnore
  public boolean isKeepTableState() {
    return !backupRestoreMode && (UploadType.uploadAndReplace.equals(uploadType) || UploadType.uploadAndClone.equals(uploadType));
  }

  public List<String> getExcludedFiles() {
    return excludedFiles;
  }

  public void setExcludedFiles(List<String> excludedFiles) {
    this.excludedFiles = excludedFiles;
  }

  public List<String> getExcludedFolders() {
    return excludedFolders;
  }

  public void setExcludedFolders(List<String> excludedFolders) {
    this.excludedFolders = excludedFolders;
  }

  public boolean isExcluded(@Nullable String path) {
    if (path == null) {
      return true;
    }
    return excludedFiles.contains(path) || excludedFolders.contains(path);
  }

  @JsonIgnore
  public MultipartFile getFile() {
    return file;
  }

  public void setFile(MultipartFile file) {
    this.file = file;
    this.originalUploadedFileName = file.getOriginalFilename();
  }

  public String getRom() {
    return rom;
  }

  public void setRom(String rom) {
    this.rom = rom;
  }

  public boolean isUniqueSubfolder() {
    return uniqueSubfolder;
  }

  public void setUniqueSubfolder(boolean uniqueSubfolder) {
    this.uniqueSubfolder = uniqueSubfolder;
  }

  public String getVpsVersionId() {
    return vpsVersionId;
  }

  public void setVpsVersionId(String vpsVersionId) {
    this.vpsVersionId = vpsVersionId;
  }

  public String getVpsTableId() {
    return vpsTableId;
  }

  public void setVpsTableId(String vpsTableId) {
    this.vpsTableId = vpsTableId;
  }

  public String getSubfolderName() {
    return subfolderName;
  }

  public void setSubfolderName(String subfolderName) {
    this.subfolderName = subfolderName;
  }

  public boolean isAutoFill() {
    return autoFill;
  }

  public void setAutoFill(boolean autoFill) {
    this.autoFill = autoFill;
  }

  public boolean isFolderBasedImport() {
    return folderBasedImport;
  }

  public void setFolderBasedImport(boolean folderBasedImport) {
    this.folderBasedImport = folderBasedImport;
  }

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public String getOriginalUploadFileName() {
    return originalUploadedFileName;
  }

  public void setOriginalUploadFileName(String originalUploadedFileName) {
    this.originalUploadedFileName = originalUploadedFileName;
  }

  public String getError() {
    return error;
  }

  public void setError(String error) {
    this.error = error;
  }

  public String getWarning() {
    return warning;
  }

  public void setWarning(String warning) {
    this.warning = warning;
  }

  public UploadType getUploadType() {
    return uploadType;
  }

  public void setUploadType(UploadType uploadType) {
    this.uploadType = uploadType;
  }

  public String getTempFilename() {
    return tempFilename;
  }

  public void setTempFilename(String tempFilename) {
    this.tempFilename = tempFilename;
  }
}
