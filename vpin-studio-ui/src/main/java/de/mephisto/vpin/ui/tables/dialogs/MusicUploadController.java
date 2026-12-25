package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.restclient.games.descriptors.UploadTargets;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.lang.invoke.MethodHandles;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.UploadProgressModel;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.io.IOException;

public class MusicUploadController extends BaseUploadController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Label targetFolderLabel;
  private int gameId;
  private UploadTargets targets;

  public MusicUploadController() {
    super(AssetType.MUSIC_BUNDLE, false, true, PackageUtil.ARCHIVE_SUFFIXES);
  }

  @Override
  protected UploadProgressModel createUploadModel() {
    return new MusicUploadProgressModel(Messages.get("dialog.upload_music"), getSelection(), getSelectedEmulatorId(), gameId);
  }

  @Override
  protected void startAnalysis() {
    this.targetFolderLabel.setText("-");
  }

  @Override
  protected String validateAnalysis(UploaderAnalysis analysis) {
    // first check first
    try {
      analysis.analyze();
    } catch (IOException e) {
      return Messages.get("dialog.failed_to_analyze_music_bundle", e.getMessage());
    }

    String analyze = analysis.validateAssetTypeInArchive(AssetType.MUSIC_BUNDLE);
    if (analyze == null) {
      String relativeMusicPath = analysis.getRelativeMusicPathWithoutMusicFolder();
      this.targetFolderLabel.setText(getTargetFolder(relativeMusicPath));
    }
    return analyze;
  }

  /**
   * The server decides where the music goes: next to the table or into the music folder of the emulator.
   */
  private String getTargetFolder(@Nullable String relativeMusicPath) {
    String relativePath = StringUtils.defaultString(relativeMusicPath);
    if (targets == null && gameId > 0) {
      try {
        targets = Studio.client.getGameService().getUploadTargets(gameId);
      }
      catch (Exception e) {
        LOG.error("Failed to read the upload folders: {}", e.getMessage(), e);
      }
    }
    File musicFolder = targets != null && targets.getMusicFolder() != null ? new File(targets.getMusicFolder())
        : new File(getSelectedEmulator().getInstallationDirectory(), "Music");
    return new File(musicFolder, relativePath).getPath();
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
    this.targets = null;
    setFixedEmulator(gameId > 0 ? Studio.client.getGameService().getGameCached(gameId) : null);
  }
}
