package de.mephisto.vpin.ui.backglassmanager;

import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.restclient.directb2s.ScoreViewDmdResult;
import de.mephisto.vpin.restclient.vpx.DmdWindows;
import de.mephisto.vpin.restclient.vpx.NixieLayout;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.validation.BackglassValidationCode;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.backglassmanager.dialogs.BackglassBulkImportType;
import de.mephisto.vpin.ui.backglassmanager.dialogs.BackglassManagerDialogs;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.TablesSidebarDirectB2SController;
import de.mephisto.vpin.ui.tables.dialogs.FrontendMediaUploadProgressModel;
import de.mephisto.vpin.ui.tables.models.*;
import de.mephisto.vpin.ui.tables.panels.BaseSideBarController;
import de.mephisto.vpin.ui.tables.panels.PlayButtonController;
import de.mephisto.vpin.ui.tables.validation.BackglassValidationTexts;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FileDragEventHandler;
import de.mephisto.vpin.ui.util.GridRows;
import de.mephisto.vpin.ui.util.JFXHelper;
import de.mephisto.vpin.ui.util.LocalizedValidation;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import de.mephisto.vpin.ui.util.StudioFolderChooser;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import javafx.application.Platform;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.embed.swing.SwingFXUtils;
import javafx.event.ActionEvent;
import javafx.event.Event;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.RenderedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.stage;

/**
 *
 */
public class BackglassManagerSidebarController extends BaseSideBarController<DirectB2S> implements Initializable {

  private final static Logger LOG = LoggerFactory.getLogger(BackglassManagerController.class);

  private static final int MAX_FAILED_FILES = 10;

  private final Debouncer debouncer = new Debouncer();

  /**
   * Incremented on each setData(), to detect answers of a former selection
   */
  private int setDataGeneration = 0;

  /**
   * The game whose table settings are loaded, to detect answers of a former selection
   */
  private int requestedSettingsGameId = -1;
  public static final int DEBOUNCE_MS = 100;

  @FXML
  private Label titleLabel;

  @FXML
  private Button openBtn;

  @FXML
  private Button vpsOpenBtn;

  @FXML
  private HBox validationError;
  @FXML
  private Label validationErrorLabel;
  @FXML
  private Label validationErrorText;
  @FXML
  private Button validationUploadDmdBtn;
  @FXML
  private Button validationServerBtn;
  @FXML
  private Button validationPlaceDmdBtn;
  @FXML
  private Button validationNixieBtn;
  @FXML
  private Button validationDmdPositionBtn;

  @FXML
  private Label nameLabel;

  @FXML
  private Label filenameLabel;

  @FXML
  private Label typeLabel;

  @FXML
  private Label authorLabel;

  @FXML
  private Label artworkLabel;

  @FXML
  private Label grillLabel;

  @FXML
  private Label b2sElementsLabel;

  @FXML
  private Label scoresLabel;

  @FXML
  private Label playersLabel;

  @FXML
  private Label bulbsLabel;

  @FXML
  private Label filesizeLabel;

  @FXML
  private Label resolutionLabel;

  @FXML
  private Label dmdResolutionLabel;

  @FXML
  private Label fullDmdLabel;

  @FXML
  private Label modificationDateLabel;

  @FXML
  private Pane loaderStackImages;

  @FXML
  private StackPane thumbnailImagePane;

  @FXML
  private ImageView thumbnailImage;

  @FXML
  private Label thumbnailEmptyLabel;

  @FXML
  private ProgressIndicator thumbnailProgress;

  @FXML
  private StackPane dmdThumbnailImagePane;

  @FXML
  private ImageView dmdThumbnailImage;

  @FXML
  private VBox dmdEmptyBox;

  @FXML
  private Button uploadDMDEmptyBtn;

  @FXML
  private Button useScoreViewAssetBtn;

  @FXML
  private MenuItem useScoreViewAssetItem;

  @FXML
  private ProgressIndicator dmdThumbnailProgress;

  @FXML
  private Pane noneActiveInfo;

  @FXML
  private Button downloadBackglassBtn;
  @FXML
  private SplitMenuButton useAsMediaBackglassBtn;

  @FXML
  private Button placeDmdBtn;
  @FXML
  private Button uploadDMDBtn;
  @FXML
  private Button downloadDMDBtn;
  @FXML
  private SplitMenuButton useAsMediaDMDBtn;
  @FXML
  private Button deleteDMDBtn;

  @FXML
  private VBox versionPane;

  @FXML
  private CheckBox activateCheckbox;

  @FXML
  private CheckBox randomizeCheckbox;

  @FXML
  private ComboBox<String> directB2SCombo;
  @FXML
  private Label directB2SLabel;

  //-- Editors

  @FXML
  private ComboBox<B2SVisibility> hideGrill;

  @FXML
  private CheckBox hideB2SDMD;

  @FXML
  private CheckBox hideScoreViewCheckbox;

  @FXML
  private CheckBox hideB2SBackglass;

  @FXML
  private ComboBox<B2SVisibility> hideDMD;

  @FXML
  private Spinner<Integer> skipLampFrames;

  @FXML
  private Spinner<Integer> skipGIFrames;

  @FXML
  private Spinner<Integer> skipSolenoidFrames;

  @FXML
  private Spinner<Integer> skipLEDFrames;

  @FXML
  private CheckBox lightBulbOn;

  @FXML
  private ComboBox<B2SStartAsExe> startAsExe;

  @FXML
  private Label startAsExeServerLabel;

  @FXML
  private ComboBox<B2SGlowing> glowing;

  @FXML
  private ComboBox<B2SLedType> usedLEDType;

  @FXML
  private ComboBox<B2SDualMode> dualModes;

  @FXML
  private ComboBox<B2SVisibility> startBackground;

  @FXML
  private ComboBox<B2SFormPosition> formToPosition;

  @FXML
  private CheckBox formNoFocus;

  @FXML
  private Pane backglassPluginPane;

  @FXML
  private ComboBox<String> backglassPluginCombo;

  @FXML
  private Label backglassPluginWarning;

  @FXML
  private Label b2sPluginHint;

  @FXML
  private VBox dmdWindowsTile;

  @FXML
  private GridPane dmdWindowsGrid;

  @FXML
  private ComboBox<Integer> scoreViewCombo;

  @FXML
  private ComboBox<Integer> tableScoreViewCombo;

  @FXML
  private Label vpinMameWindowLabel;

  @FXML
  private CheckBox vpinMameWindowCheckbox;

  @FXML
  private Label virtualDmdLabel;

  @FXML
  private CheckBox virtualDmdCheckbox;

  @FXML
  private Label dmdWindowsHint;

  @FXML
  private MenuItem dmdPositionItem;

  @FXML
  private MenuItem editTableIniItem;

  @FXML
  private MenuItem vpinMameSetupItem;

  @FXML
  private MenuItem editDmdDeviceIniItem;

  @FXML
  private MenuItem dmdPreferencesItem;

  @FXML
  private VBox nixieTile;

  @FXML
  private Label nixieStateLabel;

  @FXML
  private Label nixieRendererLabel;

  @FXML
  private Label nixieStyleLabel;

  @FXML
  private CheckBox lcdTableCheckbox;

  @FXML
  private Button nixieBtn;

  @FXML
  private VBox frameSkippingTile;

  @FXML
  private VBox launchTile;

  @FXML
  private Button reloadBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Label gameLabel;

  @FXML
  private Label gameFilenameLabel;

  @FXML
  private Label gameIdLabel;

  @FXML
  private Label emulatorNameLabel;

  @FXML
  private Button editIniBtn;

  //-------------
  private GameRepresentation game;
  /** the default ScoreView (FullDMD) asset of the game, null if there is none */
  @Nullable
  private FrontendMediaItemRepresentation scoreViewAsset;

  private DirectB2S directb2s;
  private DirectB2SData tableData;
  private DirectB2STableSettings tableSettings;
  private BackglassPluginSelector backglassPluginSelector;
  private int refreshingCounter;
  private String latestSelection;

  private BackglassManagerController backglassManagerController;

  private ChangeListener<Boolean> activationChangeListener = (observable, oldValue, newValue) -> {
    latestSelection = null;
    if (newValue) {
      setDirectB2SDefault();
    }
    else {
      setDirectB2SDisabled();
    }
  };

  //------------------------------------------------ OPERATIONS ON BACKGLASS ---

  @FXML
  void onBackglassDelete(Event e) {
    try {
      DirectB2SModel selection = backglassManagerController.getSelectedModel();
      String selectedVersion = getSelectedVersion();
      if (selection != null && selectedVersion != null) {
        Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_backglass"), Messages.get("msg.delete_backglass_file", String.valueOf(selectedVersion)), null, Messages.get("common.delete"));
        if (result.isPresent() && result.get().equals(ButtonType.OK)) {
          int emulatorId = getEmulatorId();
          GameRepresentation targetGame = game;
          JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().deleteBackglassVersion(emulatorId, selectedVersion))
              .thenAcceptLater(b2s -> BackglassManagerControllerUtils.notifyChange(emulatorId, selectedVersion, targetGame))
              .onErrorLater(ex -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_delete_backglass_file", ex.getMessage())));
        }
      }
    }
    catch (Exception ex) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_delete_backglass_file", ex.getMessage()));
    }
  }

  @FXML
  void onBackglassDownload() {
    if (tableData != null && tableData.isBackgroundAvailable()) {
      try (InputStream in = client.getBackglassServiceClient().getDirectB2sPreviewBackground(tableData, true)) {
        export(in);
      }
      catch (IOException ioe) {
        LOG.error("Cannot download background image for backglass " + tableData, ioe);
      }
    }
  }

  @FXML
  void onDMDUpload() {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_dmd_image"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("dialog.filter_image"), "*.png", "*.jpg", "*.jpeg"));

    int emulatorId = getEmulatorId();
    String selectedVersion = getSelectedVersion();
    GameRepresentation targetGame = game;
    File selection = fileChooser.showOpenDialog(stage);
    if (selection != null) {
      BackglassManagerControllerUtils.updateDMDImage(emulatorId, selectedVersion, targetGame, selection);
    }
  }

  /**
   * Uses the default ScoreView asset of the table as DMD image, asks only if there is an image to replace
   */
  @FXML
  void onUseScoreViewAsset() {
    GameRepresentation targetGame = game;
    FrontendMediaItemRepresentation item = scoreViewAsset;
    String selectedVersion = getSelectedVersion();
    if (targetGame == null || item == null || selectedVersion == null) {
      return;
    }
    if (isDmdImageAvailable()) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("backglass.use_scoreview_asset.replace_title"),
          Messages.get("backglass.use_scoreview_asset.replace", item.getName()), null, Messages.get("dialog.overwrite"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return;
      }
    }
    BackglassManagerControllerUtils.useMediaAsDMDImage(getEmulatorId(), selectedVersion, targetGame, item);
  }

  private void loadScoreViewAsset(@NonNull GameRepresentation game) {
    if (!Features.MEDIA_ENABLED) {
      return;
    }
    JFXFuture.supplyAsync(() -> {
          FrontendMediaRepresentation media = client.getGameMediaService().getGameMedia(game.getId());
          if (media == null) {
            return null;
          }
          FrontendMediaItemRepresentation item = media.getDefaultMediaItem(VPinScreen.Menu);
          if (item == null) {
            // only VPX 10.9 has a single score window, for others the DMD media is a plain DMD
            GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
            if (Features.IS_STANDALONE || (emulator != null && emulator.isVpx109Emulator())) {
              item = media.getDefaultMediaItem(VPinScreen.DMD);
            }
          }
          return item;
        })
        .thenAcceptLater(item -> {
          // ignore the answer when another backglass has been selected meanwhile
          if (this.game == game) {
            setScoreViewAsset(item);
          }
        })
        .onErrorLater(ex -> LOG.error("Cannot load the media of {}: {}", game.getGameDisplayName(), ex.getMessage()));
  }

  private void setScoreViewAsset(@Nullable FrontendMediaItemRepresentation item) {
    this.scoreViewAsset = item;
    useScoreViewAssetBtn.setVisible(item != null);
    if (item != null) {
      Tooltip tooltip = new Tooltip(Messages.get("backglass.use_scoreview_asset.tooltip", item.getName()));
      tooltip.setWrapText(true);
      tooltip.setPrefWidth(400);
      useScoreViewAssetBtn.setTooltip(tooltip);
    }
  }

  /**
   * VPX 10.9: places the DMD on the DMD image for the B2S plugin, for this backglass or for all backglasses of the
   * emulator that need one
   */
  @FXML
  void onPlaceScoreViewDmd() {
    String selectedVersion = getSelectedVersion();
    if (directb2s == null || selectedVersion == null || tableData == null) {
      return;
    }
    int emulatorId = getEmulatorId();
    int gameId = directb2s.getGameId();
    JFXFuture.supplyAsync(() -> client.getVpxService().getScoreViewCheck(emulatorId, gameId))
        .thenAcceptLater(scoreView -> {
          // another backglass has been selected meanwhile
          if (directb2s != null && getEmulatorId() == emulatorId && selectedVersion.equals(getSelectedVersion())) {
            placeScoreViewDmd(emulatorId, gameId, selectedVersion, scoreView);
          }
        })
        .onErrorLater(ex -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage()));
  }

  /**
   * The DMD is only visible if B2S draws the ScoreView: offers to change the priorities if Nixie does, in the ini of the
   * table if it has own ones
   */
  private void placeScoreViewDmd(int emulatorId, int gameId, String selectedVersion, VpxSettingsCheck.@Nullable DisplayCheck scoreView) {
    boolean hidden = scoreView != null && !scoreView.hasB2SBeforeNixie();
    boolean tablePriorities = scoreView != null && scoreView.isTablePriorities();
    if (nixieSettings != null && (nixieSettings.isOwnLayout() || (nixieSettings.isLcdTable() && hidden))) {
      WidgetFactory.showInformation(Studio.stage, Messages.get("backglass.sidebar.place_dmd"), Messages.get("backglass.place_dmd.nixie"));
      return;
    }
    String help1 = Messages.get("backglass.place_dmd.help1");
    if (scoreView != null && !scoreView.isEnabled()) {
      help1 += " " + Messages.get("backglass.place_dmd.scoreview_disabled");
    }
    String title = Messages.get("backglass.place_dmd.title");
    String help2 = Messages.get("backglass.place_dmd.help2") + "\n" + Messages.get("backglass.place_dmd.backup");
    String thisBackglass = Messages.get("backglass.place_dmd.this_backglass");
    String allBackglasses = Messages.get("backglass.place_dmd.all_backglasses");

    boolean all;
    boolean prioritize = false;
    if (hidden) {
      ConfirmationResult result = WidgetFactory.showConfirmationWithCheckboxAndCancel(Studio.stage, title, thisBackglass, allBackglasses,
          help1, help2 + "\n\n" + Messages.get(tablePriorities ? "backglass.place_dmd.priority_help_table" : "backglass.place_dmd.priority_help"), Messages.get("backglass.place_dmd.priority"), true);
      if (!result.isOkClicked() && !result.isApplyClicked()) {
        return;
      }
      all = result.isApplyClicked();
      prioritize = result.isChecked();
    }
    else {
      Optional<ButtonType> result = WidgetFactory.showConfirmationWithOption(Studio.stage, title, help1, help2, thisBackglass, allBackglasses);
      if (result.isEmpty() || !(result.get().equals(ButtonType.OK) || result.get().equals(ButtonType.APPLY))) {
        return;
      }
      all = result.get().equals(ButtonType.APPLY);
    }

    if (all) {
      placeAllScoreViewDmds(emulatorId, gameId, prioritize);
      return;
    }

    boolean changePriority = prioritize;
    boolean alreadyPlaced = tableData != null && tableData.getDmdDisplays() > 0;
    GameRepresentation targetGame = game;
    JFXFuture.supplyAsync(() -> {
          if (changePriority) {
            client.getVpxService().prioritizeB2SOnScoreView(emulatorId, gameId);
          }
          return alreadyPlaced ? ScoreViewDmdResult.SKIPPED : client.getBackglassServiceClient().placeScoreViewDmd(emulatorId, selectedVersion);
        })
        .thenAcceptLater(placeResult -> {
          boolean placed = placeResult != null && placeResult.isPlaced();
          if (!alreadyPlaced && placeResult == ScoreViewDmdResult.SKIPPED) {
            WidgetFactory.showInformation(Studio.stage, Messages.get("backglass.sidebar.place_dmd"), Messages.get("backglass.place_dmd.nixie"));
          }
          else if (!placed && !alreadyPlaced) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("backglass.place_dmd.failed"));
          }
          else if (alreadyPlaced && !changePriority) {
            WidgetFactory.showInformation(Studio.stage, title, Messages.get("backglass.place_dmd.already_placed"));
          }

          // the priority changes the validation of all backglasses, unless it is the one of the table
          if (changePriority && !tablePriorities) {
            getBackglassManagerController().doReload();
          }
          else if (placed || changePriority) {
            BackglassManagerControllerUtils.notifyChange(emulatorId, selectedVersion, targetGame);
          }

          if (placed && placeResult.isEstimated()) {
            showDmdEstimated(targetGame, placeResult == ScoreViewDmdResult.PLACED_UNCERTAIN);
          }
        })
        .onErrorLater(ex -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage()));
  }

  /**
   * The DMD is only centered on the image or on an uncertain area: offers to correct its position. The dialog edits the backglass of a table.
   */
  private void showDmdEstimated(@Nullable GameRepresentation targetGame, boolean uncertain) {
    String title = Messages.get(uncertain ? "tables.b2s_dmd.uncertain" : "tables.b2s_dmd.estimated");
    String text = Messages.get(uncertain ? "tables.b2s_dmd.uncertain_text" : "tables.b2s_dmd.estimated_text");
    if (targetGame == null) {
      WidgetFactory.showInformation(Studio.stage, title, text);
      return;
    }
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, title, text, null, Messages.get("backglass.directb2s_admin.dmd_position"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      TableDialogs.openDMDPositionDialog(targetGame, getBackglassManagerController());
    }
  }

  private void placeAllScoreViewDmds(int emulatorId, int gameId, boolean changePriority) {
    JFXFuture.supplyAsync(() -> {
          if (changePriority) {
            client.getVpxService().prioritizeB2SOnScoreView(emulatorId, gameId);
          }
          return client.getBackglassServiceClient().getBackglasses().stream()
              .filter(b -> b.getEmulatorId() == emulatorId && b.isEnabled() && b.getVersion(0) != null)
              .toList();
        })
        .thenAcceptLater(backglasses -> {
          BackglassManagerPlaceDmdProgressModel model = new BackglassManagerPlaceDmdProgressModel(backglasses);
          ProgressResultModel progress = ProgressDialog.createProgressDialog(model);

          StringBuilder summary = new StringBuilder(Messages.get("backglass.place_dmd.done", String.valueOf(model.getPlaced())));
          if (progress.isCancelled()) {
            summary.append(" ").append(Messages.get("backglass.place_dmd.cancelled"));
          }
          if (model.getPlaced() > 0) {
            summary.append("\n").append(Messages.get("backglass.place_dmd.backup"));
          }
          String details = formatFiles("backglass.place_dmd.estimated_files", model.getEstimated())
              + formatFiles("backglass.place_dmd.failed_files", model.getFailed());
          WidgetFactory.showInformation(Studio.stage, Messages.get("backglass.sidebar.place_dmd"), summary.toString(), details.isEmpty() ? null : details);
          getBackglassManagerController().doReload();
        })
        .onErrorLater(ex -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage()));
  }

  private static String formatFiles(@NonNull String messageKey, @NonNull List<DirectB2S> files) {
    if (files.isEmpty()) {
      return "";
    }
    return "\n" + Messages.get(messageKey, String.valueOf(files.size())) + "\n"
        + files.stream().limit(MAX_FAILED_FILES).map(b -> "- " + b.getName()).collect(Collectors.joining("\n"))
        + (files.size() > MAX_FAILED_FILES ? "\n…" : "") + "\n";
  }

  @FXML
  void onDMDDownload() {
    if (tableData != null && tableData.isDmdImageAvailable()) {
      try (InputStream in = client.getBackglassServiceClient().getDirectB2sDmd(tableData)) {
        export(in);
      }
      catch (IOException ioe) {
        LOG.error("Cannot download DMD image for backglass " + tableData, ioe);
      }
    }
  }

  @FXML
  void onBackglassUseAsMedia() {
    if (tableData != null && tableData.isBackgroundAvailable() && game != null) {
      try (InputStream in = client.getBackglassServiceClient().getDirectB2sPreviewBackground(tableData, false)) {
        Image img = new Image(in);
        uploadImageAsMedia(game, VPinScreen.BackGlass, Messages.get("dialog.screen_backglass"), img);
      }
      catch (IOException ioe) {
        LOG.error("Cannot download backglass and set as backglass media image for backglass " + tableData, ioe);
      }
    }
  }

  @FXML
  void onBackglassBulkImport() {
    BackglassManagerDialogs.openBulkImport(getEmulatorId(), BackglassBulkImportType.BACKGLASS);
  }

  @FXML
  void onDMDBulkImport() {
    BackglassManagerDialogs.openBulkImport(getEmulatorId(), BackglassBulkImportType.DMD);
  }

  @FXML
  void onDMDUseAsMedia() {
    if (tableData != null && tableData.isDmdImageAvailable() && game != null) {
      try (InputStream in = client.getBackglassServiceClient().getDirectB2sDmd(tableData)) {
        Image img = new Image(in);
        uploadImageAsMedia(game, VPinScreen.Menu, "DMD", img);
      }
      catch (IOException ioe) {
        LOG.error("Cannot download DMD and set as DMD media image for backglass " + tableData, ioe);
      }
    }
  }

  private void uploadImageAsMedia(@NonNull GameRepresentation game, VPinScreen screen, String screenName, Image img) throws IOException {
    Path tmp = Files.createTempFile("tmp_" + screen, ".png");
    RenderedImage renderedImage = SwingFXUtils.fromFXImage(img, null);
    ImageIO.write(renderedImage, "png", tmp.toFile());

    FrontendMediaRepresentation medias = client.getGameMediaService().getGameMedia(game.getId());
    boolean append = false;

    Optional<FrontendMediaItemRepresentation> existingImage = medias.getMediaItems(screen).stream().filter(m -> m.getMimeType().contains("image")).findAny();
    if (existingImage.isPresent()) {
      Optional<ButtonType> buttonType = WidgetFactory.showConfirmationWithOption(Studio.stage, Messages.get("msg.replace_media", screenName),
          Messages.get("msg.a_media_asset_already_exists", screenName),
          Messages.get("dialog.append_new_asset_or_overwrite_existing_asset"), Messages.get("dialog.overwrite"), Messages.get("dialog.append"));
      if (buttonType.isPresent() && buttonType.get().equals(ButtonType.OK)) {
      }
      else if (buttonType.isPresent() && buttonType.get().equals(ButtonType.APPLY)) {
        append = true;
      }
      else {
        return;
      }
    }
    else {
      Optional<ButtonType> buttonType = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.copy_in_media", screenName),
          Messages.get("msg.add_the_image_as_media_asset", screenName), null, Messages.get("dialog.copy"));
      if (buttonType.isPresent() && buttonType.get().equals(ButtonType.OK)) {
      }
      else {
        return;
      }
    }
    FrontendMediaUploadProgressModel model = new FrontendMediaUploadProgressModel(game,
        Messages.get("dialog.screen_media_upload", screenName), List.of(tmp.toFile()), screen, append, null);
    ProgressDialog.createProgressDialog(model);
    if (this.game == game) {
      loadScoreViewAsset(game);
    }
  }

  @FXML
  void onDMDDelete() {
    if (tableData == null) {
      return;
    }
    int emulatorId = getEmulatorId();
    String selectedVersion = getSelectedVersion();
    GameRepresentation targetGame = game;
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_dmd_image"),
        Messages.get("msg.delete_dmd_image_from_backglass", tableData.getFilename()), null, Messages.get("common.delete"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      BackglassManagerControllerUtils.deleteDMDImage(emulatorId, selectedVersion, targetGame);
    }
  }

  @FXML
  void onIniEdit() {
    GameRepresentation targetGame = game;
    if (targetGame != null && targetGame.getIniPath() != null) {
      String path = targetGame.getIniPath();
      TextEditorFile file = new TextEditorFile(TextEditorFileTypes.LOCAL_GAME_FILE);
      file.setFileId(String.valueOf(targetGame.getId()));
      file.setPath(path);
      if (Dialogs.openTextEditor(file, FilenameUtils.getName(path))) {
        EventManager.getInstance().notifyTableChange(targetGame.getId(), targetGame.getRom());
        reloadDmdWindows();
      }
    }
  }

  void onGameLaunch() {
    if (game != null) {
      PlayButtonController.onPlay(game, null, null);
    }
  }

  @FXML
  private void onRandomize() {
    GameRepresentation targetGame = game;
    if (targetGame == null) {
      return;
    }
    boolean randomize = randomizeCheckbox.isSelected();
    JFXFuture
        .supplyAsync(() -> {
          // saving writes other fields too, so never save the outdated game of the sidebar
          GameRepresentation current = client.getGameService().getGame(targetGame.getId());
          current.setBackglassRandomized(randomize);
          return client.getGameService().saveGame(current);
        })
        .thenAcceptLater(saved -> EventManager.getInstance().notifyTableChange(targetGame.getId(), null))
        .onErrorLater(e -> {
          if (game == targetGame) {
            randomizeCheckbox.setSelected(!randomize);
          }
          WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("backglass.sidebar.randomize.failed"), e.getMessage());
        });
  }

  private void setDirectB2SDefault() {
    DirectB2S selectedItem = backglassManagerController.getSelection();
    String selectedVersion = getSelectedVersion();
    if (selectedItem != null && selectedVersion != null) {
      JFXFuture
          .supplyAsync(() -> client.getBackglassServiceClient().setBackglassAsDefault(selectedItem.getEmulatorId(), selectedVersion))
          .thenAcceptLater((b2s) -> {
            BackglassManagerControllerUtils.notifyChange(b2s);
          })
          .onErrorLater((e) -> WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.cannot_set_as_default", String.valueOf(selectedVersion)), e.getMessage()));
    }
  }

  private void setDirectB2SDisabled() {
    DirectB2S selectedItem = backglassManagerController.getSelection();
    String selectedVersion = getSelectedVersion();
    if (selectedItem != null && selectedVersion != null) {
      JFXFuture
          .supplyAsync(() -> client.getBackglassServiceClient().disableBackglass(selectedItem.getEmulatorId(), selectedVersion))
          .thenAcceptLater((b2s) -> {
            BackglassManagerControllerUtils.notifyChange(b2s);
          })
          .onErrorLater((e) -> WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.cannot_set_as_default", String.valueOf(selectedVersion)), e.getMessage()));
    }
  }

  private void export(InputStream in) {
    if (in != null) {
      StudioFolderChooser chooser = new StudioFolderChooser();
      chooser.setTitle(Messages.get("dialog.select_target_folder"));
      File targetFolder = chooser.showOpenDialog(stage);

      if (targetFolder != null) {
        try {
          File targetFile = new File(targetFolder, this.tableData.getName() + ".png");
          targetFile = FileUtils.uniqueFile(targetFile);
          FileOutputStream fileOutputStream = new FileOutputStream(targetFile);
          IOUtils.copy(in, fileOutputStream);
          fileOutputStream.close();

          WidgetFactory.showInformation(stage, Messages.get("dialog.export_finished"), Messages.get("msg.written", targetFile.getName()));
        }
        catch (IOException e) {
          LOG.error("Failed to download backglass image: " + e.getMessage(), e);
          WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.failed_to_download_backglass_image", e.getMessage()));
        }
      }
    }
  }

  //------------------------------------------------ CONTEXT MENU STATE ---
  // the context menu of the backglass list offers the actions of this sidebar with the same enabled state

  boolean isActivationAvailable() {
    return activateCheckbox.isVisible() && !activateCheckbox.isDisable();
  }

  boolean isActiveVersion() {
    return activateCheckbox.isSelected();
  }

  void toggleActivation() {
    activateCheckbox.setSelected(!activateCheckbox.isSelected());
  }

  boolean isBackglassImageAvailable() {
    return !downloadBackglassBtn.isDisable();
  }

  boolean isDmdUploadAvailable() {
    return !uploadDMDBtn.isDisable();
  }

  boolean isDmdImageAvailable() {
    return !downloadDMDBtn.isDisable();
  }

  boolean isScoreViewAssetAvailable() {
    return scoreViewAsset != null && isDmdUploadAvailable();
  }

  boolean isGameAvailable() {
    return game != null;
  }

  boolean isVpsAvailable() {
    return !vpsOpenBtn.isDisable();
  }

  boolean isFileOpenAvailable() {
    return openBtn.isVisible() && !openBtn.isDisable();
  }

  //------------------------------------------------ EVENT CASCADING ---

  @FXML
  protected void onReload(ActionEvent e) {
    getBackglassManagerController().onBackglassReload(e);
  }

  @FXML
  private void onOpen() {
    getBackglassManagerController().onOpen();
  }

  @FXML
  private void onVpsOpen() {
    getBackglassManagerController().onVpsOpen();
  }

  @FXML
  private void onValidationSettings() {
    PreferencesController.open("validators_backglass");
  }

  //------------------------------------------------ EVENT CASCADING ---

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    // reloads the table settings too
    backglassPluginSelector = new BackglassPluginSelector(backglassPluginPane, backglassPluginCombo, backglassPluginWarning, gameId -> {
      if (requestedSettingsGameId == gameId) {
        refreshTableSettings(gameId);
      }
      BackglassManagerControllerUtils.notifyChange(-1, null, gameId);
    });

    versionPane.managedProperty().bindBidirectional(versionPane.visibleProperty());
    directB2SCombo.managedProperty().bindBidirectional(directB2SCombo.visibleProperty());
    directB2SLabel.managedProperty().bindBidirectional(directB2SLabel.visibleProperty());
    noneActiveInfo.managedProperty().bindBidirectional(noneActiveInfo.visibleProperty());
    validationError.managedProperty().bindBidirectional(validationError.visibleProperty());
    validationUploadDmdBtn.managedProperty().bindBidirectional(validationUploadDmdBtn.visibleProperty());
    validationServerBtn.managedProperty().bindBidirectional(validationServerBtn.visibleProperty());
    validationPlaceDmdBtn.managedProperty().bindBidirectional(validationPlaceDmdBtn.visibleProperty());
    validationNixieBtn.managedProperty().bindBidirectional(validationNixieBtn.visibleProperty());
    validationDmdPositionBtn.managedProperty().bindBidirectional(validationDmdPositionBtn.visibleProperty());
    placeDmdBtn.managedProperty().bindBidirectional(placeDmdBtn.visibleProperty());
    placeDmdBtn.setVisible(false);
    useScoreViewAssetBtn.managedProperty().bind(useScoreViewAssetBtn.visibleProperty());
    useScoreViewAssetBtn.disableProperty().bind(uploadDMDEmptyBtn.disableProperty());
    useAsMediaDMDBtn.setOnShowing(e -> useScoreViewAssetItem.setDisable(!isScoreViewAssetAvailable()));
    editIniBtn.managedProperty().bindBidirectional(editIniBtn.visibleProperty());
    openBtn.managedProperty().bindBidirectional(openBtn.visibleProperty());
    activateCheckbox.managedProperty().bindBidirectional(activateCheckbox.visibleProperty());
    randomizeCheckbox.managedProperty().bindBidirectional(randomizeCheckbox.visibleProperty());
    openBtn.setVisible(client.getSystemService().isLocal());
    validationError.setVisible(false);

    // the images follow the width of their tiles (two tiles share the sidebar width)
    thumbnailImage.fitWidthProperty().bind(thumbnailImagePane.widthProperty().subtract(16));
    dmdThumbnailImage.fitWidthProperty().bind(dmdThumbnailImagePane.widthProperty().subtract(16));

    if (!Features.MEDIA_ENABLED) {
      useAsMediaBackglassBtn.setVisible(false);
      useAsMediaBackglassBtn.setManaged(false);
      useAsMediaDMDBtn.setVisible(false);
      useAsMediaDMDBtn.setManaged(false);
    }

    activateCheckbox.selectedProperty().addListener(activationChangeListener);
    directB2SCombo.valueProperty().addListener((obs, o, n) -> {
      if (refreshingCounter > 0) {
        return;
      }
      latestSelection = n;
      String selectedVersion = getSelectedVersion();
      if (selectedVersion != null) {
        int emulatorId = getEmulatorId();
        // the one of the former version
        tableData = null;
        refreshTableData(null);
        // parsing a big backglass takes time, never on the FX thread
        JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().getDirectB2SData(emulatorId, selectedVersion))
            .thenAcceptLater(data -> {
              // ignore the answer when another version has been selected meanwhile
              if (data != null && selectedVersion.equals(getSelectedVersion())) {
                tableData = data;
                refreshTableData(tableData);
              }
            })
            .onErrorLater(ex -> LOG.error("Cannot load backglass {}: {}", selectedVersion, ex.getMessage()));
      }
      refreshStatusCheckbox();
    });

    hideGrill.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.VISIBILITIES));
    hideGrill.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setHideGrill(t1.getId()));
      }
    });

    hideB2SDMD.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setHideB2SDMD(newValue));
      }
    });

    hideB2SBackglass.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setHideB2SBackglass(newValue));
      }
    });

    hideDMD.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.VISIBILITIES));
    hideDMD.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setHideDMD(t1.getId()));
      }
    });

    SpinnerValueFactory.IntegerSpinnerValueFactory factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 0);
    skipLampFrames.setValueFactory(factory);
    skipLampFrames.valueProperty().addListener((observableValue, integer, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        debounceAndSave("skipLampFrames", s -> s.setLampsSkipFrames(t1));
      }
    });

    factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 0);
    skipGIFrames.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        debounceAndSave("skipGIFrames", s -> s.setGiStringsSkipFrames(t1));
      }
    });

    factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 0);
    skipSolenoidFrames.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        debounceAndSave("skipSolenoidFrames", s -> s.setSolenoidsSkipFrames(t1));
      }
    });

    factory = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 0);
    skipLEDFrames.setValueFactory(factory);
    factory.valueProperty().addListener((observableValue, integer, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        debounceAndSave("skipLEDFrames", s -> s.setLedsSkipFrames(t1));
      }
    });

    glowing.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.GLOWINGS));
    glowing.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setGlowIndex(t1 != null ? t1.getId() : -1));
      }
    });

    startAsExe.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.START_AS_EXE));
    startAsExe.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setStartAsEXE(newValue != null ? newValue.getId() : 2));
      }
    });

    lightBulbOn.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setGlowBulbOn(newValue));
      }
    });

    usedLEDType.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.TABLE_LED_TYPES));
    usedLEDType.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> {
          s.setUsedLEDType(t1 != null ? t1.getId() : 0);
          boolean rendered = t1 != null && t1.getId() == 1;
          glowing.setDisable(rendered);
          lightBulbOn.setDisable(rendered);
          if (rendered) {
            // not available for rendered LEDs, saved together with the LED type
            s.setGlowBulbOn(false);
            refreshingCounter++;
            lightBulbOn.setSelected(false);
            refreshingCounter--;
          }
        });
      }
    });

    dualModes.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.DUAL_MODES));
    dualModes.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> {
          s.setDualMode(t1 != null ? t1.getId() : 0);
        });
      }
    });

    startBackground.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.VISIBILITIES));
    startBackground.valueProperty().addListener((observableValue, aBoolean, t1) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setStartBackground(t1.getId()));
      }
    });

    formToPosition.setItems(FXCollections.observableList(TablesSidebarDirectB2SController.FORM_POSITIONS));
    formToPosition.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setFormToPosition(newValue.getId()));
      }
    });

    formNoFocus.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (refreshingCounter == 0 && tableSettings != null) {
        save(s -> s.setFormNoFocus(newValue));
      }
    });


    initDmdWindows();

    // add the overlay for DMD image drag    
    FileDragEventHandler.install(loaderStackImages, dmdThumbnailImagePane, true, "png", "jpg", "jpeg")
        .setOnDragDropped(e -> {
          List<File> files = e.getDragboard().getFiles();
          if (files != null && files.size() == 1) {
            File selection = files.getFirst();
            Platform.runLater(() -> {
              BackglassManagerControllerUtils.updateDMDImage(getEmulatorId(), getSelectedVersion(), game, selection);
            });
          }
        });

    // deactivate all elements in the right sections
    resetGame();
    setData(null);
  }

  private void refreshStatusCheckbox() {
    activateCheckbox.selectedProperty().removeListener(activationChangeListener);
    activateCheckbox.setSelected(false);
    // no game associated to the backglass file -> activation is not possible
    activateCheckbox.setDisable(directb2s == null || directb2s.getGameId() <= 0);
    String selectedVersion = getSelectedVersion();
    if (selectedVersion != null && directb2s != null) {
      // compare full names, a .directb2s and a .B2SPro version may share the same base name
      boolean selected = directb2s.isEnabled() && Strings.CI.equals(FilenameUtils.getName(selectedVersion), FilenameUtils.getName(directb2s.getFileName()));
      activateCheckbox.setSelected(selected);
    }
    activateCheckbox.selectedProperty().addListener(activationChangeListener);
  }

//
//  private void refreshView(int emulatorId, String selectedVersion, int gameId) {
//    if (selectedVersion != null) {
//      fileDragEventHandler.setDisabled(false);
//    }
//    else {
//      fileDragEventHandler.setDisabled(true);
//    }
//
//    // start refresh and reset counter
//    this.refreshingCounter = 1;
//
//    // now refresh other sections
//    this.emulatorId = emulatorId;
//    this.selectedVersion = selectedVersion;
//
//    refreshTableData(emulatorId, selectedVersion);
//    refreshTableSettings(gameId);
//    setGame(null, false);
//
//    this.refreshingCounter = 0;
//  }

  protected void refreshTableData(@Nullable DirectB2SData directB2SData) {
    nameLabel.setText("-");
    filenameLabel.setText("-");
    typeLabel.setText("-");
    authorLabel.setText("-");
    artworkLabel.setText("-");
    grillLabel.setText("-");
    b2sElementsLabel.setText("-");
    scoresLabel.setText("-");
    playersLabel.setText("-");
    filesizeLabel.setText("-");
    bulbsLabel.setText("-");

    modificationDateLabel.setText("-");

    skipLampFrames.setDisable(true);
    skipGIFrames.setDisable(true);
    skipSolenoidFrames.setDisable(true);
    skipLEDFrames.setDisable(true);

    downloadBackglassBtn.setDisable(true);
    uploadDMDBtn.setDisable(true);
    uploadDMDEmptyBtn.setDisable(true);
    downloadDMDBtn.setDisable(true);
    deleteDMDBtn.setDisable(true);
    placeDmdBtn.setVisible(isScoreViewDmdSupported(directB2SData));

    showBackgroundImage(null, false);
    showDmdImage(null, false);
    resolutionLabel.setText("");
    dmdResolutionLabel.setText("");
    fullDmdLabel.setText("");

    reloadBtn.setDisable(true);
    deleteBtn.setDisable(true);

    if (directB2SData != null) {
      showBackgroundImage(null, true);
      showDmdImage(null, true);

      loadImages(directB2SData);

      setLabelAndTooltip(filenameLabel, directB2SData.getFilename());
      setLabelAndTooltip(nameLabel, directB2SData.getName());
      typeLabel.setText(DirectB2SData.getTableType(directB2SData.getTableType()));
      authorLabel.setText(directB2SData.getAuthor());
      artworkLabel.setText(directB2SData.getArtwork());
      grillLabel.setText(String.valueOf(directB2SData.getGrillHeight()));
      b2sElementsLabel.setText(String.valueOf(directB2SData.getB2sElements()));
      b2sElementsLabel.setTooltip(new Tooltip(Messages.get("dialog.variants_exist_for_backglass", directB2SData.getB2sElements())));
      scoresLabel.setText(String.valueOf(directB2SData.getNbScores()));
      playersLabel.setText(String.valueOf(directB2SData.getNumberOfPlayers()));
      filesizeLabel.setText(FileUtils.readableFileSize(directB2SData.getFilesize()));
      bulbsLabel.setText(String.valueOf(directB2SData.getIlluminations()));

      disableCombosFrames();

      modificationDateLabel.setText(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(directB2SData.getModificationDate()));

      reloadBtn.setDisable(false);
      deleteBtn.setDisable(false);
    }
  }

  /**
   * The B2S plugin of VPX 10.9 shows a DMD on the DMD image, see BackglassService#placeScoreViewDmd
   */
  private boolean isScoreViewDmdSupported(@Nullable DirectB2SData data) {
    if (data == null || !data.isDmdImageAvailable() || data.getNbScores() > 0 || BackglassFileType.isB2SPro(data.getFilename())) {
      return false;
    }
    GameEmulatorRepresentation emulator = client.getEmulatorService().getGameEmulator(data.getEmulatorId());
    return emulator != null && emulator.isB2SPluginEmulator();
  }

  public int getEmulatorId() {
    return directb2s.getEmulatorId();
  }

  public String getSelectedVersion() {
    // called from initialize() via setData(null), before the parent controller is injected
    if (backglassManagerController == null) {
      return null;
    }
    DirectB2S selection = backglassManagerController.getSelection();
    String selectedVersion = null;
    if (selection != null && selection.getVersions().size() > 1) {
      selectedVersion = directB2SCombo.getValue();   // alternative check:  versionSelector.isVisible()
    }
    if (selectedVersion == null && selection != null && selection.getVersions().size() > 0) {
      selectedVersion = selection.getVersion(0);
    }
    return selectedVersion;
  }

  protected void resetGame() {
      // set emulator name
      emulatorNameLabel.setText("-");
      gameLabel.setText("-");
      gameFilenameLabel.setText("-");
      gameIdLabel.setText("-");

      // depend on the game selection
      vpsOpenBtn.setDisable(true);
      useAsMediaBackglassBtn.setDisable(true);
      useAsMediaDMDBtn.setDisable(true);
  
      this.game = null;
      randomizeCheckbox.setSelected(false);
      randomizeCheckbox.setDisable(true);
      setScoreViewAsset(null);
      this.editIniBtn.setVisible(false);
      this.dmdPositionItem.setDisable(true);
      this.editTableIniItem.setDisable(true);
  }

  protected void setGame(@Nullable GameRepresentation game, boolean gameAvailable) {
    this.game = game;
    randomizeCheckbox.setSelected(game != null && game.isBackglassRandomized());
    randomizeCheckbox.setDisable(game == null);
    dmdPositionItem.setDisable(game == null);
    editTableIniItem.setDisable(game == null || game.getIniPath() == null);

    if (game != null) {
      JFXFuture.supplyAsync(() -> {
            return client.getEmulatorService().getGameEmulator(game.getEmulatorId());
          })
          .thenAcceptLater(emu -> {
            // ignore the answer when another backglass has been selected meanwhile
            if (emu != null && this.game == game) {
              emulatorNameLabel.setText(emu.getName());
              editIniBtn.setVisible(emu.isVpx109Emulator());
              editIniBtn.setDisable(game.getIniPath() == null);
              editIniBtn.setTooltip(game.getIniPath() != null ? new Tooltip(game.getIniPath()) : null);
            }
          });

      setLabelAndTooltip(gameLabel, game.getGameDisplayName());
      setLabelAndTooltip(gameFilenameLabel, game.getGameFileName());
      setLabelAndTooltip(gameIdLabel, String.valueOf(game.getId()));

      useAsMediaBackglassBtn.setDisable(false);
      useAsMediaDMDBtn.setDisable(false);
      loadScoreViewAsset(game);
      vpsOpenBtn.setDisable(client.getVpsService().getTableById(game.getExtTableId()) == null);
    }
    else if (gameAvailable) {
      gameFilenameLabel.setText(Messages.get("backglass.directb2s_sidebar.available_but_not_installed"));
    }
  }

  protected void setLabelAndTooltip(Label lbl, String txt) {
    lbl.setText(txt);
    lbl.setTooltip(new Tooltip(txt));
  }

  protected void setData(@Nullable DirectB2S model) {
    this.directb2s = model;
    this.refreshingCounter = 1;

    titleLabel.setText(model != null ? model.getName() : "-");
    openBtn.setDisable(model == null);

    // maintain current selection if possible
    directB2SCombo.getItems().clear();
    if (model != null) {
      // TODO why is this required? The versions of the model that is passed here are always "0" on second select
      //DirectB2SAndVersions directB2SVersions = client.getBackglassServiceClient().getDirectB2S(model.getEmulatorId(), model.getFileName());
      //List<String> versions = directB2SVersions.getVersions();
      List<String> versions = model.getVersions();

      versionPane.setVisible(true);
      noneActiveInfo.setVisible(!model.isEnabled());
      // choosing the active version only makes sense when there is more than one
      activateCheckbox.setVisible(versions.size() > 1);
      randomizeCheckbox.setVisible(versions.size() > 1);

      if (versions.size() > 1) {
        directB2SCombo.setVisible(true);
        directB2SLabel.setVisible(false);

        directB2SCombo.getItems().addAll(versions);
        // re-select previously one else first in the list
        if (latestSelection != null && versions.contains(latestSelection)) {
          directB2SCombo.getSelectionModel().select(latestSelection);
        }
        else {
          directB2SCombo.getSelectionModel().selectFirst();
        }
      }
      else if (versions.size() == 1) {
        directB2SCombo.setVisible(false);
        directB2SLabel.setVisible(true);

        directB2SLabel.setText(versions.getFirst());
      }  
    }
    else {
      versionPane.setVisible(false);
      activateCheckbox.setVisible(false);
      randomizeCheckbox.setVisible(false);
    }

    // the one of the former backglass
    this.tableData = null;
    refreshTableData(null);

    int generation = ++setDataGeneration;
    String requestedVersion = getSelectedVersion();
    if (directb2s != null && requestedVersion != null) {
      refreshingCounter++;
      int emulatorId = getEmulatorId();
      JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().getDirectB2SData(emulatorId, requestedVersion))
        .thenAcceptLater(data -> {
          // Ignore this old answer as a new backglass is now selected, setData() reset the counter then
          if (generation != setDataGeneration) {
            return;
          }
          refreshingCounter--;
          if (data != null && requestedVersion.equals(getSelectedVersion())) {
            this.tableData = data;
            refreshTableData(tableData);
          }
        })
        .onErrorLater(ex -> {
          if (generation == setDataGeneration) {
            refreshingCounter--;
          }
          LOG.error("Cannot load backglass {}: {}", requestedVersion, ex.getMessage());
        });

      refreshStatusCheckbox();
    }  
    refreshTableSettings(model != null ? model.getGameId() : -1);
    this.refreshingCounter--;
  }

  protected void refreshTableSettings(int gameId) {
    this.tableSettings = null;
    this.requestedSettingsGameId = gameId;

    GameEmulatorRepresentation emulator = directb2s != null ? client.getEmulatorService().getGameEmulator(directb2s.getEmulatorId()) : null;
    boolean b2sPlugin = emulator != null && emulator.isB2SPluginEmulator();
    // corrected as soon as the settings of the table are loaded: the plugin may be disabled
    showB2SPluginSettings(b2sPlugin, b2sPlugin, true);
    backglassPluginSelector.load(gameId, b2sPlugin);
    refreshNixie(b2sPlugin ? emulator.getId() : -1, gameId);
    refreshDmdWindows(b2sPlugin ? emulator.getId() : -1, gameId);

    dualModes.setDisable(true);
    usedLEDType.setDisable(true);
    glowing.setDisable(true);
    startAsExe.setDisable(true);

    formToPosition.setDisable(true);

    skipLampFrames.getValueFactory().valueProperty().set(0);
    skipGIFrames.getValueFactory().valueProperty().set(0);
    skipSolenoidFrames.getValueFactory().valueProperty().set(0);
    skipLEDFrames.getValueFactory().valueProperty().set(0);
    lightBulbOn.setDisable(true);
    lightBulbOn.selectedProperty().setValue(false);

    hideGrill.setDisable(true);
    hideGrill.setValue(null);
    hideB2SBackglass.setDisable(true);
    hideB2SBackglass.setSelected(false);
    hideB2SDMD.setDisable(true);
    hideB2SDMD.setSelected(false);
    hideDMD.setDisable(true);
    hideDMD.setValue(null);
    startBackground.setDisable(true);
    formToPosition.setDisable(true);
    formNoFocus.setDisable(true);
    formNoFocus.setSelected(false);
    startAsExeServerLabel.setText("");

    if (gameId > 0) {
      JFXFuture.supplyAllAsync(
              () -> client.getBackglassServiceClient().getTableSettings(gameId),
              () -> client.getBackglassServiceClient().getServerSettings())
          .thenAcceptLater((objs) -> {
            // another backglass has been selected meanwhile
            if (requestedSettingsGameId != gameId) {
              return;
            }
            this.refreshingCounter++;
            try {

            this.tableSettings = (DirectB2STableSettings) objs[0];
            DirectB2ServerSettings serverSettings = (DirectB2ServerSettings) objs[1];

            boolean serverLaunchAsExe = serverSettings != null && serverSettings.getDefaultStartMode() == DirectB2ServerSettings.EXE_START_MODE;
            startAsExeServerLabel.setText(Messages.get(serverLaunchAsExe ? "backglass.sidebar.server_default_exe_on" : "backglass.sidebar.server_default_exe_off"));

            showB2SPluginSettings(b2sPlugin, tableSettings != null && tableSettings.isPluginUsed(), tableSettings == null || tableSettings.isLedTypeSupported());

            // table without ROM or deleted meanwhile, the controls stay disabled
            if (tableSettings == null) {
              return;
            }

            startAsExe.setDisable(false);
            startAsExe.setValue(TablesSidebarDirectB2SController.START_AS_EXE.stream().filter(v -> v.getId() == tableSettings.getStartAsEXE()).findFirst().orElse(null));

            hideB2SBackglass.setDisable(false);
            hideB2SBackglass.setSelected(tableSettings.isHideB2SBackglass());
            hideB2SDMD.setDisable(false);
            hideB2SDMD.setSelected(tableSettings.isHideB2SDMD());
            hideDMD.setDisable(false);
            hideDMD.setValue(TablesSidebarDirectB2SController.VISIBILITIES.stream().filter(v -> v.getId() == tableSettings.getHideDMD()).findFirst().orElse(null));
            usedLEDType.setDisable(false);
            usedLEDType.setValue(TablesSidebarDirectB2SController.TABLE_LED_TYPES.stream().filter(v -> v.getId() == tableSettings.getUsedLEDType()).findFirst().orElse(null));
            hideGrill.setDisable(false);
            hideGrill.setValue(TablesSidebarDirectB2SController.VISIBILITIES.stream().filter(v -> v.getId() == tableSettings.getHideGrill()).findFirst().orElse(null));

            disableCombosFrames();

            dualModes.setValue(TablesSidebarDirectB2SController.DUAL_MODES.stream().filter(v -> v.getId() == tableSettings.getDualMode()).findFirst().orElse(null));

            skipLampFrames.getValueFactory().valueProperty().set(tableSettings.getLampsSkipFrames());
            skipGIFrames.getValueFactory().valueProperty().set(tableSettings.getGiStringsSkipFrames());
            skipSolenoidFrames.getValueFactory().valueProperty().set(tableSettings.getSolenoidsSkipFrames());
            skipLEDFrames.getValueFactory().valueProperty().set(tableSettings.getLedsSkipFrames());
            lightBulbOn.setDisable(usedLEDType.getValue() != null && usedLEDType.getValue().getId() == 1);
            lightBulbOn.selectedProperty().setValue(tableSettings.isGlowBulbOn());
            glowing.setDisable(usedLEDType.getValue() != null && usedLEDType.getValue().getId() == 1);
            glowing.setValue(TablesSidebarDirectB2SController.GLOWINGS.stream().filter(v -> v.getId() == tableSettings.getGlowIndex()).findFirst().orElse(null));

            startBackground.setDisable(false);
            startBackground.setValue(TablesSidebarDirectB2SController.VISIBILITIES.stream().filter(v -> v.getId() == tableSettings.getStartBackground()).findFirst().orElse(null));

            formToPosition.setDisable(false);
            formToPosition.setValue(TablesSidebarDirectB2SController.FORM_POSITIONS.stream().filter(v -> v.getId() == tableSettings.getFormToPosition()).findFirst().orElse(null));
            formNoFocus.setDisable(false);
            formNoFocus.selectedProperty().setValue(tableSettings.isFormNoFocus());
            }
            finally {
              this.refreshingCounter--;
            }
          })
          .onErrorLater(ex -> LOG.error("Failed to load the backglass settings of table {}: {}", gameId, ex.getMessage(), ex));
    }
  }

  private NixieSettings nixieSettings;
  private int nixieGeneration;

  /**
   * The score displays of VPX 10.9, drawn by its Nixie plugin
   *
   * @param emulatorId -1 for emulators without the plugin
   */
  private void refreshNixie(int emulatorId, int gameId) {
    int generation = ++nixieGeneration;
    nixieSettings = null;
    nixieTile.setVisible(emulatorId != -1);
    nixieTile.setManaged(emulatorId != -1);
    nixieBtn.setDisable(true);
    nixieStateLabel.setText("");
    nixieRendererLabel.setText("-");
    nixieStyleLabel.setText("-");
    lcdTableCheckbox.setSelected(false);
    lcdTableCheckbox.setDisable(true);
    if (emulatorId == -1) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getVpxService().getNixieSettings(emulatorId, gameId))
        .thenAcceptLater(settings -> {
          // another backglass has been selected meanwhile
          if (generation != nixieGeneration || settings == null) {
            return;
          }
          nixieSettings = settings;
          NixieLayout layout = settings.getTable() != null ? settings.getTable() : settings.getGlobal();
          String renderer = layout.getRenderer() != null ? layout.getRenderer() : settings.getGlobal().getRenderer();
          boolean customTable = settings.getTable() != null && (layout.isCustom() || layout.getRenderer() != null);
          nixieStateLabel.setText(Messages.get(customTable ? "backglass.nixie.this_table" : "backglass.nixie.all_tables"));
          nixieRendererLabel.setText(NixiePriority.getRendererLabel(renderer));
          String mixed = Messages.get("backglass.nixie.mixed");
          nixieStyleLabel.setText(Messages.get("backglass.nixie.styles", layout.getDmdStyle() != null ? layout.getDmdStyle() : mixed,
              layout.getSegmentStyle() != null ? layout.getSegmentStyle() : mixed));
          nixieBtn.setDisable(false);
          boolean marked = game != null && game.getId() == gameId && game.isLcdTable();
          lcdTableCheckbox.setSelected(settings.isLcdTable());
          // detected by its layout file: nothing to mark
          lcdTableCheckbox.setDisable(settings.getTable() == null || (settings.isLcdTable() && !marked));
        })
        .onErrorLater(ex -> LOG.error("Failed to read the Nixie settings: {}", ex.getMessage()));
  }

  @FXML
  private void onLcdTable() {
    GameRepresentation targetGame = game;
    if (targetGame == null) {
      return;
    }
    boolean lcdTable = lcdTableCheckbox.isSelected();
    JFXFuture
        .supplyAsync(() -> {
          // saving writes other fields too, so never save the outdated game of the sidebar
          GameRepresentation current = client.getGameService().getGame(targetGame.getId());
          current.setLcdTable(lcdTable);
          return client.getGameService().saveGame(current);
        })
        // checks the backglass again
        .thenAcceptLater(saved -> EventManager.getInstance().notifyTableChange(targetGame.getId(), null))
        .onErrorLater(e -> {
          if (game == targetGame) {
            lcdTableCheckbox.setSelected(!lcdTable);
          }
          WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("backglass.sidebar.randomize.failed"), e.getMessage());
        });
  }

  /** for this table only */
  @FXML
  private void onNixiePriority() {
    GameRepresentation targetGame = game;
    if (targetGame != null) {
      NixiePriority.prioritize(stage, targetGame.getId(), () -> EventManager.getInstance().notifyTableChange(targetGame.getId(), targetGame.getRom()));
    }
  }

  @FXML
  void onNixie() {
    if (nixieSettings == null || directb2s == null) {
      return;
    }
    int emulatorId = getEmulatorId();
    int gameId = nixieSettings.getTable() != null ? directb2s.getGameId() : -1;
    GameRepresentation targetGame = game;
    BackglassManagerDialogs.NixieChange change = BackglassManagerDialogs.openNixieLayout(emulatorId, gameId, nixieSettings);
    if (change == BackglassManagerDialogs.NixieChange.ALL_TABLES) {
      // the priority changes the validation of all backglasses
      getBackglassManagerController().doReload();
    }
    if (change == BackglassManagerDialogs.NixieChange.TABLE && targetGame != null && targetGame.getId() == gameId) {
      EventManager.getInstance().notifyTableChange(gameId, targetGame.getRom());
    }
    // also after cancel: the dialog has changed the values
    if (directb2s != null && directb2s.getEmulatorId() == emulatorId) {
      refreshNixie(emulatorId, directb2s.getGameId());
    }
  }

  private int dmdWindowsEmulatorId = -1;
  private int dmdWindowsGameId = -1;
  private int dmdWindowsGeneration;
  private boolean dmdWindowsRefreshing;
  /** the outputs of the tables whose ScoreView has been hidden in this session, by game id */
  private final Map<Integer, Integer> formerScoreViewOutputs = new HashMap<>();

  private void initDmdWindows() {
    scoreViewCombo.setItems(FXCollections.observableArrayList(DmdWindows.OUTPUT_DISABLED, DmdWindows.OUTPUT_FLOATING, DmdWindows.OUTPUT_EMBEDDED));
    tableScoreViewCombo.setItems(FXCollections.observableArrayList(DmdWindows.INHERITED, DmdWindows.OUTPUT_DISABLED, DmdWindows.OUTPUT_FLOATING, DmdWindows.OUTPUT_EMBEDDED));
    StringConverter<Integer> converter = new StringConverter<>() {
      @Override
      public String toString(Integer output) {
        return output != null ? Messages.get(switch (output) {
          case DmdWindows.INHERITED -> "backglass.dmd_windows.output_inherited";
          case DmdWindows.OUTPUT_FLOATING -> "backglass.dmd_windows.output_floating";
          case DmdWindows.OUTPUT_EMBEDDED -> "backglass.dmd_windows.output_embedded";
          default -> "backglass.dmd_windows.output_disabled";
        }) : "";
      }

      @Override
      public Integer fromString(String s) {
        return null;
      }
    };
    scoreViewCombo.setConverter(converter);
    tableScoreViewCombo.setConverter(converter);
    scoreViewCombo.valueProperty().addListener((obs, o, n) -> saveDmdWindow(DmdWindows.Target.ScoreView, n));
    tableScoreViewCombo.valueProperty().addListener((obs, o, n) -> saveDmdWindow(DmdWindows.Target.TableScoreView, n));
    // the same setting as the combo box of the table, showing it again restores the former output
    hideScoreViewCheckbox.selectedProperty().addListener((obs, o, n) -> {
      if (dmdWindowsRefreshing) {
        return;
      }
      if (n) {
        Integer output = tableScoreViewCombo.getValue();
        if (output != null && output != DmdWindows.OUTPUT_DISABLED) {
          formerScoreViewOutputs.put(dmdWindowsGameId, output);
        }
      }
      saveDmdWindow(DmdWindows.Target.TableScoreView,
          n ? DmdWindows.OUTPUT_DISABLED : formerScoreViewOutputs.getOrDefault(dmdWindowsGameId, DmdWindows.INHERITED));
    });
    vpinMameWindowCheckbox.selectedProperty().addListener((obs, o, n) -> saveDmdWindow(DmdWindows.Target.VPinMame, n ? 1 : 0));
    virtualDmdCheckbox.selectedProperty().addListener((obs, o, n) -> saveDmdWindow(DmdWindows.Target.VirtualDmd, n ? 1 : 0));
    dmdPreferencesItem.setVisible(Features.DMD_DEVICE_INI);
  }

  /**
   * The windows that can show a DMD with VPX 10.9
   *
   * @param emulatorId -1 for older emulators
   */
  private void refreshDmdWindows(int emulatorId, int gameId) {
    int generation = ++dmdWindowsGeneration;
    dmdWindowsEmulatorId = emulatorId;
    dmdWindowsGameId = gameId > 0 ? gameId : -1;
    dmdWindowsTile.setVisible(emulatorId != -1);
    dmdWindowsTile.setManaged(emulatorId != -1);
    showDmdWindows(null);
    if (emulatorId == -1) {
      return;
    }
    int requestedGameId = dmdWindowsGameId;
    JFXFuture.supplyAsync(() -> client.getVpxService().getDmdWindows(emulatorId, requestedGameId))
        .thenAcceptLater(windows -> {
          // another backglass has been selected meanwhile
          if (generation == dmdWindowsGeneration) {
            showDmdWindows(windows);
          }
        })
        .onErrorLater(ex -> LOG.error("Failed to read the DMD windows: {}", ex.getMessage()));
  }

  private void reloadDmdWindows() {
    refreshDmdWindows(dmdWindowsEmulatorId, dmdWindowsGameId);
  }

  private void showDmdWindows(@Nullable DmdWindows windows) {
    dmdWindowsRefreshing = true;
    try {
      dmdWindowsGrid.setDisable(windows == null);
      scoreViewCombo.setValue(windows != null ? windows.getScoreViewOutput() : null);
      tableScoreViewCombo.setValue(windows != null ? windows.getTableScoreViewOutput() : null);
      Integer tableOutput = windows != null ? windows.getTableScoreViewOutput() : null;
      tableScoreViewCombo.setDisable(tableOutput == null);
      hideScoreViewCheckbox.setSelected(tableOutput != null && tableOutput == DmdWindows.OUTPUT_DISABLED);
      hideScoreViewCheckbox.setDisable(tableOutput == null);

      Boolean vpinMame = windows != null ? windows.getVpinMameWindow() : null;
      Boolean virtualDmd = windows != null ? windows.getVirtualDmd() : null;
      showDmdWindowRow(vpinMameWindowLabel, vpinMameWindowCheckbox, vpinMame);
      showDmdWindowRow(virtualDmdLabel, virtualDmdCheckbox, virtualDmd);
      // the plugins of VPX ignore the settings of the legacy components
      vpinMameSetupItem.setVisible(Features.VPINMAME_OPTIONS && windows != null && windows.isLegacyVPinMameUsed());
      editDmdDeviceIniItem.setVisible(Features.DMD_DEVICE_INI && windows != null && windows.isDmdDeviceUsed());

      String hint = null;
      if (windows != null && dmdWindowsGameId != -1) {
        if (vpinMame != null) {
          hint = Messages.get("backglass.dmd_windows.legacy_hint", windows.getRom());
        }
        else if (virtualDmd != null) {
          hint = Messages.get("backglass.dmd_windows.flexdmd_hint");
        }
        else {
          hint = Messages.get("backglass.dmd_windows.plugin_hint");
        }
      }
      dmdWindowsHint.setText(hint);
      dmdWindowsHint.setVisible(hint != null);
      dmdWindowsHint.setManaged(hint != null);
    }
    finally {
      dmdWindowsRefreshing = false;
    }
  }

  private static void showDmdWindowRow(Label label, CheckBox checkBox, @Nullable Boolean value) {
    for (Node node : List.of(label, checkBox)) {
      node.setVisible(value != null);
      node.setManaged(value != null);
    }
    checkBox.setSelected(Boolean.TRUE.equals(value));
  }

  private void saveDmdWindow(DmdWindows.Target target, @Nullable Integer value) {
    if (dmdWindowsRefreshing || value == null || dmdWindowsEmulatorId == -1) {
      return;
    }
    int emulatorId = dmdWindowsEmulatorId;
    int gameId = dmdWindowsGameId;
    int generation = ++dmdWindowsGeneration;
    GameRepresentation targetGame = game;
    // no second change until this one is saved
    dmdWindowsGrid.setDisable(true);
    hideScoreViewCheckbox.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().updateDmdWindow(emulatorId, gameId, target, value))
        .thenAcceptLater(windows -> {
          if (generation == dmdWindowsGeneration) {
            showDmdWindows(windows);
          }
          if (target == DmdWindows.Target.ScoreView) {
            // changes the validation of all backglasses
            getBackglassManagerController().doReload();
          }
          else if (targetGame != null && targetGame.getId() == gameId) {
            EventManager.getInstance().notifyTableChange(gameId, targetGame.getRom());
          }
        })
        .onErrorLater(ex -> {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage());
          if (generation == dmdWindowsGeneration) {
            reloadDmdWindows();
          }
        });
  }

  @FXML
  void onDmdPosition() {
    if (game != null) {
      TableDialogs.openDMDPositionDialog(game, getBackglassManagerController());
    }
  }

  @FXML
  void onEditVpxIni() {
    TextEditorFile file = new TextEditorFile(TextEditorFileTypes.VPinballXIni);
    file.setEmulatorId(dmdWindowsEmulatorId);
    if (Dialogs.openTextEditor(file, "VPinballX.ini")) {
      getBackglassManagerController().doReload();
      reloadDmdWindows();
    }
  }

  @FXML
  void onEditDmdDeviceIni() {
    TextEditorFile file = new TextEditorFile(TextEditorFileTypes.DmdDeviceIni);
    file.setEmulatorId(dmdWindowsEmulatorId);
    if (Dialogs.openTextEditor(file, "DmdDevice.ini")) {
      reloadDmdWindows();
    }
  }

  @FXML
  void onVPinMameSetup() {
    JFXFuture.supplyAsync(() -> client.getMameService().runSetup())
        .thenAcceptLater(started -> {
          if (!started) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("backglass.dmd_windows.vpinmame_setup_missing"));
          }
        })
        .onErrorLater(ex -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage()));
  }

  @FXML
  void onDmdPreferences() {
    PreferencesController.open("dmd");
  }

  /**
   * VPX 10.9 shows the backglass with its B2S plugin, which only uses the grill, dual mode and LED type settings.
   * The ScoreView only exists in VPX 10.9.
   *
   * @param vpx109    true for an emulator of VPX 10.9
   * @param b2sPlugin false if the plugin is disabled, the B2S server shows the backglass then
   * @param ledType   false if the plugin has no LED type setting (B2SLegacy)
   */
  private void showB2SPluginSettings(boolean vpx109, boolean b2sPlugin, boolean ledType) {
    b2sPluginHint.setVisible(b2sPlugin);
    b2sPluginHint.setManaged(b2sPlugin);
    for (Node node : List.of(frameSkippingTile, launchTile)) {
      node.setVisible(!b2sPlugin);
      node.setManaged(!b2sPlugin);
    }
    GridPane visibilityGrid = (GridPane) hideGrill.getParent();
    GridPane ledGrid = (GridPane) usedLEDType.getParent();
    Node ledTile = ledGrid.getParent();
    ledTile.setVisible(!b2sPlugin || ledType);
    ledTile.setManaged(!b2sPlugin || ledType);
    if (b2sPlugin) {
      GridRows.showOnly(visibilityGrid, List.of(hideScoreViewCheckbox, hideGrill, dualModes));
      GridRows.showOnly(ledGrid, List.of(usedLEDType));
    }
    else {
      List<Node> rows = new ArrayList<>(List.of(hideGrill, hideDMD, startBackground, dualModes, hideB2SBackglass, hideB2SDMD));
      if (vpx109) {
        rows.add(hideScoreViewCheckbox);
      }
      GridRows.showOnly(visibilityGrid, rows);
      GridRows.showAll(ledGrid);
    }
  }

  protected void disableCombosFrames() {
    skipLampFrames.setDisable(tableSettings == null || tableData == null || tableData.getIlluminations() == 0);
    skipGIFrames.setDisable(tableSettings == null || tableData == null || tableData.getIlluminations() == 0);
    skipSolenoidFrames.setDisable(tableSettings == null || tableData == null || tableData.getIlluminations() == 0);
    skipLEDFrames.setDisable(tableSettings == null || tableData == null || tableData.getIlluminations() == 0);

    dualModes.setDisable(tableSettings == null || tableData == null || tableData.getDualBackglass() == 0);
    hideGrill.setDisable(tableSettings == null || tableData == null || tableData.getGrillHeight() == 0);
  }

  private static Image loadImage(String url) {
    Image image = new Image(url);
    if (image.isError()) {
      throw new IllegalStateException("Cannot load " + url, image.getException());
    }
    return image;
  }

  private void loadImages(DirectB2SData data) {
    int emulatorId = data.getEmulatorId();
    String fileName = data.getFilename();
    JFXFuture.supplyAsync(() -> {
          if (data.isBackgroundAvailable()) {
            String url = client.getBackglassServiceClient().getDirectB2sPreviewBackgroundUrl(emulatorId, fileName, true);
            return loadImage(url);
          }
          return null;
        })
        .thenAcceptLater(_thumbnail -> {
          // Ignore old answer when a new backglass has been selected
          if (tableData != data) {
            return;
          }

          showBackgroundImage(_thumbnail, false);
          if (_thumbnail != null) {
            downloadBackglassBtn.setDisable(false);
            if (tableSettings != null && tableSettings.isHideB2SBackglass()) {
              resolutionLabel.setText(Messages.get("backglass.directb2s_sidebar.backglass_hidden_2"));
              JFXHelper.setImageDisabled(thumbnailImage, true);
            }
            else {
              resolutionLabel.setText(Messages.get("backglass.sidebar.resolution", (int) _thumbnail.getWidth(), (int) _thumbnail.getHeight()));
            }
          }
        })
        .onErrorLater(ex -> {
          LOG.error("Cannot load the backglass image of {}: {}", fileName, ex.getMessage());
          if (tableData == data) {
            showBackgroundImage(null, false);
          }
        });

    JFXFuture.supplyAsync(() -> {
          if (data.isDmdImageAvailable()) {
            String url = client.getBackglassServiceClient().getDirectB2sDmdUrl(emulatorId, fileName);
            return loadImage(url);
          }
          return null;
        })
        .thenAcceptLater(_dmdThumbnail -> {
          // Ignore old answer when a new backglass has been selected
          if (tableData != data) {
            return;
          }

          uploadDMDBtn.setDisable(false);
          uploadDMDEmptyBtn.setDisable(false);
          showDmdImage(_dmdThumbnail, false);
          if (_dmdThumbnail != null) {
            downloadDMDBtn.setDisable(false);
            deleteDMDBtn.setDisable(false);
            if (tableSettings != null && tableSettings.isHideB2SDMD()) {
              dmdResolutionLabel.setText(Messages.get("backglass.directb2s_admin_filter.b2s_dmd_hidden"));
              JFXHelper.setImageDisabled(dmdThumbnailImage, true);
            } else {
              dmdResolutionLabel.setText(Messages.get("backglass.sidebar.resolution", (int) _dmdThumbnail.getWidth(), (int) _dmdThumbnail.getHeight()));
            }
            fullDmdLabel.setText(DirectB2SData.isFullDmd(_dmdThumbnail.getWidth(), _dmdThumbnail.getHeight()) ? Messages.get("common.yes") : Messages.get("common.no"));
          }
          else {
            dmdResolutionLabel.setText("");
            fullDmdLabel.setText(Messages.get("common.no"));
          }
        })
        .onErrorLater(ex -> {
          LOG.error("Cannot load the DMD image of {}: {}", fileName, ex.getMessage());
          if (tableData == data) {
            showDmdImage(null, false);
            // a broken image can be replaced
            uploadDMDBtn.setDisable(false);
            uploadDMDEmptyBtn.setDisable(false);
          }
        });
  }

  /**
   * Shows the background image, the loading indicator or the "no image" hint
   */
  private void showBackgroundImage(@Nullable Image image, boolean loading) {
    thumbnailImage.setImage(image);
    JFXHelper.setImageDisabled(thumbnailImage, false);
    thumbnailImage.setVisible(image != null);
    thumbnailProgress.setVisible(loading);
    thumbnailEmptyLabel.setVisible(image == null && !loading);
  }

  /**
   * Shows the DMD image, the loading indicator or the empty state with its upload button
   */
  private void showDmdImage(@Nullable Image image, boolean loading) {
    dmdThumbnailImage.setImage(image);
    JFXHelper.setImageDisabled(dmdThumbnailImage, false);
    dmdThumbnailImage.setVisible(image != null);
    dmdThumbnailProgress.setVisible(loading);
    dmdEmptyBox.setVisible(image == null && !loading);
  }

  @FXML
  private void onB2SServer() {
    NavigationController.navigateTo(NavigationItem.Updates, new NavigationOptions(ComponentType.b2sbackglass));
  }

  /**
   * Shows the first validation error of the selected backglass, with an upload action for missing / wrong DMD images
   */
  protected void setValidation(int validationCode, @Nullable DirectB2SModel model) {
    if (validationCode > 0 && model != null) {
      LocalizedValidation validationMessage = BackglassValidationTexts.validate(validationCode, model);
      validationErrorLabel.setText(validationMessage.getLabel());
      validationErrorText.setText(validationMessage.getText());
      validationUploadDmdBtn.setVisible(validationCode == BackglassValidationCode.CODE_NO_FULLDMD
          || validationCode == BackglassValidationCode.CODE_WRONG_FULLDMD_RATIO);
      validationServerBtn.setVisible(validationCode == BackglassValidationCode.CODE_B2SPRO_UNSUPPORTED && ComponentType.b2sbackglass.isEnabled(Features));
      boolean noScoreViewDmd = validationCode == BackglassValidationCode.CODE_NO_SCOREVIEW_DMD;
      validationPlaceDmdBtn.setVisible(noScoreViewDmd && !model.isNixieLayout());
      validationNixieBtn.setVisible(noScoreViewDmd && model.isNixieLayoutHidden());
      validationDmdPositionBtn.setVisible(validationCode == BackglassValidationCode.CODE_NO_VISIBLE_DMD
          || validationCode == BackglassValidationCode.CODE_DMD_POSITION_ESTIMATED);
      validationError.setVisible(true);
    }
    else {
      validationErrorLabel.setText("");
      validationErrorText.setText("");
      validationError.setVisible(false);
    }
  }

  public void setVisible(boolean visible) {
  }

  /**
   * The game and its settings are captured when the change is made: when the debounced save runs,
   * another backglass may be selected already.
   */
  private void debounceAndSave(String debounceKey, Consumer<DirectB2STableSettings> modifications) {
    GameRepresentation targetGame = this.game;
    DirectB2STableSettings targetSettings = this.tableSettings;
    if (targetGame != null && targetSettings != null) {
      debouncer.debounce(debounceKey + "@" + targetGame.getId(), () -> save(targetGame, targetSettings, modifications), DEBOUNCE_MS, true);
    }
  }

  private void save(Consumer<DirectB2STableSettings> modifications) {
    if (this.game != null && this.tableSettings != null) {
      save(this.game, this.tableSettings, modifications);
    }
  }

  private void save(GameRepresentation targetGame, DirectB2STableSettings targetSettings, Consumer<DirectB2STableSettings> modifications) {
    modifications.accept(targetSettings);
    JFXFuture.runAsync(() -> client.getBackglassServiceClient().saveTableSettings(targetGame.getId(), targetSettings))
      .thenLater(() -> BackglassManagerControllerUtils.notifyChange(targetGame.getEmulatorId(), null, targetGame))
      .onErrorLater(e -> {
        LOG.error("Failed to save B2STableSettings.xml: " + e.getMessage());
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_b2stablesettings_xml", e.getMessage()));
        // show the saved values again
        if (this.game == targetGame && this.tableSettings == targetSettings) {
          refreshTableSettings(targetGame.getId());
        }
      });
  }

  //---------------------------------------------

  public void setBackglassManagerController(BackglassManagerController backglassManagerController) {
    this.backglassManagerController = backglassManagerController;
  }

  private BackglassManagerController getBackglassManagerController() {
    return backglassManagerController;
  }
}
