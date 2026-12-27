package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.ui.backglassmanager.NixiePriority;
import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.FXResizeHelper;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.altsound.AltSound;
import de.mephisto.vpin.restclient.altsound.AltSound2DuckingProfile;
import de.mephisto.vpin.restclient.altsound.Rom2AltSoundVersion;
import de.mephisto.vpin.restclient.altsound.AltSound2SampleType;
import de.mephisto.vpin.restclient.assets.AssetMetaData;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.iscored.IScoredGameRoom;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.webhooks.WebhookSet;
import de.mephisto.vpin.restclient.webhooks.WebhookSettings;
import de.mephisto.vpin.ui.MediaPreviewController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.preferences.dialogs.IScoredGameRoomDialogController;
import de.mephisto.vpin.ui.preferences.dialogs.WebhooksDialogController;
import de.mephisto.vpin.ui.tables.dialogs.*;
import de.mephisto.vpin.ui.tables.editors.dialogs.AltSound2ProfileDialogController;
import de.mephisto.vpin.ui.tables.editors.dialogs.AltSound2SampleTypeDialogController;
import de.mephisto.vpin.ui.tables.panels.BaseGameModel;
import de.mephisto.vpin.ui.tables.panels.BaseTableController;
import de.mephisto.vpin.ui.util.*;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.control.ButtonType;
import javafx.stage.FileChooser;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TableDialogs {
  private final static Logger LOG = LoggerFactory.getLogger(TableDialogs.class);

  public static void directAssetUpload(Stage stage, GameRepresentation game, VPinScreen screen) {
    directAssetUpload(stage, game.getId(), false, screen);
  }

  public static void directAssetUpload(Stage stage, PlaylistRepresentation playlist, VPinScreen screen) {
    directAssetUpload(stage, playlist.getId(), true, screen);
  }

  public static void directAssetUpload(Stage stage, int id, boolean playlistMode, VPinScreen screen) {
    directAssetUpload(stage, id, playlistMode, screen, null);
  }

  public static void directAssetUpload(Stage stage, int id, boolean playlistMode, VPinScreen screen, @Nullable Runnable onUploadFinished) {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_media"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("dialog.files"), MediaTypesSelector.getFileSelection(screen)));

    List<File> files = fileChooser.showOpenMultipleDialog(stage);
    if (files != null && !files.isEmpty()) {
      Platform.runLater(() -> {
        VPinScreen loadingScreenId = null;
        FrontendMediaRepresentation medias = client.getGameMediaService().getMedia(id, playlistMode);
        boolean append = false;
        if (medias.getMediaItems(screen).size() > 0) {
          Optional<ButtonType> buttonType = WidgetFactory.showConfirmationWithOption(Studio.stage, Messages.get("dialog.replace_media"),
              Messages.get("dialog.a_media_asset_already_exists"),
              Messages.get("dialog.append_new_asset_or_overwrite_existing_asset"), Messages.get("dialog.overwrite"), Messages.get("dialog.append"));
          if (buttonType.isPresent() && buttonType.get().equals(ButtonType.OK)) {
          }
          else if (buttonType.isPresent() && buttonType.get().equals(ButtonType.APPLY)) {
            append = true;

            if (screen.equals(VPinScreen.Loading) && client.getFrontendService().getFrontendType().equals(FrontendType.Popper)) {
              VPinScreen vPinScreen = TableDialogs.openAssetScreenAssignmentDialog();
              if (vPinScreen != null) {
                loadingScreenId = vPinScreen;
              }
            }
          }
          else {
            return;
          }
        }

        FrontendMediaUploadProgressModel model = new FrontendMediaUploadProgressModel(id, playlistMode,
            Messages.get("dialog.media_upload"), files, screen, append, loadingScreenId);
        ProgressDialog.createProgressDialog(model);

        if (onUploadFinished != null) {
          onUploadFinished.run();
        }
      });
    }
  }

  public static VPinScreen openAssetScreenAssignmentDialog() {
    Stage stage = Dialogs.createStudioDialogStage(LoadingAsset2ScreenAssignmentController.class, "dialog-loading-asset-assignment.fxml", Messages.get("dialog.loading_screen_assignment"));
    LoadingAsset2ScreenAssignmentController controller = (LoadingAsset2ScreenAssignmentController) stage.getUserData();
    stage.showAndWait();

    return controller.getScreen();
  }

  public static void openCfgUploads(File file, Runnable finalizer) {
    openCfgUploads(null, file, finalizer);
  }

  /**
   * @param game preselects the table, needed if the server keeps the cfg files next to each table
   */
  public static void openCfgUploads(@Nullable GameRepresentation game, File file, Runnable finalizer) {
    Stage stage = Dialogs.createStudioDialogStage(CfgUploadController.class, "dialog-cfg-upload.fxml", Messages.get("dialog.config_file_upload"));
    CfgUploadController controller = (CfgUploadController) stage.getUserData();
    controller.setFile(stage, file, null, finalizer);
    controller.setSelectedGame(game);
    stage.showAndWait();
  }

  public static void openBamCfgUploads(File file, GameRepresentation game, Runnable finalizer) {
    Stage stage = Dialogs.createStudioDialogStage(BAMCfgUploadController.class, "dialog-bam-cfg-upload.fxml", Messages.get("dialog.bam_cfg_file_upload"));
    BAMCfgUploadController controller = (BAMCfgUploadController) stage.getUserData();
    controller.setFile(stage, file, null, finalizer);
    controller.setGame(game);
    stage.showAndWait();
  }

  public static void openDirectb2sUploads(GameRepresentation game, File file, Runnable finalizer) {
    Stage stage = Dialogs.createStudioDialogStage(Directb2sUploadController.class, "dialog-directb2s-upload.fxml", Messages.get("dialog.backglass_upload"));
    Directb2sUploadController controller = (Directb2sUploadController) stage.getUserData();
    controller.setData(game);
    controller.setFile(stage, file, null, finalizer);
    stage.showAndWait();
  }

  public static void openPinVolSettings(List<GameRepresentation> games) {
    Stage stage = Dialogs.createStudioDialogStage(PinVolSettingsDialogController.class, "dialog-pinvol-settings.fxml", Messages.get("dialog.pinvol_settings"));
    PinVolSettingsDialogController controller = (PinVolSettingsDialogController) stage.getUserData();
    controller.setData(stage, games);
    stage.showAndWait();
  }

  public static void openMetadataDialog(AssetMetaData metadata, String filename) {
    Stage stage = Dialogs.createStudioDialogStage(AssetMetadataController.class, "dialog-asset-metadata.fxml", Messages.get("msg.metadata_for", filename));
    AssetMetadataController controller = (AssetMetadataController) stage.getUserData();
    controller.setData(metadata);
    stage.showAndWait();
  }

  public static void openNvRamUploads(File file, Runnable finalizer) {
    openNvRamUploads(null, file, finalizer);
  }

  /**
   * @param game preselects the table, needed if the server keeps the nvram files next to each table
   */
  public static void openNvRamUploads(@Nullable GameRepresentation game, File file, Runnable finalizer) {
    Stage stage = Dialogs.createStudioDialogStage(NvRamUploadController.class, "dialog-nvram-upload.fxml", Messages.get("dialog.nvram_upload"));
    NvRamUploadController controller = (NvRamUploadController) stage.getUserData();
    controller.setFile(stage, file, null, finalizer);
    controller.setSelectedGame(game);
    stage.showAndWait();
  }

  public static void openFplUploads(File file, Runnable finalizer) {
    Stage stage = Dialogs.createStudioDialogStage(NvRamUploadController.class, "dialog-fpl-upload.fxml", Messages.get("dialog.fpl_file_upload"));
    FplUploadController controller = (FplUploadController) stage.getUserData();
    controller.setFile(stage, file, null, finalizer);
    stage.showAndWait();
  }

  public static void onRomUploads(int emulatorId, File file, Runnable finalizer) {
    GameEmulatorRepresentation gameEmulator = client.getEmulatorService().getGameEmulator(emulatorId);
    onRomUploads(gameEmulator, null, file, finalizer);
  }

  public static void onRomUploads(GameEmulatorRepresentation emulator, File file, Runnable finalizer) {
    onRomUploads(emulator, null, file, finalizer);
  }

  /**
   * @param game preselects the table, needed if the server keeps the ROMs next to each table
   */
  public static void onRomUploads(GameEmulatorRepresentation emulator, @Nullable GameRepresentation game, File file, Runnable finalizer) {
    TableDialogs.openRomUploadDialog(emulator, game, file, finalizer);
  }

  public static void onMusicUploads(File file, UploaderAnalysis analysis, int gameId, Runnable finalizer) {
    TableDialogs.openMusicUploadDialog(file, analysis, gameId, finalizer);
  }


  public static boolean directUpload(Stage stage, AssetType assetType, GameRepresentation game, Runnable finalizer) {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("msg.select", assetType.toString()));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(assetType.toString(), assetType.installableExtension()));

    File file = fileChooser.showOpenDialog(stage);
    if (file != null && file.exists()) {
      UploadAnalysisDispatcher.dispatchFile(file, game, assetType, finalizer);
      return true;
    }
    return false;
  }

  public static void openBackglassUpload(@Nullable TablesController tablesController, Stage stage, GameRepresentation game, File file, Runnable finalizer) {
    String directB2SPath = game.getDirectB2SPath();
    if (directB2SPath != null) {
      TableDialogs.openDirectb2sUploads(game, file, finalizer);
    }
    else {
      if (file == null) {
        boolean b = TableDialogs.directUpload(stage, AssetType.DIRECTB2S, game, null);
        if (b) {
          tablesController.getTablesSideBarController().getTitledPaneDirectB2s().setExpanded(true);
        }
      }
      else {
        directBackglassUpload(stage, game, file, finalizer);
      }
    }
  }

  public static boolean directBackglassUpload(Stage stage, GameRepresentation game, File file, Runnable finalizer) {
    if (file != null && file.exists()) {
      String help2 = null;
      if (game.getDirectB2SPath() != null) {
        help2 = Messages.get("dialog.the_existing_directb2s_file_will_be_overwritten");
      }
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.upload"), Messages.get("msg.upload_backglass_for", game.getGameDisplayName()), help2);
      if (result.get().equals(ButtonType.OK)) {
        DirectB2SUploadProgressModel model = new DirectB2SUploadProgressModel(game.getId(), Messages.get("dialog.directb2s_upload"), file, false);
        ProgressResultModel resultModel = ProgressDialog.createProgressDialog(model);
        if (resultModel.isSuccess()) {
          EnablePluginsOption.confirm(game, EnablePluginsOption.getRequiredPlugins(AssetType.DIRECTB2S, file, null));
        }
        if (resultModel.isSuccess() && finalizer != null) {
          finalizer.run();
        }
        return true;
      }
    }
    return false;
  }

  public static boolean directResUpload(Stage stage, GameRepresentation game, File file, Runnable finalizer) {
    if (file != null && file.exists()) {
      // dropped files are not filtered by the upload menu
      ResFileSupport.checkIgnored(game, ignored -> Platform.runLater(() -> {
        String overwriteHint = game.getResPath() != null ? Messages.get("dialog.the_existing_res_file_will_be_overwritten") : null;
        String unusedHint = ignored ? Messages.get("backglass.res.plugin_warning_title") + "." : null;
        Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.upload"),
            Messages.get("msg.upload_res_file_for", game.getGameDisplayName()), joinHints(unusedHint, overwriteHint));
        if (result.isPresent() && result.get().equals(ButtonType.OK)) {
          ResUploadProgressModel model = new ResUploadProgressModel(game.getId(), Messages.get("dialog.res_file_upload"), file);
          ProgressResultModel resultModel = ProgressDialog.createProgressDialog(model);
          if (resultModel.isSuccess() && finalizer != null) {
            finalizer.run();
          }
        }
      }));
      return true;
    }
    return false;
  }

  @Nullable
  private static String joinHints(@Nullable String... hints) {
    String result = Arrays.stream(hints).filter(StringUtils::isNotEmpty).collect(java.util.stream.Collectors.joining(" "));
    return result.isEmpty() ? null : result;
  }

  public static boolean directIniUpload(Stage stage, GameRepresentation game, File file, Runnable finalizer) {
    if (file != null && file.exists()) {
      Platform.runLater(() -> {
        String help2 = null;
        if (game.getIniPath() != null) {
          help2 = Messages.get(game.isIniShared() ? "dialog.ini_upload_shared" : "dialog.the_existing_ini_file_will_be_overwritten");
        }
        Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.upload"), Messages.get("msg.upload_ini_file_for", game.getGameDisplayName()), help2);
        if (result.get().equals(ButtonType.OK)) {
          IniUploadProgressModel model = new IniUploadProgressModel(game.getId(), Messages.get("dialog.ini_upload"), file);
          ProgressResultModel resultModel = ProgressDialog.createProgressDialog(model);
          if (resultModel.isSuccess() && finalizer != null) {
            finalizer.run();
          }
        }
      });
      return true;
    }
    return false;
  }

  public static boolean directVbsUpload(Stage stage, GameRepresentation game, File file, Runnable finalizer) {
    if (file != null && file.exists()) {
      Platform.runLater(() -> {
        String help2 = null;
        if (game.getVbsPath() != null) {
          help2 = Messages.get("dialog.the_existing_vbs_file_will_be_overwritten");
        }
        Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.upload"), Messages.get("msg.upload_vbs_file_for", game.getGameDisplayName()), help2);
        if (result.get().equals(ButtonType.OK)) {
          VbsUploadProgressModel model = new VbsUploadProgressModel(game.getId(), Messages.get("dialog.vbs_upload"), file);
          ProgressResultModel resultModel = ProgressDialog.createProgressDialog(model);
          if (resultModel.isSuccess() && finalizer != null) {
            finalizer.run();
          }
        }
      });
      return true;
    }
    return false;
  }

  /**
   * Nixie (.nix) or ScoreView (.scv) plugin layout of VPX 10.8.1+, installed next to the table and named after the table file.
   */
  public static boolean directTableLayoutUpload(Stage stage, GameRepresentation game, AssetType assetType, File file, Runnable finalizer) {
    if (file != null && file.exists()) {
      Platform.runLater(() -> {
        String suffix = "." + assetType.getExtension();
        Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.upload"),
            Messages.get("msg.upload_table_layout_file_for", suffix, game.getGameDisplayName()),
            Messages.get("dialog.an_existing_table_layout_file_will_be_overwritten", suffix));
        if (result.get().equals(ButtonType.OK)) {
          TableLayoutUploadProgressModel model = new TableLayoutUploadProgressModel(game.getId(), assetType,
              Messages.get("dialog.table_layout_upload", suffix), file);
          ProgressResultModel resultModel = ProgressDialog.createProgressDialog(model);
          if (resultModel.isSuccess() && model.getWarning() != null) {
            WidgetFactory.showAlert(stage, Messages.get("dialog.table_layout_upload", suffix), model.getWarning());
          }
          if (resultModel.isSuccess() && assetType == AssetType.NIX) {
            // the DMD image of the backglass may hide the new layout
            NixiePriority.checkLayoutHidden(stage, game.getId(), finalizer);
          }
          else if (resultModel.isSuccess() && finalizer != null) {
            finalizer.run();
          }
        }
      });
      return true;
    }
    return false;
  }

  public static boolean _directBamCfgUpload(Stage stage, GameRepresentation game, File file, Runnable finalizer) {
    if (file != null && file.exists()) {
      Platform.runLater(() -> {
        String help2 = null;
        Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.upload"), Messages.get("msg.upload_bam_cfg_file_for", game.getGameDisplayName()), help2);
        if (result.get().equals(ButtonType.OK)) {
          BamCfgUploadProgressModel model = new BamCfgUploadProgressModel(Messages.get("dialog.bam_cfg_upload"), Arrays.asList(file), game.getId());
          ProgressResultModel resultModel = ProgressDialog.createProgressDialog(model);
          if (resultModel.isSuccess() && finalizer != null) {
            finalizer.run();
          }
        }
      });
      return true;
    }
    return false;
  }

  public static boolean directPovUpload(Stage stage, GameRepresentation game, File file, Runnable finalizer) {
    if (file != null && file.exists()) {
      Platform.runLater(() -> {
        String help2 = null;
        if (game.getPovPath() != null) {
          help2 = Messages.get("dialog.the_existing_pov_file_will_be_overwritten");
        }
        GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
        if (game.getIniPath() != null && emulator != null && emulator.isPerTableFileStructureSupported()) {
          help2 = joinHints(Messages.get("tables.tables_sidebar_tabledata.pov_unused_hint"), help2);
        }
        Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.upload"), Messages.get("msg.upload_pov_file_for", game.getGameDisplayName()), help2);
        if (result.get().equals(ButtonType.OK)) {
          PovUploadProgressModel model = new PovUploadProgressModel(game.getId(), Messages.get("dialog.pov_upload"), file);
          ProgressResultModel resultModel = ProgressDialog.createProgressDialog(model);
          if (resultModel.isSuccess() && finalizer != null) {
            finalizer.run();
          }
        }
      });
      return true;
    }
    return false;
  }

  public static boolean download(Stage stage, String filename, InputStream in) {
    StudioFolderChooser chooser = new StudioFolderChooser();
    chooser.setTitle(Messages.get("dialog.select_target_folder"));
    File targetFolder = chooser.showOpenDialog(stage);

    if (targetFolder != null) {
      File targetFile = new File(targetFolder, filename);
      targetFile = FileUtils.uniqueFile(targetFile);
      try (FileOutputStream fileOutputStream = new FileOutputStream(targetFile)) {
        IOUtils.copy(in, fileOutputStream);
        WidgetFactory.showInformation(stage, Messages.get("dialog.export_finished"), Messages.get("msg.written", targetFile.getName()));
        return true;
      }
      catch (IOException e) {
        LOG.error("Failed to download {} : {}", targetFile.getName(), e.getMessage(), e);
        WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.failed_to_download", targetFile.getName(), e.getMessage()));
      }
    }
    return false;
  }

  public static boolean openTableAssetsDialog(@Nullable TableOverviewController overviewController, GameRepresentation game, VPinScreen screen) {
    if (TableAssetManagerDialogController.INSTANCE != null) {
      return true;
    }

    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, TableAssetManagerDialogController.class, "dialog-table-asset-manager.fxml", Messages.get("dialog.asset_manager"), TableAssetManagerDialogController.MODAL_STATE_ID);
    TableAssetManagerDialogController controller = (TableAssetManagerDialogController) stage.getUserData();
    controller.loadAllTables(game.getEmulatorId());
    controller.setGame(stage, overviewController, game, screen, false);

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(860);
    stage.setMinHeight(600);

    stage.showAndWait();
    return true;
  }

  public static boolean openTableAssetsDialog(@Nullable TableOverviewController overviewController, GameRepresentation game, PlaylistRepresentation playlist, VPinScreen screen) {
    if (TableAssetManagerDialogController.INSTANCE != null) {
      return true;
    }

    Stage stage = Dialogs.createStudioDialogStage(Studio.stage, TableAssetManagerDialogController.class, "dialog-table-asset-manager.fxml", Messages.get("dialog.asset_manager"), TableAssetManagerDialogController.MODAL_STATE_ID);
    TableAssetManagerDialogController controller = (TableAssetManagerDialogController) stage.getUserData();
    controller.loadAllTables(game != null ? game.getEmulatorId() : -1);
    controller.setStage(stage);
    controller.setPlaylistMode();
    controller.setPlaylist(stage, overviewController, playlist, screen);

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(860);
    stage.setMinHeight(600);

    stage.showAndWait();
    return true;
  }

  public static boolean openHighscoresAdminDialog(TablesSidebarController tablesSidebarController, GameRepresentation game) {
    Stage stage = Dialogs.createStudioDialogStage(TableHighscoresAdminController.class, "dialog-highscores-admin.fxml", Messages.get("msg.archived_highscores", game.getGameDisplayName()));
    TableHighscoresAdminController controller = (TableHighscoresAdminController) stage.getUserData();
    controller.setGame(game);
    controller.setTableSidebarController(tablesSidebarController);
    stage.showAndWait();
    return true;
  }

  public static boolean openAltColorAdminDialog(TablesSidebarController tablesSidebarController, GameRepresentation game) {
    Stage stage = Dialogs.createStudioDialogStage(TableAltColorAdminController.class, "dialog-altcolor-admin.fxml", Messages.get("msg.alt_colors_for", game.getGameDisplayName()));
    TableAltColorAdminController controller = (TableAltColorAdminController) stage.getUserData();
    controller.setGame(game);
    controller.setTableSidebarController(tablesSidebarController);
    stage.showAndWait();
    return true;
  }

  public static boolean openHighscoresResetDialog(List<GameRepresentation> games) {
    Stage stage = Dialogs.createStudioDialogStage(HighscoreResetController.class, "dialog-highscore-reset.fxml", Messages.get("dialog.reset_highscores"));
    HighscoreResetController controller = (HighscoreResetController) stage.getUserData();
    controller.setGames(games);
    stage.showAndWait();
    return true;
  }


  public static boolean openCommentDialog(TableOverviewController overviewController, GameRepresentation game) {
    openTableDataDialog(overviewController, game, 2);
    return true;
  }


  public static boolean openTaggingDialog(List<GameRepresentation> games) {
    Stage stage = Dialogs.createStudioDialogStage(TaggingDialogController.class, "dialog-tagging.fxml", Messages.get("dialog.bulk_tagging"));
    TaggingDialogController controller = (TaggingDialogController) stage.getUserData();
    controller.setGames(games);
    stage.showAndWait();
    return true;
  }


  /**
   * @return the new folder name or null if the dialog has been cancelled
   */
  @Nullable
  public static String openTableFolderRenameDialog(Stage owner, GameRepresentation game, String folderName) {
    Stage stage = Dialogs.createStudioDialogStage(owner, TableFolderRenameController.class, "dialog-table-folder-rename.fxml", Messages.get("tables.table_folder_rename.title"), null);
    TableFolderRenameController controller = (TableFolderRenameController) stage.getUserData();
    controller.setData(stage, game, folderName);
    stage.showAndWait();
    return controller.getResult();
  }

  public static void openTableMoveCopyDialog(TableOverviewController tableOverviewController, GameRepresentation game) {
    openTableMoveCopyDialog(tableOverviewController, Collections.singletonList(game));
  }

  public static void openTableMoveCopyDialog(TableOverviewController tableOverviewController, List<GameRepresentation> games) {
    Stage stage = Dialogs.createStudioDialogStage(TableMoveCopyController.class, "dialog-table-move-copy.fxml", Messages.get("dialog.move_copy_table"));
    TableMoveCopyController controller = (TableMoveCopyController) stage.getUserData();
    controller.setStage(stage);
    controller.setData(tableOverviewController, games);
    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(TableMoveCopyController.MIN_DIALOG_WIDTH);
    stage.setMinHeight(TableMoveCopyController.MIN_DIALOG_HEIGHT);
    stage.showAndWait();
  }

  public static boolean openEventLogDialog(GameRepresentation game) {
    Stage stage = Dialogs.createStudioDialogStage(EventLogController.class, "dialog-event-log.fxml", Messages.get("dialog.event_log"), "eventLog");
    EventLogController controller = (EventLogController) stage.getUserData();
    controller.setGame(game);

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(800);
    stage.setMinHeight(600);

    stage.showAndWait();

    return true;
  }

  /**
   * @return true if the plugins of VPX 10.9 draw the DMD of the table, false for the classic VPinMAME / freezy windows
   */
  public static boolean isPluginDmd(int gameId) {
    try {
      return client.getBackglassServiceClient().isPluginDmd(gameId);
    }
    catch (Exception e) {
      LOG.error("Cannot determine the DMD type of game {}, using the classic DMD position dialog: {}", gameId, e.getMessage());
      return false;
    }
  }

  /**
   * Opens the dialog for the DMD of the table: {@link B2SDmdPositionController} for the plugins of VPX 10.9,
   * {@link DMDPositionController} for the VPinMAME / freezy windows.
   */
  public static void openDMDPositionDialog(GameRepresentation game, @Nullable BaseTableController<?, ? extends BaseGameModel> baseTableController) {
    JFXFuture.supplyAsync(() -> isPluginDmd(game.getId()))
        .thenAcceptLater(pluginDmd -> {
          if (pluginDmd) {
            Stage stage = Dialogs.createStudioDialogStage(B2SDmdPositionController.class, "dialog-b2s-dmd-position.fxml", Messages.get("dialog.dmd_position"));
            B2SDmdPositionController controller = (B2SDmdPositionController) stage.getUserData();
            controller.setGame(game, baseTableController);
            showDMDPositionDialog(stage);
            controller.notifyChanges();
          }
          else {
            Stage stage = Dialogs.createStudioDialogStage(DMDPositionController.class, "dialog-dmd-position.fxml", Messages.get("dialog.dmd_position"));
            DMDPositionController controller = (DMDPositionController) stage.getUserData();
            controller.setGame(game, baseTableController);
            showDMDPositionDialog(stage);
          }
        })
        .onErrorLater(e -> LOG.error("Failed to open the DMD position dialog: {}", e.getMessage(), e));
  }

  private static void showDMDPositionDialog(Stage stage) {
    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(900);
    stage.setMinHeight(600);
    // the canvas and the sidebar scroll, so the layout min size guarantees header and buttons stay visible
    stage.addEventHandler(WindowEvent.WINDOW_SHOWN, e -> {
      Parent root = stage.getScene().getRoot();
      stage.setMinWidth(Math.max(stage.getMinWidth(), root.minWidth(-1)));
      stage.setMinHeight(Math.max(stage.getMinHeight(), root.minHeight(-1)));
      // a persisted dialog size may be smaller than the minimum
      if (stage.getWidth() < stage.getMinWidth()) {
        stage.setWidth(stage.getMinWidth());
      }
      if (stage.getHeight() < stage.getMinHeight()) {
        stage.setHeight(stage.getMinHeight());
      }
    });

    stage.showAndWait();
  }

  public static void openAltSoundUploadDialog(@Nullable GameRepresentation game, File file, UploaderAnalysis analysis, Runnable finalizer) {
    if (game == null) {
      WidgetFactory.showInformation(Studio.stage, Messages.get("dialog.the_given_file_can_not_be_uploaded"), null);
      return;
    }

    Stage stage = Dialogs.createStudioDialogStage(AltSoundUploadController.class, "dialog-altsound-upload.fxml", Messages.get("dialog.alt_sound_upload"));
    AltSoundUploadController controller = (AltSoundUploadController) stage.getUserData();
    controller.setData(stage, file, game, analysis, finalizer);
    stage.showAndWait();
  }

  /**
   * Creates an ALT sound pack from the table's ROM with rom2altsound, which is downloaded first when not installed yet.
   */
  public static void openRom2AltSoundDialog(GameRepresentation game) {
    Rom2AltSoundVersion version = client.getAltSoundService().getRom2AltSoundVersion(false);
    if (version == null || !version.isSupported()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), version != null ? version.getError() : Messages.get("tables.rom2altsound.install_failed"));
      return;
    }
    if (!version.isInstalled()) {
      version = Rom2AltSoundDialogController.install(Studio.stage);
      if (version == null) {
        return;
      }
    }

    Stage stage = Dialogs.createStudioDialogStage(Rom2AltSoundDialogController.class, "dialog-rom2altsound.fxml", Messages.get("dialog.rom2altsound"));
    Rom2AltSoundDialogController controller = (Rom2AltSoundDialogController) stage.getUserData();
    controller.setData(stage, game, version);

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(600);
    stage.setMinHeight(400);

    stage.showAndWait();
  }

  public static AltSound2DuckingProfile openAltSound2ProfileEditor(AltSound altSound, AltSound2DuckingProfile profile) {
    Stage stage = Dialogs.createStudioDialogStage(AltSound2ProfileDialogController.class, "dialog-altsound2-profile.fxml", Messages.get("dialog.edit_ducking_profile"));
    AltSound2ProfileDialogController controller = (AltSound2ProfileDialogController) stage.getUserData();
    controller.setProfile(altSound, profile);
    stage.showAndWait();

    return controller.editingFinished();
  }

  public static void openAltSound2SampleTypeDialog(AltSound altSound, AltSound2SampleType sampleType) {
    Stage stage = Dialogs.createStudioDialogStage(AltSound2SampleTypeDialogController.class, "dialog-altsound2-sample-type.fxml", Messages.get("dialog.sample_type_settings"));
    AltSound2SampleTypeDialogController controller = (AltSound2SampleTypeDialogController) stage.getUserData();
    controller.setProfile(altSound, sampleType);
    stage.showAndWait();
  }

  public static void openAltColorUploadDialog(GameRepresentation game, File file, UploaderAnalysis analysis, Runnable finalizer) {
    if (client.getEmulatorService().isVpxGame(game) && StringUtils.isEmpty(game.getRom())) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.no_rom"), Messages.get("msg.table_has_no_rom_name_set", game.getGameDisplayName()), Messages.get("dialog.the_rom_name_is_required_for_this"));
    }

    Stage stage = Dialogs.createStudioDialogStage(AltColorUploadController.class, "dialog-altcolor-upload.fxml", Messages.get("dialog.alt_color_upload"));
    AltColorUploadController controller = (AltColorUploadController) stage.getUserData();
    controller.setGame(game);
    controller.setFile(stage, file, analysis, finalizer);
    stage.showAndWait();
  }

  public static void openPupPackUploadDialog(GameRepresentation game, File file, UploaderAnalysis analysis, Runnable finalizer) {
    if (StringUtils.isEmpty(game.getRom())) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.no_rom"), Messages.get("msg.table_has_no_rom_name_set", game.getGameDisplayName()), Messages.get("dialog.the_rom_name_is_required_for_this"));
    }

    Stage stage = Dialogs.createStudioDialogStage(PupPackUploadController.class, "dialog-puppack-upload.fxml", Messages.get("dialog.pup_pack_upload"));
    PupPackUploadController controller = (PupPackUploadController) stage.getUserData();
    controller.setGame(game);
    controller.setFile(stage, file, analysis, finalizer);
    stage.showAndWait();
  }

  public static void openDMDUploadDialog(@Nullable GameRepresentation game, File file, UploaderAnalysis analysis, Runnable finalizer) {
    if (game == null) {
      WidgetFactory.showInformation(Studio.stage, Messages.get("dialog.the_given_file_can_not_be_uploaded"), null);
      return;
    }

    Stage stage = Dialogs.createStudioDialogStage(DMDUploadController.class, "dialog-dmd-upload.fxml", Messages.get("dialog.dmd_bundle_upload"));
    DMDUploadController controller = (DMDUploadController) stage.getUserData();
    controller.setData(stage, file, game, analysis, finalizer);
    stage.showAndWait();
  }

  public static boolean openMediaUploadDialog(Stage parent, @Nullable GameRepresentation game, File file, @Nullable UploaderAnalysis analysis, @Nullable AssetType filterMode, int emulatorId) {
    return openMediaUploadDialog(parent, game, file, analysis, filterMode, emulatorId, null);
  }

  /**
   * @param finalizer called once the media has been uploaded and installed successfully
   */
  public static boolean openMediaUploadDialog(Stage parent, @Nullable GameRepresentation game, File file, @Nullable UploaderAnalysis analysis, @Nullable AssetType filterMode, int emulatorId, @Nullable Runnable finalizer) {
    String title = Messages.get("dialog.media_pack");
    if (game != null) {
      title = Messages.get("msg.media_for", game.getGameDisplayName());
    }
    if (filterMode != null) {
      title = Messages.get("dialog.media_selection");
    }
    Stage stage = Dialogs.createStudioDialogStage(parent, MediaUploadController.class, "dialog-media-upload.fxml", title, null);
    MediaUploadController controller = (MediaUploadController) stage.getUserData();
    controller.setData(game, analysis, file, stage, filterMode, emulatorId);
    controller.setFinalizer(finalizer);
    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(1000);
    stage.setMinHeight(620);
    stage.showAndWait();

    return controller.uploadFinished();
  }

  public static Optional<UploadDescriptor> openTableUploadDialog(@Nullable GameRepresentation game, @Nullable EmulatorType emutype, @Nullable UploadType uploadType, UploaderAnalysis analysis, @Nullable Runnable finalizer) {
    if (Studio.client.getFrontendService().isFrontendRunning()) {
      if (Dialogs.openFrontendRunningWarning(Studio.stage)) {
        return openTableUploadDialogUnchecked(game, emutype, uploadType, analysis, finalizer);
      }
      return Optional.empty();
    }
    return openTableUploadDialogUnchecked(game, emutype, uploadType, analysis, finalizer);
  }

  private static Optional<UploadDescriptor> openTableUploadDialogUnchecked(@Nullable GameRepresentation game, @Nullable EmulatorType emutype, @Nullable UploadType uploadType, UploaderAnalysis analysis, @Nullable Runnable finalizer) {
    List<GameEmulatorRepresentation> gameEmulators = Studio.client.getEmulatorService().getGameEmulatorsByType(emutype);
    if (gameEmulators.isEmpty()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.no_game_emulator_found"));
      return Optional.empty();
    }

    Stage stage = Dialogs.createStudioDialogStage(TableUploadController.class, "dialog-table-upload.fxml", Messages.get("dialog.table_upload"));
    TableUploadController controller = (TableUploadController) stage.getUserData();
    controller.setGame(stage, game, uploadType, analysis, finalizer);
    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(TableUploadController.MIN_DIALOG_WIDTH);
    stage.setMinHeight(TableUploadController.MIN_DIALOG_HEIGHT);
    stage.showAndWait();

    return controller.uploadFinished();
  }

  public static void openTableDeleteDialog(TableOverviewController tableOverviewController, List<GameRepresentation> selectedGames) {
    Stage stage = Dialogs.createStudioDialogStage(TableDeleteController.class, "dialog-table-delete.fxml", Messages.get("common.delete"));
    TableDeleteController controller = (TableDeleteController) stage.getUserData();
    controller.setGames(tableOverviewController, selectedGames);
    stage.showAndWait();
  }

  public static void openBulkImporterDialog() {
    openBulkImporterDialog(null);
  }

  public static void openBulkImporterDialog(@Nullable File sourceFolder) {
    Stage stage = Dialogs.createStudioDialogStage(BulkImporterController.class, "dialog-bulk-importer.fxml", Messages.get("dialog.bulk_importer"));
    if (sourceFolder != null) {
      BulkImporterController controller = (BulkImporterController) stage.getUserData();
      controller.setSourceFolder(sourceFolder);
    }
    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(1024);
    stage.setMinHeight(600);
    stage.showAndWait();
  }

  public static void openConverterDialog(List<GameRepresentation> selectedGames) {
    Stage stage = Dialogs.createStudioDialogStage(MediaConverterDialogController.class, "dialog-media-converter.fxml", Messages.get("dialog.media_conversion"));
    MediaConverterDialogController controller = (MediaConverterDialogController) stage.getUserData();
    controller.setGames(selectedGames);
    stage.showAndWait();
  }


  public static TableDetails openAutoFillSettingsDialog(Stage stage, List<GameRepresentation> games, TableDetails tableDetails) {
    return openAutoFillSettingsDialog(stage, games, tableDetails, null, null);
  }

  public static TableDetails openAutoFillSettingsDialog(Stage stage, List<GameRepresentation> games, TableDetails tableDetails, @Nullable String vpsTableId, @Nullable String vpsVersionId) {
    Stage dialogStage = Dialogs.createStudioDialogStage(stage, AutoFillSelectionController.class, "dialog-autofill-settings.fxml", Messages.get("dialog.auto_fill_settings"), null);
    AutoFillSelectionController controller = (AutoFillSelectionController) dialogStage.getUserData();
    controller.setData(games, tableDetails, vpsTableId, vpsVersionId);
    dialogStage.showAndWait();
    return controller.getTableDetails();
  }

  public static void openAutoMatchAll(List<GameRepresentation> games) {
    if (client.getFrontendService().isFrontendRunning()) {
      if (Dialogs.openFrontendRunningWarning(Studio.stage)) {
        onOpenAutoMatchAll(games);
      }
    }
    else {
      onOpenAutoMatchAll(games);
    }
  }

  private static void onOpenAutoMatchAll(List<GameRepresentation> games) {
    String title = Messages.get("msg.auto_match_table_and_version_for_all", String.valueOf(games.size()));
    String description = Messages.get("dialog.the_table_and_display_name_is_used");
    String hint = Messages.get("dialog.you_may_have_to_adept_the_result");
    AutoMatchDialogController controller = openAutoMatchDialog(title, description, hint, true);
    if (controller.isConfirmed()) {
      ProgressDialog.createProgressDialog(new TableVpsDataAutoMatchProgressModel(games, controller.isOverwriteMatchings(), false, controller.isOverwriteMetadata()));
      EventManager.getInstance().notifyTablesChanged();
    }
  }

  private static AutoMatchDialogController openAutoMatchDialog(String title, String description, String hint, boolean showOverwriteMatchings) {
    Stage stage = Dialogs.createStudioDialogStage(AutoMatchDialogController.class, "dialog-auto-match.fxml", Messages.get("dialog.auto_match"));
    AutoMatchDialogController controller = (AutoMatchDialogController) stage.getUserData();
    controller.setData(title, description, hint, Messages.get("dialog.auto_match"), showOverwriteMatchings);
    stage.showAndWait();
    return controller;
  }

  public static boolean openAutoMatch(List<GameRepresentation> games) {
    if (client.getFrontendService().isFrontendRunning()) {
      if (Dialogs.openFrontendRunningWarning(Studio.stage)) {
        return onOpenAutoMatch(games);
      }
    }
    else {
      return onOpenAutoMatch(games);
    }
    return false;
  }

  private static boolean onOpenAutoMatch(List<GameRepresentation> games) {
    String title = Messages.get("msg.auto_match_table_and_version_for_tables", String.valueOf(games.size()));
    if (games.size() == 1) {
      title = Messages.get("msg.auto_match_table_and_version_for", games.getFirst().getGameDisplayName());
    }

    AutoMatchDialogController controller = openAutoMatchDialog(title, Messages.get("dialog.this_will_overwrite_the_existing_mapping"), Messages.get("dialog.this_action_will_overwrite_the_vps_table"), false);
    if (controller.isConfirmed()) {
      ProgressDialog.createProgressDialog(new TableVpsDataAutoMatchProgressModel(games, true, false, controller.isOverwriteMetadata()));
      return true;
    }
    return false;
  }

  public static boolean openScanAllDialog(List<GameRepresentation> games) {
    String title = Messages.get("msg.re_scan_all_tables", String.valueOf(games.size()));
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, title,
        Messages.get("dialog.scanning_will_try_to_resolve_rom_and"), null, Messages.get("dialog.start_scan"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      ProgressDialog.createProgressDialog(ClearCacheProgressModel.getFullClearCacheModel());
      ProgressDialog.createProgressDialog(new TableScanProgressModel(Messages.get("dialog.scanning_tables"), games));
      return true;
    }
    return false;
  }

  public static void openTableDataDialog(@Nullable TableOverviewController overviewController, GameRepresentation game) {
    openTableDataDialog(overviewController, game, -1);
  }

  /**
   * Opens the table data manager read-only if the frontend is running, as its database must not be written then.
   */
  public static void openTableDataDialog(@Nullable TableOverviewController overviewController, GameRepresentation game, int tab) {
    boolean readOnly = false;
    try {
      readOnly = Studio.client.getFrontendService().isFrontendRunning();
    }
    catch (Exception e) {
      LOG.error("Failed to check if the frontend is running: {}", e.getMessage(), e);
    }
    openTableDataDialog(overviewController, game, tab, readOnly);
  }

  /**
   * Opens the table data manager, asking to stop the frontend first if it is running: the data can only be saved
   * then, otherwise the dialog opens read-only.
   *
   * @return false if the user cancelled
   */
  public static boolean openTableDataDialogCheckFrontend(@Nullable TableOverviewController overviewController, GameRepresentation game) {
    boolean readOnly = false;
    if (Studio.client.getFrontendService().isFrontendRunning()) {
      Dialogs.FrontendRunningChoice choice = Dialogs.openFrontendRunningWarningWithReadOnly(Studio.stage);
      if (choice == Dialogs.FrontendRunningChoice.CANCELLED) {
        return false;
      }
      readOnly = choice == Dialogs.FrontendRunningChoice.READ_ONLY;
    }
    openTableDataDialog(overviewController, game, -1, readOnly);
    return true;
  }

  public static void openTableDataDialog(@Nullable TableOverviewController overviewController, GameRepresentation game, int tab, boolean readOnly) {
    try {
      Stage stage = Dialogs.createStudioDialogStage(TableDataController.class, "dialog-table-data.fxml", Messages.get("dialog.table_data_manager"), "tableDataManager3");
      TableDataController controller = (TableDataController) stage.getUserData();
      controller.setGame(stage, overviewController, game, tab);
      controller.setReadOnly(readOnly);

      FXResizeHelper.install(stage, 30, 6);
      stage.setMinWidth(1045);
      stage.setMaxHeight(1060);
      stage.setMinHeight(TableDataController.MIN_HEIGHT);

      // a size restored from an earlier session must not exceed the screen
      Rectangle2D bounds = Screen.getScreensForRectangle(stage.getX(), stage.getY(), 1, 1).stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
      if (stage.getWidth() > bounds.getWidth()) {
        stage.setWidth(Math.max(stage.getMinWidth(), bounds.getWidth() - 40));
        stage.setX(bounds.getMinX() + 20);
      }
      if (stage.getHeight() > bounds.getHeight()) {
        stage.setHeight(Math.max(stage.getMinHeight(), bounds.getHeight() - 40));
        stage.setY(bounds.getMinY() + 20);
      }

      stage.showAndWait();
    }
    catch (Exception e) {
      LOG.error("Failed to open table data manager: " + e.getMessage(), e);
    }
  }

  public static void openTableImportDialog(GameEmulatorRepresentation emulatorRepresentation) {
    Stage stage = Dialogs.createStudioDialogStage("tableImport", Studio.stage, TableImportController.class, "dialog-table-import.fxml", Messages.get("dialog.table_importer"));
    TableImportController controller = (TableImportController) stage.getUserData();
    controller.setData(stage, emulatorRepresentation);
    stage.showAndWait();
  }

  public static void openWebhooksDialog(@NonNull WebhookSettings settings, @Nullable WebhookSet set) {
    Stage stage = Dialogs.createStudioDialogStage(WebhooksDialogController.class, "dialog-webhook-set.fxml", Messages.get("dialog.webhook_set"));
    WebhooksDialogController controller = (WebhooksDialogController) stage.getUserData();
    controller.setData(settings, set);
    stage.showAndWait();
  }

  public static boolean openIScoredGameRoomDialog(@NonNull IScoredSettings settings, @Nullable IScoredGameRoom gameRoom) {
    Stage stage = Dialogs.createStudioDialogStage(IScoredGameRoomDialogController.class, "dialog-iscored-gameroom.fxml", Messages.get("dialog.iscored_game_room"));
    IScoredGameRoomDialogController controller = (IScoredGameRoomDialogController) stage.getUserData();
    controller.setData(settings, gameRoom);
    stage.showAndWait();
    return controller.getResult();
  }

  public static void openVPSAssetsDialog(GameRepresentation game) {
    Stage stage = Dialogs.createStudioDialogStage(VPSAssetsDialogController.class, "dialog-vps-assets.fxml", Messages.get("dialog.virtual_pinball_spreadsheet_assets"));
    VPSAssetsDialogController controller = (VPSAssetsDialogController) stage.getUserData();
    controller.setGame(stage, game);
    stage.showAndWait();
  }

  public static void openRomUploadDialog(GameEmulatorRepresentation emulator, @Nullable GameRepresentation game, File file, Runnable finalizer) {
    Stage stage = Dialogs.createStudioDialogStage(ROMUploadController.class, "dialog-rom-upload.fxml", Messages.get("dialog.rom_upload"));
    ROMUploadController controller = (ROMUploadController) stage.getUserData();
    controller.setFile(stage, file, null, finalizer);
    if (emulator != null && client.getEmulatorService().isAllVpx(emulator)) {
      // "All VPX Tables" is no emulator the ROM can be installed for: the one of the table or the default of the dialog
      emulator = game != null ? client.getEmulatorService().getGameEmulator(game.getEmulatorId()) : null;
    }
    controller.setSelectedEmulator(emulator);
    controller.setSelectedGame(game);
    stage.showAndWait();
  }

  public static void openPatchUpload(GameRepresentation gameRepresentation, File file, UploaderAnalysis analysis, Runnable finalizer) {
    Stage stage = Dialogs.createStudioDialogStage(PatchUploadController.class, "dialog-patch-upload.fxml", Messages.get("dialog.patch_upload"));
    PatchUploadController controller = (PatchUploadController) stage.getUserData();
    controller.setData(gameRepresentation);
    controller.setFile(stage, file, analysis, finalizer);
    stage.showAndWait();
  }

  public static void openMusicUploadDialog(File file, UploaderAnalysis analysis, int gameId, Runnable finalizer) {
    Stage stage = Dialogs.createStudioDialogStage(MusicUploadController.class, "dialog-music-upload.fxml", Messages.get("dialog.music_upload"));
    MusicUploadController controller = (MusicUploadController) stage.getUserData();
    controller.setGameId(gameId);
    controller.setFile(stage, file, analysis, finalizer);
    stage.showAndWait();
  }

  public static boolean openValidationDialog(List<GameRepresentation> selectedItems, boolean reload) {
    if (selectedItems.isEmpty()) {
      return false;
    }
    String title = Messages.get("msg.re_validate_tables", String.valueOf(selectedItems.size()));
    if (selectedItems.size() == 1) {
      title = Messages.get("msg.re_validate_table", selectedItems.getFirst().getGameDisplayName());
    }

    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, title,
        Messages.get("dialog.this_will_reset_the_dismissed_validations_for"), null);
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      title = Messages.get("msg.re_validating_tables", String.valueOf(selectedItems.size()));
      if (selectedItems.size() == 1) {
        title = Messages.get("msg.re_validating_table", selectedItems.getFirst().getGameDisplayName());
      }

      ProgressDialog.createProgressDialog(new TableValidateProgressModel(title, selectedItems, reload));
      return true;
    }
    return false;
  }

  /**
   * Selects and copies the files of the VPX 10.8 installation that are missing for the given VPX 10.9 table.
   */
  public static void openLegacyAssetsDialog(@NonNull GameRepresentation game) {
    Stage stage = Dialogs.createStudioDialogStage("legacyAssets", Studio.stage, LegacyAssetsController.class, "dialog-legacy-assets.fxml", Messages.get("dialog.legacy_assets"));
    LegacyAssetsController controller = (LegacyAssetsController) stage.getUserData();
    controller.setData(stage, game);
    stage.showAndWait();
  }

  public static void openDismissAllDialog(GameRepresentation gameRepresentation) {
    Stage stage = WidgetFactory.createDialogStage(DismissAllController.class, Studio.stage, Messages.get("dialog.dismiss_validation_errors"), "dialog-dismiss-all.fxml");
    DismissAllController controller = (DismissAllController) stage.getUserData();
    controller.setGame(gameRepresentation);
    stage.showAndWait();
  }

  public static boolean openDefaultBackgroundUploadDialog(GameRepresentation game) {
    Stage stage = Dialogs.createStudioDialogStage(DefaultBackgroundUploadController.class, "dialog-background-picture-upload.fxml", Messages.get("dialog.default_background_upload"));
    DefaultBackgroundUploadController controller = (DefaultBackgroundUploadController) stage.getUserData();
    controller.setGame(game);
    stage.showAndWait();

    return controller.uploadFinished();
  }

  public static void openMediaDialog(@NonNull Stage parent, @Nullable FrontendMediaItemRepresentation item) {
    if (item == null) {
      return;
    }

    Stage stage = Dialogs.createStudioDialogStage(parent, MediaPreviewController.class, "dialog-media-preview.fxml", Messages.get("msg.screen", String.valueOf(item.getScreen())), "dialog-media-preview");
    MediaPreviewController controller = (MediaPreviewController) stage.getUserData();
    controller.setData(stage, item, false);

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(800);
    stage.setMinHeight(600);

    stage.showAndWait();
  }

  public static void openMediaDialog(@NonNull Stage parent, @NonNull String title, @NonNull String url, @NonNull String mimeType) {
    Stage stage = Dialogs.createStudioDialogStage(parent, MediaPreviewController.class, "dialog-media-preview.fxml", title, "dialog-media-preview");
    MediaPreviewController controller = (MediaPreviewController) stage.getUserData();
    controller.setData(stage, url, mimeType);

    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(800);
    stage.setMinHeight(600);

    stage.showAndWait();
  }
}
