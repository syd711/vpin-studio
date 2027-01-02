package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.backglassmanager.dialogs.BackglassManagerDialogs;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.dialogs.TableDataController;
import de.mephisto.vpin.ui.tables.models.TableStatus;
import de.mephisto.vpin.ui.tables.panels.BaseFilterController;
import de.mephisto.vpin.ui.tables.panels.UploadsButtonController;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FlowToolbar;
import de.mephisto.vpin.ui.util.FrontendUtil;
import de.mephisto.vpin.ui.util.tags.TagButton;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.*;
import java.util.function.BiConsumer;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TablesSidebarTableDetailsController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private VBox tableDataBox;

  @FXML
  private FlowToolbar toolbar;

  @FXML
  private Button tableEditBtn;

  @FXML
  private Button fixVersionBtn;

  @FXML
  private Button reloadBtn;

  @FXML
  private SplitMenuButton autoFillBtn;

  @FXML
  private Label emulatorLabel;

  @FXML
  private Label labelLastPlayed;

  @FXML
  private Label labelTimesPlayed;

  @FXML
  private Label gameName;

  @FXML
  private Label gameFileName;

  @FXML
  private Label gameDisplayName;

  @FXML
  private Label mediaSearch;

  @FXML
  private Label gameTheme;

  @FXML
  private Label gameType;

  @FXML
  private Label gameVersion;

  @FXML
  private Label gameYear;

  @FXML
  private Label dateAdded;

  @FXML
  private Label romName;

  @FXML
  private Label manufacturer;

  @FXML
  private Label numberOfPlayers;

  @FXML
  private BorderPane tags;

  @FXML
  private Label category;

  @FXML
  private Label author;

  @FXML
  private Label launchCustomVar;

  @FXML
  private Label keepDisplays;

  @FXML
  private Label gameRating;

  @FXML
  private Label dof;

  @FXML
  private Label IPDBNum;

  @FXML
  private Label altRunMode;

  @FXML
  private Label url;

  @FXML
  private Label designedBy;

  @FXML
  private TextArea notes;

  @FXML
  private Label status;

  @FXML
  private Label altLaunch;

  @FXML
  private Label custom2;

  @FXML
  private Label custom3;

  @FXML
  private Label volume;

  //extras
  @FXML
  private VBox extrasPanel;

  @FXML
  private Label custom4;

  @FXML
  private Label custom5;

  @FXML
  private Label altRomName;

  @FXML
  private Label webDbId;

  @FXML
  private Label webLink;

  @FXML
  private Label isMod;

  @FXML
  private TextArea gNotes;

  @FXML
  private TextArea gDetails;

  @FXML
  private TextArea gLog;

  @FXML
  private TextArea gPlayLog;

  @FXML
  private VBox popperRuntimeFields;

  @FXML
  private VBox gameMetaDataFields;

  @FXML
  private VBox screenFields;

  @FXML
  private VBox tableFilesBox;

  @FXML
  private VBox fpLaunchBox;
  @FXML
  private ComboBox<FpLaunchOption> fpPinEventCombo;
  @FXML
  private ComboBox<FpLaunchOption> fpDmdExtCombo;
  private boolean fpOptionsUpdating = false;

  @FXML
  private Label resFileLabel;
  @FXML
  private Label resFileTitleLabel;
  @FXML
  private HBox resFileButtons;
  @FXML
  private Label resUnusedPill;
  @FXML
  private Label iniPill;
  @FXML
  private Label povFileTitleLabel;
  @FXML
  private HBox povFileButtons;
  @FXML
  private Label povUnusedPill;
  @FXML
  private Label iniFileLabel;
  @FXML
  private Label povFileLabel;
  @FXML
  private Button resFileUploadBtn;
  @FXML
  private Button iniFileUploadBtn;
  @FXML
  private Button povFileUploadBtn;
  @FXML
  private Button resFileDeleteBtn;
  @FXML
  private Button iniFileDeleteBtn;
  @FXML
  private Button povFileDeleteBtn;
  @FXML
  private Button resFileEditBtn;
  @FXML
  private Button iniFileEditBtn;
  @FXML
  private Button povFileEditBtn;
  @FXML
  private Label vrIniFileTitleLabel;
  @FXML
  private Label vrIniFileLabel;
  @FXML
  private HBox vrIniFileButtons;
  @FXML
  private Button vrIniFileCreateBtn;
  @FXML
  private Button vrIniFileEditBtn;
  @FXML
  private Button vrIniFileDeleteBtn;
  @FXML
  private Label activeIniTitleLabel;
  @FXML
  private Label activeIniLabel;
  @FXML
  private ToggleButton activeIniToggleBtn;
  @FXML
  private Label nixFileTitleLabel;
  @FXML
  private Label nixFileLabel;
  @FXML
  private HBox nixFileButtons;
  @FXML
  private Label nixSharedPill;
  @FXML
  private Button nixFileUploadBtn;
  @FXML
  private Button nixFileConfigureBtn;
  @FXML
  private Button nixFileEditBtn;
  @FXML
  private Button nixFileDeleteBtn;
  @FXML
  private Label infoFileTitleLabel;
  @FXML
  private Label infoFileLabel;
  @FXML
  private HBox infoFileButtons;

  private Optional<GameRepresentation> game = Optional.empty();

  private TablesSidebarController tablesSidebarController;
  private UploadsButtonController uploadsButtonController;

  // Add a public no-args constructor
  public TablesSidebarTableDetailsController() {
  }

  @FXML
  private void onIniUpload() {
      game.ifPresent(gameRepresentation -> TableDialogs.directUpload(Studio.stage, AssetType.INI, gameRepresentation, null));
  }

  @FXML
  private void onResUpload() {
      game.ifPresent(gameRepresentation -> TableDialogs.directUpload(Studio.stage, AssetType.RES, gameRepresentation, null));
  }

  @FXML
  private void onPovUpload() {
      game.ifPresent(gameRepresentation -> TableDialogs.directUpload(Studio.stage, AssetType.POV, gameRepresentation, null));
  }

  @FXML
  private void onNixUpload() {
    game.ifPresent(gameRepresentation -> TableDialogs.directUpload(Studio.stage, AssetType.NIX, gameRepresentation, null));
  }

  /** the same dialog as in the backglass manager, which only lists tables with a backglass */
  @FXML
  private void onNixConfigure() {
    if (game.isEmpty()) {
      return;
    }
    GameRepresentation g = game.get();
    nixFileConfigureBtn.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getVpxService().getNixieSettings(g.getEmulatorId(), g.getId()))
        .thenAcceptLater((NixieSettings settings) -> {
          nixFileConfigureBtn.setDisable(false);
          // another table has been selected meanwhile
          if (settings == null || game.isEmpty() || game.get().getId() != g.getId()) {
            return;
          }
          if (BackglassManagerDialogs.openNixieLayout(g.getEmulatorId(), g.getId(), settings) != BackglassManagerDialogs.NixieChange.NONE) {
            EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
          }
        })
        .onErrorLater(e -> {
          nixFileConfigureBtn.setDisable(false);
          LOG.error("Failed to read the Nixie settings of {}: {}", g.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        });
  }

  @FXML
  private void onNixEdit() {
    if (game.isPresent()) {
      try {
        Studio.editGameFile(game.get(), game.get().getNixPath());
      }
      catch (Exception e) {
        LOG.error("Failed to open .nix file: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_nix_file", e.getMessage()));
      }
    }
  }

  /** the ScoreView priorities of the table are reset too, they are part of its score display */
  @FXML
  private void onNixDelete() {
    if (game.isEmpty()) {
      return;
    }
    GameRepresentation g = game.get();
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_nix_for_table", g.getGameDisplayName()),
        Messages.get("backglass.nixie.reset_table_help"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      JFXFuture.supplyAsync(() -> client.getVpxService().resetNixieLayout(g.getEmulatorId(), g.getId()))
          .thenAcceptLater(settings -> EventManager.getInstance().notifyTableChange(g.getId(), g.getRom()))
          .onErrorLater(e -> {
            LOG.error("Failed to delete .nix file: {}", e.getMessage(), e);
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
          });
    }
  }

  /** Only the Nixie plugin of VPX 10.9 reads the file. */
  private void refreshNixRow(@Nullable GameRepresentation game, boolean vpx109) {
    nixFileTitleLabel.setVisible(vpx109);
    nixFileLabel.setVisible(vpx109);
    nixFileButtons.setVisible(vpx109);
    String path = game != null ? game.getNixPath() : null;
    // named after the folder: other tables of the folder use it too
    boolean shared = path != null && !getBaseName(path).equalsIgnoreCase(getBaseName(game.getGameFileName()));
    nixFileLabel.setText(StringUtils.defaultIfEmpty(path, "-"));
    nixSharedPill.setVisible(shared);
    nixFileUploadBtn.setDisable(game == null);
    nixFileConfigureBtn.setDisable(game == null);
    nixFileEditBtn.setDisable(path == null);
    nixFileDeleteBtn.setDisable(path == null || shared);
  }

  /** Always uses the Studio editor: the server resolves the file, creates a missing one on save and checks the JSON. */
  @FXML
  private void onInfoEdit() {
    if (game.isEmpty()) {
      return;
    }
    GameRepresentation g = game.get();
    TextEditorFile file = new TextEditorFile(TextEditorFileTypes.TableInfo);
    file.setFileId(String.valueOf(g.getId()));
    if (Dialogs.openTextEditor(file, getBaseName(g.getGameFileName()) + " - .info")) {
      EventManager.getInstance().notifyTableChange(g.getId(), g.getRom());
    }
  }

  /** The table information file is only used by VPX 10.9. */
  private void refreshInfoRow(@Nullable GameRepresentation game, boolean vpx109) {
    infoFileTitleLabel.setVisible(vpx109);
    infoFileLabel.setVisible(vpx109);
    infoFileButtons.setVisible(vpx109);
    infoFileLabel.setText(StringUtils.defaultIfEmpty(game != null ? game.getInfoPath() : null, "-"));
  }

  @FXML
  private void onIniEdit() {
    if (game.isPresent()) {
      try {
        GameRepresentation gameRepresentation = game.get();
        String path = gameRepresentation.getIniPath();
        Studio.editGameFile(gameRepresentation, path);
      }
      catch (Exception e) {
        LOG.error("Failed to open .ini file: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_ini_file", e.getMessage()));
      }
    }
  }

  @FXML
  private void onResEdit() {
    if (game.isPresent()) {
      try {
        GameRepresentation gameRepresentation = game.get();
        String path = gameRepresentation.getResPath();
        Studio.editGameFile(gameRepresentation, path);
      }
      catch (Exception e) {
        LOG.error("Failed to open .res file: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_res_file", e.getMessage()));
      }
    }
  }

  @FXML
  private void onPovEdit() {
    if (game.isPresent()) {
      try {
        GameRepresentation gameRepresentation = game.get();
        String path = gameRepresentation.getPovPath();
        Studio.editGameFile(gameRepresentation, path);
      }
      catch (Exception e) {
        LOG.error("Failed to open .pov file: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_pov_file", e.getMessage()));
      }
    }
  }

  @FXML
  private void onIniDelete() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_ini_for_table", this.game.get().getGameDisplayName()));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      client.getIniService().delete(this.game.get().getId());
      EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
    }
  }

  /**
   * The B2S plugin of VPX 10.9 does not read the .res file: the row is only shown to delete a leftover file then.
   */
  private void refreshResRow(@NonNull GameRepresentation game, boolean ignored) {
    boolean visible = !ignored || game.getResPath() != null;
    resFileTitleLabel.setVisible(visible);
    resFileLabel.setVisible(visible);
    resFileButtons.setVisible(visible);
    resUnusedPill.setVisible(ignored);
    resFileUploadBtn.setVisible(!ignored);
    resFileEditBtn.setVisible(!ignored);
  }

  /**
   * VPX only imports the .pov file of a table without an .ini file. VPX 10.9 has no other use for it, so the row is
   * only shown for an existing file there.
   */
  private void refreshPovRow(@NonNull GameRepresentation game, boolean vpx109) {
    boolean visible = !vpx109 || game.getPovPath() != null;
    povFileTitleLabel.setVisible(visible);
    povFileLabel.setVisible(visible);
    povFileButtons.setVisible(visible);
    povUnusedPill.setVisible(vpx109 && game.getIniPath() != null);
  }

  /**
   * Marks an .ini file that is not named like the table: the one of the folder or of the VPX profile.
   */
  private void refreshIniPill(@NonNull GameRepresentation game) {
    boolean profile = game.getIniPath() != null && !game.isIniShared()
        && !getBaseName(game.getIniPath()).equalsIgnoreCase(getBaseName(game.getGameFileName()));
    iniPill.setVisible(game.isIniShared() || profile);
    iniPill.setText(Messages.get(profile ? "tables.tables_sidebar_tabledata.ini_profile" : "tables.tables_sidebar_tabledata.ini_shared"));
    iniPill.setTooltip(createHint(profile ? "tables.tables_sidebar_tabledata.ini_profile_hint" : "tables.tables_sidebar_tabledata.ini_shared_hint"));
  }

  private static String getBaseName(String path) {
    return FilenameUtils.getBaseName(path.replace('\\', '/'));
  }

  /** the paths are usually cut off */
  private static void showPathTooltip(@NonNull Label label) {
    label.textProperty().addListener((obs, old, path) ->
        label.setTooltip(StringUtils.isEmpty(path) || "-".equals(path) ? null : new Tooltip(path)));
  }

  private static Tooltip createHint(String key) {
    Tooltip tooltip = new Tooltip(Messages.get(key));
    tooltip.setWrapText(true);
    tooltip.setMaxWidth(400);
    return tooltip;
  }

  private void setVrIniRowVisible(boolean visible) {
    vrIniFileTitleLabel.setVisible(visible);
    vrIniFileLabel.setVisible(visible);
    vrIniFileButtons.setVisible(visible);
  }

  private void setActiveIniRowVisible(boolean visible) {
    activeIniTitleLabel.setVisible(visible);
    activeIniLabel.setVisible(visible);
    activeIniToggleBtn.setVisible(visible);
  }

  private void refreshActiveIni(boolean vrIniActive) {
    activeIniToggleBtn.setSelected(vrIniActive);
    activeIniLabel.setText(Messages.get(vrIniActive ? "tables.tables_sidebar_tabledata.active_ini_vr" : "tables.tables_sidebar_tabledata.active_ini_desktop"));
  }

  @FXML
  private void onActiveIniToggle() {
    if (game.isPresent()) {
      GameRepresentation gameRepresentation = game.get();
      boolean vrIniActive = client.getVRService().toggleTableVRIni(gameRepresentation.getId());
      if (vrIniActive != activeIniToggleBtn.isSelected()) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.vr_ini_toggle_failed"));
      }
      EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), gameRepresentation.getRom());
    }
  }

  @FXML
  private void onVrIniCreate() {
    if (game.isPresent()) {
      GameRepresentation gameRepresentation = game.get();
      if (!client.getVRService().createTableVRIni(gameRepresentation.getId())) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.vr_ini_in_use"));
      }
      EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), gameRepresentation.getRom());
    }
  }

  @FXML
  private void onVrIniEdit() {
    if (game.isPresent()) {
      try {
        GameRepresentation gameRepresentation = game.get();
        String path = activeIniToggleBtn.isSelected() ? gameRepresentation.getIniPath() : gameRepresentation.getVrIniPath();
        Studio.editGameFile(gameRepresentation, path);
      }
      catch (Exception e) {
        LOG.error("Failed to open VR .ini file: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_ini_file", e.getMessage()));
      }
    }
  }

  @FXML
  private void onVrIniDelete() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_vr_ini_for_table", this.game.get().getGameDisplayName()));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      if (!client.getVRService().deleteTableVRIni(this.game.get().getId())) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.vr_ini_in_use"));
      }
      EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
    }
  }

  @FXML
  private void onResDelete() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_res_for_table", this.game.get().getGameDisplayName()));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      client.getResService().delete(this.game.get().getId());
      EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
    }
  }

  @FXML
  private void onPovDelete() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_pov_file_for_table", this.game.get().getGameDisplayName()));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      client.getVpxService().deletePOV(this.game.get().getId());
      EventManager.getInstance().notifyTableChange(this.game.get().getId(), null);
    }
  }

  @FXML
  private void onVersionFix() {
    if (game.isPresent()) {
      Frontend frontend = client.getFrontendService().getFrontendCached();

      GameRepresentation gameRepresentation = game.get();
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.auto_fix_table_version"),
          FrontendUtil.replaceName(Messages.get("msg.this_overwrites_the_existing_frontend_table_version", gameRepresentation.getVersion(), gameRepresentation.getExtVersion()), frontend),
          Messages.get("dialog.the_table_update_indicator_won_t_be"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        try {
          client.getFrontendService().fixVersion(gameRepresentation.getId(), gameRepresentation.getExtVersion());
          EventManager.getInstance().notifyTableChange(gameRepresentation.getId(), null);
        }
        catch (Exception ex) {
          LOG.error("Error fixing version: " + ex.getMessage(), ex);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.error_fixing_version", ex.getMessage()));
        }
      }
    }
  }

  @FXML
  private void onTableEdit() {
    if (TableDialogs.openTableDataDialogCheckFrontend(this.tablesSidebarController.getTableOverviewController(), this.game.get())) {
      this.refreshView(this.game);
    }
  }

  @FXML
  private void onAutoFill() {
    if (this.game.isPresent()) {
      TableDialogs.openAutoFillSettingsDialog(Studio.stage, List.of(this.game.get()), null);
    }
  }

  @FXML
  private void onReload() {
    if (this.game.isPresent()) {
      client.getGameService().reload(this.game.get().getId());
      EventManager.getInstance().notifyTableChange(this.game.get().getId(), null);
    }
  }

  @FXML
  private void onAutoFillAll() {
    List<GameRepresentation> vpxGamesCached = client.getGameService().getVpxGamesCached();
    TableDialogs.openAutoFillSettingsDialog(Studio.stage, vpxGamesCached, null);
  }

  public void setGame(Optional<GameRepresentation> game) {
    this.refreshView(game);
  }

  public void refreshView(Optional<GameRepresentation> g) {
    this.game = g;

    tableFilesBox.setVisible(false);
    if (g.isEmpty()) {
      uploadsButtonController.setData(Collections.emptyList(), tablesSidebarController.getTableOverviewController().getEmulatorSelection());
    }
    else {
      uploadsButtonController.setData(List.of(g.get()), tablesSidebarController.getTableOverviewController().getEmulatorSelection());
    }

    if (!Features.FIELDS_STANDARD) {
      tableDataBox.getChildren().remove(gameMetaDataFields);
    }
    if (Features.IS_STANDALONE) {
      tableDataBox.getChildren().remove(screenFields);
    }

    this.tableEditBtn.setDisable(g.isEmpty());
    this.fixVersionBtn.setDisable(g.isEmpty() || !g.get().isUpdateAvailable());
    this.reloadBtn.setDisable(g.isEmpty());
    this.autoFillBtn.setDisable(g.isEmpty());

    GameRepresentation game = g.orElse(null);

    if (game != null) {
      GameEmulatorRepresentation gameEmulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
      tableFilesBox.setVisible(gameEmulator != null && gameEmulator.isVpxEmulator());
      refreshFpLaunchOptions(game);

      autoFillBtn.setVisible(client.getEmulatorService().isVpxOrFpGame(game) && Features.FIELDS_STANDARD);

      dateAdded.setText(game.getDateAdded() == null ? "-" : DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(game.getDateAdded()));
      emulatorLabel.setText(client.getEmulatorService().getGameEmulator(game.getEmulatorId()).getName());
      gameVersion.setText(StringUtils.defaultIfEmpty(game.getVersion(), "-"));
      gameName.setText(StringUtils.defaultIfEmpty(game.getGameName(), "-"));
      gameFileName.setText(StringUtils.defaultIfEmpty(game.getGameFileName(), "-"));
      gameDisplayName.setText(StringUtils.defaultIfEmpty(game.getGameDisplayName(), "-"));
      // will be overriden by tableDetails status
      status.setText(game.isDisabled() ? Messages.get("dialog.option_disabled") : Messages.get("dialog.option_enabled"));
      notes.setText(StringUtils.defaultIfEmpty(game.getComment(), ""));
      romName.setText(StringUtils.defaultIfEmpty(game.getRom(), "-"));

      this.resFileLabel.setText(StringUtils.defaultIfEmpty(game.getResPath(), "-"));
      this.resFileDeleteBtn.setDisable(game.getResPath() == null);
      this.resFileEditBtn.setDisable(game.getResPath() == null);
      this.resFileUploadBtn.setDisable(false);
      boolean vpx109 = gameEmulator != null && gameEmulator.isVpx109Emulator();
      //most 10.9 tables use the plugin, so the row does not flicker for them
      refreshResRow(game, vpx109);
      if (vpx109) {
        ResFileSupport.checkIgnored(game, ignored -> {
          if (this.game.isPresent() && this.game.get().getId() == game.getId()) {
            refreshResRow(this.game.get(), ignored);
          }
        });
      }
      this.iniFileLabel.setText(StringUtils.defaultIfEmpty(game.getIniPath(), "-"));
      this.iniFileUploadBtn.setDisable(false);
      //the server does not delete the .ini file of the folder, other tables use it too
      this.iniFileDeleteBtn.setDisable(game.getIniPath() == null || game.isIniShared());
      refreshIniPill(game);
      this.iniFileEditBtn.setDisable(game.getIniPath() == null);
      this.povFileLabel.setText(StringUtils.defaultIfEmpty(game.getPovPath(), "-"));
      this.povFileUploadBtn.setDisable(false);
      this.povFileDeleteBtn.setDisable(game.getPovPath() == null);
      refreshPovRow(game, vpx109);
      refreshNixRow(game, vpx109);
      refreshInfoRow(game, vpx109);
      this.povFileEditBtn.setDisable(game.getPovPath() == null);
      VRSettings vrSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
      setVrIniRowVisible(vrSettings.isEnabled());
      String vrProfile = vrSettings.getActiveProfileName();
      vrIniFileTitleLabel.setText(vrProfile != null ? Messages.get("tables.tables_sidebar_tabledata.vr_ini_file_profile", vrProfile)
          : Messages.get("tables.tables_sidebar_tabledata.vr_ini_file"));
      //while the VR ini is active, it is located at the table ini path
      boolean vrIniActive = vrSettings.isEnabled() && client.getVRService().isTableVRIniActive(game.getId());
      String vrIniPath = vrIniActive ? game.getIniPath() : game.getVrIniPath();
      this.vrIniFileLabel.setText(StringUtils.defaultIfEmpty(vrIniPath, "-"));
      this.vrIniFileCreateBtn.setDisable(vrIniActive || vrIniPath != null);
      this.vrIniFileDeleteBtn.setDisable(vrIniActive || vrIniPath == null);
      this.vrIniFileEditBtn.setDisable(vrIniPath == null);
      setActiveIniRowVisible(vrSettings.isEnabled() && vrIniPath != null);
      refreshActiveIni(vrIniActive);
    }
    else {
      autoFillBtn.setVisible(false);
      refreshFpLaunchOptions(null);

      dateAdded.setText("-");
      emulatorLabel.setText("-");
      gameName.setText("-");
      gameVersion.setText("-");
      gameFileName.setText("-");
      gameDisplayName.setText("-");
      status.setText("-");
      notes.setText("");
      romName.setText("-");

      this.povFileDeleteBtn.setDisable(true);
      this.povFileUploadBtn.setDisable(true);
      this.povFileEditBtn.setDisable(true);

      this.resFileDeleteBtn.setDisable(true);
      this.resFileUploadBtn.setDisable(true);
      this.resFileEditBtn.setDisable(true);

      this.iniFileDeleteBtn.setDisable(true);
      this.iniFileUploadBtn.setDisable(true);
      this.iniFileEditBtn.setDisable(true);

      this.vrIniFileCreateBtn.setDisable(true);
      this.vrIniFileDeleteBtn.setDisable(true);
      this.vrIniFileEditBtn.setDisable(true);

      this.resFileLabel.setText("-");
      this.iniFileLabel.setText("-");
      this.povFileLabel.setText("-");
      this.vrIniFileLabel.setText("-");
      setActiveIniRowVisible(false);
      refreshNixRow(null, false);
      refreshInfoRow(null, false);
    }

    JFXFuture.supplyAsync(() -> {
      return game != null ? Studio.client.getFrontendService().getTableDetails(game.getId()) : null;
    }).thenAcceptLater((tableDetails) -> {
      refreshTableDetails(tableDetails);
    });
  }

  private void initFpLaunchOptions() {
    fpLaunchBox.managedProperty().bindBidirectional(fpLaunchBox.visibleProperty());
    fpPinEventCombo.getItems().setAll(
        new FpLaunchOption(null, Messages.get("tables.tables_sidebar_tabledata.fp_pinevent_auto")),
        new FpLaunchOption(true, Messages.get("tables.tables_sidebar_tabledata.fp_option_yes")),
        new FpLaunchOption(false, Messages.get("tables.tables_sidebar_tabledata.fp_option_no")));
    fpDmdExtCombo.getItems().setAll(
        new FpLaunchOption(null, Messages.get("tables.tables_sidebar_tabledata.fp_dmdext_default")),
        new FpLaunchOption(true, Messages.get("tables.tables_sidebar_tabledata.fp_option_yes")),
        new FpLaunchOption(false, Messages.get("tables.tables_sidebar_tabledata.fp_option_no")));
    fpPinEventCombo.valueProperty().addListener((observable, oldValue, newValue) -> saveFpLaunchOption(GameRepresentation::setFpPinEvent, newValue));
    fpDmdExtCombo.valueProperty().addListener((observable, oldValue, newValue) -> saveFpLaunchOption(GameRepresentation::setFpDmdExt, newValue));
  }

  /**
   * With Popper the custom launch parameters of the table data are used instead.
   */
  private void refreshFpLaunchOptions(@Nullable GameRepresentation game) {
    boolean visible = game != null && client.getEmulatorService().isFpGame(game) && Studio.isServerWindows()
        && !FrontendType.Popper.equals(client.getFrontendService().getFrontendCached().getFrontendType());
    fpLaunchBox.setVisible(visible);
    if (visible) {
      fpOptionsUpdating = true;
      selectFpLaunchOption(fpPinEventCombo, game.getFpPinEvent());
      selectFpLaunchOption(fpDmdExtCombo, game.getFpDmdExt());
      fpOptionsUpdating = false;
    }
  }

  private static void selectFpLaunchOption(ComboBox<FpLaunchOption> combo, @Nullable Boolean value) {
    combo.getItems().stream().filter(o -> Objects.equals(o.value(), value)).findFirst().ifPresent(combo::setValue);
  }

  private void saveFpLaunchOption(BiConsumer<GameRepresentation, Boolean> setter, @Nullable FpLaunchOption option) {
    if (fpOptionsUpdating || option == null || game.isEmpty()) {
      return;
    }
    int gameId = game.get().getId();
    JFXFuture.supplyAsync(() -> {
          // saving writes other fields too, so never save the outdated game of the sidebar
          GameRepresentation current = client.getGameService().getGame(gameId);
          setter.accept(current, option.value());
          return client.getGameService().saveGame(current);
        })
        .thenAcceptLater(saved -> EventManager.getInstance().notifyTableChange(gameId, null))
        .onErrorLater(e -> {
          if (game.isPresent() && game.get().getId() == gameId) {
            refreshFpLaunchOptions(game.get());
          }
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("tables.tables_sidebar_tabledata.fp_save_failed"), e.getMessage());
        });
  }

  /**
   * @param value null for the default
   */
  private record FpLaunchOption(@Nullable Boolean value, String label) {
    @Override
    public String toString() {
      return label;
    }
  }

  private void refreshTableDetails(@Nullable TableDetails tableDetails) {
    if (tableDetails != null && game.isPresent()) {
      GameRepresentation g = game.get();
      extrasPanel.setVisible(tableDetails.isPopper15());

      mediaSearch.setText(!StringUtils.isEmpty(tableDetails.getMediaSearch()) ? tableDetails.getMediaSearch() : "-");
      gameType.setText(tableDetails.getGameType() != null ? tableDetails.getGameType() : "-");
      gameTheme.setText(StringUtils.isEmpty(tableDetails.getGameTheme()) ? "-" : tableDetails.getGameTheme());
      gameYear.setText(tableDetails.getGameYear() == null ? "-" : String.valueOf(tableDetails.getGameYear()));
      manufacturer.setText(StringUtils.isEmpty(tableDetails.getManufacturer()) ? "-" : tableDetails.getManufacturer());
      numberOfPlayers.setText(tableDetails.getNumberOfPlayers() == null ? "-" : String.valueOf(tableDetails.getNumberOfPlayers()));
      altLaunch.setText(tableDetails.getAltLaunchExe() == null ? "-" : tableDetails.getAltLaunchExe());

      FlowPane tagsRoot = new FlowPane(3, 3);
      tags.setCenter(tagsRoot);

      JFXFuture.supplyAsync(() -> {
        return client.getTaggingService().getTags();
      }).thenAcceptLater((allTags) -> {
        for (String tagsValue : g.getTags()) {
          TagButton tagButton = new TagButton(g.getId(), tableDetails, allTags, tagsValue);
          tagButton.setButtonListener(new EventHandler<MouseEvent>() {
            @Override
            public void handle(MouseEvent event) {
              BaseFilterController<GameRepresentation, GameRepresentationModel> filterController = tablesSidebarController.getTableOverviewController().getFilterController();
              TableFilterController tableFilterController = (TableFilterController) filterController;
              tableFilterController.getTagField().toggleTag(tagsValue);
            }
          });
          tagsRoot.getChildren().add(tagButton);
        }
      });


      category.setText(StringUtils.isEmpty(tableDetails.getCategory()) ? "-" : tableDetails.getCategory());
      author.setText(StringUtils.isEmpty(tableDetails.getAuthor()) ? "-" : tableDetails.getAuthor());
      launchCustomVar.setText(StringUtils.isEmpty(tableDetails.getLaunchCustomVar()) ? "-" : tableDetails.getLaunchCustomVar());
      keepDisplays.setText(StringUtils.isEmpty(tableDetails.getKeepDisplays()) ? "-" :
          VPinScreen.toString(VPinScreen.keepDisplaysToScreens(tableDetails.getKeepDisplays())));
      gameRating.setText(tableDetails.getGameRating() == null ? "-" : String.valueOf(tableDetails.getGameRating()));
      dof.setText(StringUtils.isEmpty(tableDetails.getDof()) ? "-" : tableDetails.getDof());
      IPDBNum.setText(StringUtils.isEmpty(tableDetails.getIPDBNum()) ? "-" : tableDetails.getIPDBNum());
      altRunMode.setText(StringUtils.isEmpty(tableDetails.getAltRunMode()) ? "-" : tableDetails.getAltRunMode());
      url.setText(StringUtils.isEmpty(tableDetails.getUrl()) ? "-" : tableDetails.getUrl());
      designedBy.setText(StringUtils.isEmpty(tableDetails.getDesignedBy()) ? "-" : tableDetails.getDesignedBy());
      notes.setText(StringUtils.isEmpty(tableDetails.getNotes()) ? "" : tableDetails.getNotes());
      custom2.setText(StringUtils.isEmpty(tableDetails.getCustom2()) ? "-" : tableDetails.getCustom2());
      custom3.setText(StringUtils.isEmpty(tableDetails.getCustom3()) ? "-" : tableDetails.getCustom3());
      volume.setText(StringUtils.isEmpty(tableDetails.getVolume()) ? "-" : tableDetails.getVolume());

      labelLastPlayed.setText(tableDetails.getLastPlayed() != null ? DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(tableDetails.getLastPlayed()) : "-");
      if (tableDetails.getNumberPlays() != null) {
        labelTimesPlayed.setText(String.valueOf(tableDetails.getNumberPlays()));
      }
      else {
        labelTimesPlayed.setText("0");
      }

      if (tableDetails.getStatus() >= 0) {
        List<TableStatus> statuses = TableDataController.supportedStatuses();
        Optional<TableStatus> first = statuses.stream().filter(status -> status.value == tableDetails.getStatus()).findFirst();
          first.ifPresent(tableStatus -> status.setText(tableStatus.label));
      }

      //extras
      if (tableDetails.isPopper15()) {
        custom4.setText(StringUtils.isEmpty(tableDetails.getCustom4()) ? "-" : tableDetails.getCustom4());
        custom5.setText(StringUtils.isEmpty(tableDetails.getCustom5()) ? "-" : tableDetails.getCustom5());
        altRomName.setText(StringUtils.isEmpty(tableDetails.getRomAlt()) ? "-" : tableDetails.getRomAlt());
        webDbId.setText(StringUtils.isEmpty(tableDetails.getWebGameId()) ? "-" : tableDetails.getWebGameId());
        webLink.setText(StringUtils.isEmpty(tableDetails.getWebLink2Url()) ? "-" : tableDetails.getWebLink2Url());
        isMod.setText(String.valueOf(tableDetails.isMod()));
        gDetails.setText(StringUtils.isEmpty(tableDetails.getExtraDetails()) ? "" : tableDetails.getExtraDetails());
        gNotes.setText(StringUtils.isEmpty(tableDetails.getExtraNotes()) ? "" : tableDetails.getExtraNotes());
        gLog.setText(StringUtils.isEmpty(tableDetails.getExtraLog()) ? "" : tableDetails.getExtraLog());
        gPlayLog.setText(StringUtils.isEmpty(tableDetails.getExtraPlayLog()) ? "" : tableDetails.getExtraPlayLog());
      }
      else {
        resetExtras();
      }
    }
    else {

      extrasPanel.setVisible(false);
      resetExtras();

      altLaunch.setText("-");
      volume.setText("-");
      labelLastPlayed.setText("-");
      labelTimesPlayed.setText("-");

      mediaSearch.setText("-");
      gameYear.setText("-");
      gameType.setText("-");
      gameTheme.setText("-");
      manufacturer.setText("-");
      numberOfPlayers.setText("-");
      tags.setCenter(emptyTagsLabel());
      category.setText("-");
      author.setText("-");
      launchCustomVar.setText("-");
      keepDisplays.setText("-");
      gameRating.setText("-");
      dof.setText("-");
      IPDBNum.setText("-");
      altRunMode.setText("-");
      url.setText("-");
      designedBy.setText("-");
      custom2.setText("-");
      custom3.setText("-");
    }
  }

  /**
   * Clears the fields only PinUP Popper 1.5 has, so that they do not keep the values of the previous table.
   */
  private void resetExtras() {
    custom4.setText("-");
    custom5.setText("-");
    altRomName.setText("-");
    webDbId.setText("-");
    webLink.setText("-");
    isMod.setText("-");
    gDetails.setText("");
    gNotes.setText("");
    gLog.setText("");
    gPlayLog.setText("");
  }

  public void setSidebarController(TablesSidebarController tablesSidebarController) {
    this.tablesSidebarController = tablesSidebarController;
  }

  private static Label emptyTagsLabel() {
    Label label = new Label("-");
    label.getStyleClass().add("sm-text");
    return label;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    for (Node node : List.of(resFileTitleLabel, resFileLabel, resFileButtons, resUnusedPill, resFileUploadBtn, resFileEditBtn,
        iniPill, povFileTitleLabel, povFileLabel, povFileButtons, povUnusedPill, nixFileTitleLabel, nixFileLabel, nixFileButtons, nixSharedPill,
        infoFileTitleLabel, infoFileLabel, infoFileButtons)) {
      node.managedProperty().bind(node.visibleProperty());
    }
    List.of(iniFileLabel, resFileLabel, povFileLabel, vrIniFileLabel, nixFileLabel, infoFileLabel).forEach(TablesSidebarTableDetailsController::showPathTooltip);
    iniPill.setVisible(false);
    resUnusedPill.setVisible(false);
    resUnusedPill.setTooltip(createHint("validation.vpx109.res_file"));
    nixFileTitleLabel.setTooltip(createHint("tables.tables_sidebar_tabledata.nix_file_hint"));
    infoFileTitleLabel.setTooltip(createHint("tables.tables_sidebar_tabledata.info_file_hint"));
    nixSharedPill.setVisible(false);
    nixSharedPill.setTooltip(createHint("tables.tables_sidebar_tabledata.nix_shared_hint"));
    povUnusedPill.setVisible(false);
    povUnusedPill.setTooltip(createHint("tables.tables_sidebar_tabledata.pov_unused_hint"));
    tableFilesBox.managedProperty().bindBidirectional(tableFilesBox.visibleProperty());
    initFpLaunchOptions();

    autoFillBtn.managedProperty().bindBidirectional(autoFillBtn.visibleProperty());
    extrasPanel.managedProperty().bindBidirectional(extrasPanel.visibleProperty());
    popperRuntimeFields.managedProperty().bindBidirectional(popperRuntimeFields.visibleProperty());
    gameMetaDataFields.managedProperty().bindBidirectional(gameMetaDataFields.visibleProperty());
    vrIniFileTitleLabel.managedProperty().bindBidirectional(vrIniFileTitleLabel.visibleProperty());
    vrIniFileLabel.managedProperty().bindBidirectional(vrIniFileLabel.visibleProperty());
    vrIniFileButtons.managedProperty().bindBidirectional(vrIniFileButtons.visibleProperty());
    activeIniTitleLabel.managedProperty().bindBidirectional(activeIniTitleLabel.visibleProperty());
    activeIniLabel.managedProperty().bindBidirectional(activeIniLabel.visibleProperty());
    activeIniToggleBtn.managedProperty().bindBidirectional(activeIniToggleBtn.visibleProperty());

    popperRuntimeFields.setVisible(Features.FIELDS_EXTENDED);


    tags.setCenter(emptyTagsLabel());

    try {
      FXMLLoader loader = new FXMLLoader(UploadsButtonController.class.getResource("uploads-btn.fxml"));
      loader.setResources(Messages.getBundle());
      Parent uploadsButton = loader.load();
      uploadsButtonController = loader.getController();
      uploadsButtonController.setCompact(false);
      toolbar.getChildren().addFirst(uploadsButton);
    }
    catch (IOException e) {
      LOG.error("failed to load uploads button: " + e.getMessage(), e);
    }
  }
}
