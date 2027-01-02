package de.mephisto.vpin.ui.tables.models;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadTargets;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.ui.tables.panels.BaseLoadingModel;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import javafx.scene.image.Image;
import org.apache.commons.io.FilenameUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import static de.mephisto.vpin.ui.Studio.client;

public class MediaUploadArchiveItem extends BaseLoadingModel<String, MediaUploadArchiveItem> {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private AssetType assetType;
  private String targetDisplayName;
  private String name;
  private final GameEmulatorRepresentation emulator;
  private boolean folder;
  private final UploaderAnalysis uploaderAnalysis;
  private final AssetType filterMode;
  @Nullable
  private final UploadTargets targets;
  private boolean selected = true;
  private Image image;

  /**
   * @param targets the folders the files are installed into, null if they are not known: the common ones are shown then
   */
  public MediaUploadArchiveItem(String bean, @NonNull GameEmulatorRepresentation emulator, UploaderAnalysis uploaderAnalysis, AssetType filterMode, @Nullable UploadTargets targets) {
    super(bean);
    this.name = bean;
    this.emulator = emulator;
    this.folder = uploaderAnalysis.getFoldersWithPath().contains(name);
    this.uploaderAnalysis = uploaderAnalysis;
    this.filterMode = filterMode;
    this.targets = targets;
    load();
  }

  public boolean isSelected() {
    return selected;
  }

  public boolean isTableAsset() {
    return assetType.equals(AssetType.VPX) || assetType.equals(AssetType.VPT) || assetType.equals(AssetType.FPT);
  }

  public boolean isPatch() {
    return assetType.equals(AssetType.DIF);
  }

  public void setSelected(boolean selected) {
    //you can't de-select on selection mode
    if (filterMode != null && filterMode.equals(AssetType.TABLE) && isTableAsset()) {
      return;
    }
    else if (filterMode != null && filterMode.equals(AssetType.DIF) && isPatch()) {
      return;
    }
    this.selected = selected;
  }

  @Override
  public boolean sameBean(String object) {
    return false;
  }

  @Override
  public void load() {
    String fileNameWithPath = getName();
    this.selected = !uploaderAnalysis.getExclusions().contains(fileNameWithPath);
    LOG.info("Loading " + name);

    String pupPackDir = uploaderAnalysis.getPUPPackFolder();
    if (pupPackDir != null) {
      //check if we have the PUP pack folder here
      if (pupPackDir.equals(this.getName()) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.PUP_PACK) == null) {
        assetType = AssetType.PUP_PACK;
        targetDisplayName = getTarget(UploadTargets::getPupPackFolder, client.getFrontendService().getFrontendCached().getInstallationDirectory() + "\\PUPVideos");
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }

      //ignore children of PUP packs
      if (FileUtils.isFileBelowFolder(pupPackDir, fileNameWithPath)) {
        return;
      }
    }

    String dmdDir = uploaderAnalysis.getDMDPath();
    if (dmdDir != null && uploaderAnalysis.validateAssetTypeInArchive(AssetType.DMD_PACK) == null) {
      //check if we have the DMD bundle here
      if (dmdDir.equals(this.getName())) {
        assetType = AssetType.DMD_PACK;
        targetDisplayName = getTarget(UploadTargets::getTableFolder, emulator.getGamesDirectory());
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }

      if (FileUtils.isFileBelowFolder(dmdDir, fileNameWithPath)) {
        return;
      }
    }

    String altSoundFolder = uploaderAnalysis.getAltSoundFolder();
    if (altSoundFolder != null) {
      if (altSoundFolder.equals(this.getName()) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.ALT_SOUND) == null) {
        assetType = AssetType.ALT_SOUND;
        targetDisplayName = getTarget(UploadTargets::getAltSoundFolder, Messages.get("dialog.vpinmame_folder", "altsound"));
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }

      if (FileUtils.isFileBelowFolder(altSoundFolder, fileNameWithPath)) {
        return;
      }
    }

    if (uploaderAnalysis.isMusic()) {
      String musicFolder = uploaderAnalysis.getMusicFolder();
      //check if we have the musicFolder bundle here
      if (musicFolder.equals(this.getName()) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.MUSIC) == null) {
        assetType = AssetType.MUSIC_BUNDLE;

        targetDisplayName = getTarget(UploadTargets::getMusicFolder, emulator.getInstallationDirectory() + "\\Music") + File.separator;
        String relativeMusicPathWithoutMusicFolder = uploaderAnalysis.getRelativeMusicPathWithoutMusicFolder();
        if (relativeMusicPathWithoutMusicFolder != null) {
          targetDisplayName = targetDisplayName + relativeMusicPathWithoutMusicFolder.replace("/", File.separator);
        }
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }

      if (FileUtils.isFileBelowFolder(musicFolder, fileNameWithPath)) {
        return;
      }
    }

    //ignore all folders from here
    if (folder) {
      return;
    }

    VPinScreen[] screens = VPinScreen.values();
    for (VPinScreen screen : screens) {
      List<String> popperMediaFiles = uploaderAnalysis.getPopperMediaFiles(screen);
      if (popperMediaFiles.contains(fileNameWithPath)) {
        assetType = AssetType.FRONTEND_MEDIA;
        targetDisplayName = "Screen \"" + screen.name() + "\"";
        LOG.info(fileNameWithPath + ": " + assetType.name());
        return;
      }
    }

    if (resolveTableFileAssets(Arrays.asList(AssetType.INI, AssetType.POV, AssetType.RES, AssetType.VBS, AssetType.NIX, AssetType.SCV, AssetType.DIRECTB2S, AssetType.VPX, AssetType.VPT, AssetType.FPT))) {
      LOG.info(fileNameWithPath + ": " + assetType.name());
      return;
    }

    String extension = FilenameUtils.getExtension(fileNameWithPath);
    AssetType asset = AssetType.fromExtension(emulator.getType(), extension);
    if (asset != null) {
      if (asset.equals(AssetType.RAR) || asset.equals(AssetType.SEVENZIP)) {
        return;
      }

      if (asset.equals(AssetType.BAM_CFG) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.BAM_CFG) == null) {
        this.assetType = asset;
        this.targetDisplayName = emulator.getInstallationDirectory() + "BAM/cfg/";
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
      else if (asset.equals(AssetType.NV) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.NV) == null) {
        this.assetType = asset;
        this.targetDisplayName = getTarget(UploadTargets::getNvRamFolder, Messages.get("dialog.vpinmame_folder", "nvram"));
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
      else if (asset.equals(AssetType.CFG)) {
        this.assetType = asset;
        this.targetDisplayName = UploaderAnalysis.GODOT_OVERRIDE_CFG.equalsIgnoreCase(FilenameUtils.getName(fileNameWithPath))
            ? getTarget(UploadTargets::getRomFolder, Messages.get("dialog.vpinmame_folder", "roms"))
            : getTarget(UploadTargets::getCfgFolder, Messages.get("dialog.vpinmame_folder", "cfg"));
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
      else if (asset.equals(AssetType.FPL) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.FPL) == null) {
        this.assetType = asset;
        this.targetDisplayName = Messages.get("dialog.future_pinball_folder", "Libraries");
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
      else if (asset.equals(AssetType.ROM) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.ROM) == null && !uploaderAnalysis.isFpTable()) {
        this.assetType = asset;
        this.targetDisplayName = getTarget(UploadTargets::getRomFolder, Messages.get("dialog.vpinmame_folder", "roms"));
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
      else if (uploaderAnalysis.validateAssetTypeInArchive(AssetType.ALT_COLOR) == null && (asset.equals(AssetType.PAL) || asset.equals(AssetType.PAC) || asset.equals(AssetType.CRZ) || asset.equals(AssetType.CROMC) || asset.equals(AssetType.VNI))) {
        this.assetType = asset;
        boolean serum = asset.equals(AssetType.CRZ) || asset.equals(AssetType.CROMC);
        this.targetDisplayName = getTarget(serum ? UploadTargets::getSerumFolder : UploadTargets::getVniFolder, Messages.get("dialog.vpinmame_folder", "altcolor"));
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
      else if (asset.equals(AssetType.ZIP) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.ROM) == null && !uploaderAnalysis.isFpTable()) {
        this.assetType = AssetType.ROM;
        this.targetDisplayName = getTarget(UploadTargets::getRomFolder, Messages.get("dialog.vpinmame_folder", "roms"));
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
      else if (asset.equals(AssetType.ZIP) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.FRONTEND_MEDIA) == null && uploaderAnalysis.isFpTable()) {
        this.assetType = AssetType.FP_MODEL_PACK;
        this.targetDisplayName = Messages.get("dialog.fp_table_model_pack");
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
      else if (asset.equals(AssetType.DIF) && uploaderAnalysis.validateAssetTypeInArchive(AssetType.DIF) == null) {
        this.assetType = AssetType.DIF;
        this.targetDisplayName = "-";
        LOG.info(fileNameWithPath + ": " + assetType.name());
      }
    }

    LOG.info("Unsupported asset type for \"" + fileNameWithPath + "\"");
  }

  @Override
  public String getName() {
    return bean;
  }

  public String getTargetDisplayName() {
    return targetDisplayName;
  }

  public String getAssetType() {
    if (assetType != null) {
      return assetType.toString();
    }
    return null;
  }

  public boolean isFolder() {
    return this.folder;
  }

  public boolean isImage() {
    return name.toLowerCase().endsWith(".png") || name.toLowerCase().endsWith(".jpg") || name.toLowerCase().endsWith(".gif");
  }

  public Image getPreview() {
    String name = getName();
    if (isImage()) {
      if (image == null) {
        try {
          LOG.info("Generating preview for file " + name);
          InputStream in = new ByteArrayInputStream(uploaderAnalysis.readFile(name));
          image = new Image(in);
        }
        catch (Exception e) {
          LOG.error("Failed to create preview: {}", e.getMessage(), e);
        }
      }
      return image;
    }
    return null;
  }

  private String getTarget(@NonNull Function<UploadTargets, String> folder, String defaultTarget) {
    String target = targets != null ? folder.apply(targets) : null;
    return target != null ? target : defaultTarget;
  }

  private boolean resolveTableFileAssets(List<AssetType> tableAssetTypes) {
    String extension = FilenameUtils.getExtension(getName());
    for (AssetType tableAssetType : tableAssetTypes) {
      // .B2SPro files are backglasses too
      boolean backglass = AssetType.DIRECTB2S.equals(tableAssetType) && BackglassFileType.isBackglassExtension(extension);
      if (extension.equalsIgnoreCase(tableAssetType.name()) || backglass) {
        // only the script of the table is installed, not the helper scripts next to it
        if (AssetType.VBS.equals(tableAssetType) && !uploaderAnalysis.getFileNamesForAssetType(AssetType.VBS).contains(FilenameUtils.getName(getName()))) {
          return false;
        }
        targetDisplayName = getTarget(UploadTargets::getTableFolder, emulator.getGamesDirectory());
        assetType = tableAssetType;
        return true;
      }
    }
    return false;
  }

  @Override
  public boolean equals(Object object) {
    if (this == object) return true;
    if (object == null || getClass() != object.getClass()) return false;
    if (!super.equals(object)) return false;
    MediaUploadArchiveItem that = (MediaUploadArchiveItem) object;
    return Objects.equals(name, that.name);
  }

  @Override
  public int hashCode() {
    return Objects.hash(super.hashCode(), name);
  }
}