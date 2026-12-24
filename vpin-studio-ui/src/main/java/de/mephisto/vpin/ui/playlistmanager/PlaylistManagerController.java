package de.mephisto.vpin.ui.playlistmanager;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.PlaylistGame;
import de.mephisto.vpin.restclient.frontend.PlaylistOrder;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.playlists.PlaylistRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.TableOverviewController;
import de.mephisto.vpin.ui.tables.TablesSidebarController;
import de.mephisto.vpin.ui.tables.TablesSidebarPlaylistsController;
import de.mephisto.vpin.ui.util.PreferenceBindingUtil;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.*;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class PlaylistManagerController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(PlaylistManagerController.class);

  private static final DataFormat PLAYLIST_FORMAT = new DataFormat("application/x-vpin-studio-playlist");

  private static final String CELL_DEFAULT_STYLE = "-fx-font-size: 1em; -fx-text-fill: -c-white;";
  private static final String CELL_DISABLED_STYLE = "-fx-font-size: 1em; -fx-text-fill: -c-disabled;";
  private static final String CELL_ERROR_STYLE = "-fx-font-size: 1em; -fx-text-fill: -c-error;";

  private enum DropPosition {
    BEFORE("-fx-border-color: " + ThemeColors.HIGHLIGHT + "; -fx-border-width: 2 0 0 0;"),
    AFTER("-fx-border-color: " + ThemeColors.HIGHLIGHT + "; -fx-border-width: 0 0 2 0;"),
    INTO("-fx-border-color: " + ThemeColors.HIGHLIGHT + "; -fx-border-width: 2; -fx-background-color: " + ThemeColors.HIGHLIGHT_FAINT + ";");

    private final String style;

    DropPosition(String style) {
      this.style = style;
    }
  }

  private final Debouncer debouncer = new Debouncer();

  private static final Map<String, String> SQL_TEMPLATES = new LinkedHashMap<>();

  static {
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_top10_most_played"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND GameId in (SELECT GameID from GamesStats ORDER BY NumberPlays DESC LIMIT 10) ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_top10_least_played"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND GameId in (SELECT GameID from GamesStats ORDER BY NumberPlays ASC LIMIT 10) ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_top10_not_played"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND GameId in (SELECT GameID from GamesStats ORDER BY LastPlayed ASC LIMIT 10) ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_never_played"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND GameId NOT IN (SELECT GameID from GamesStats) ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_random10"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] ORDER BY RANDOM() LIMIT 10");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_vpw"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND (tags LIKE '%VPW%' OR GameDisplay LIKE '%VPW%') ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_vr"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND tags LIKE '%VR%' ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_4k"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND tags LIKE '%4k%' ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_kids"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND tags LIKE '%Kids%' ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_iscored"), "SELECT * FROM Games WHERE visible=1 AND EMUID = [EMULATOR_ID] AND TourneyID like '%iscored%' ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_wovp"), "SELECT * FROM Games WHERE visible=1 AND TourneyID like '%weekly%' ORDER BY GameDisplay");
    SQL_TEMPLATES.put(Messages.get("dialog.sql_template_mania"), "SELECT * FROM Games WHERE visible=1 AND TourneyID like '%mania_challenge%' ORDER BY GameDisplay");
  }

  @FXML
  private VBox dataRoot;

  @FXML
  private Button closeBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Button renameBtn;

  @FXML
  private Label playlistsCaption;
  @FXML
  private Label settingsCaption;
  @FXML
  private Label optionsCaption;
  @FXML
  private Label sqlCaption;
  @FXML
  private Label gamesCaption;
  @FXML
  private Label playlistTitleLabel;

  @FXML
  private Button assetManagerBtn;

  @FXML
  private Separator assetManagerSeparator;

  @FXML
  private CheckBox visibilityCheckbox;
  @FXML
  private CheckBox uglyCheckbox;
  @FXML
  private CheckBox defaultMediaCheckbox;
  @FXML
  private CheckBox disableSysListsCheckbox;
  @FXML
  private CheckBox sqlCheckbox;

  @FXML
  private TextArea sqlText;

  @FXML
  private TextField dofCommandText;

  @FXML
  private TextField passcodeText;

  @FXML
  private TextField mediaNameText;

  @FXML
  private ColorPicker colorPicker;

  @FXML
  private TreeView<PlaylistRepresentation> treeView;

  @FXML
  private Pane errorContainer;

  @FXML
  private Label errorLabel;

  @FXML
  private Label hintLabel;

  @FXML
  private Pane colorPickerBox;
  @FXML
  private Pane dofCommandBox;
  @FXML
  private Pane mediaNameBox;
  @FXML
  private Pane passcodeBox;
  @FXML
  private Pane uglyBox;
  @FXML
  private Pane visibleBox;
  @FXML
  private Pane mediaDefaultsBox;
  @FXML
  private Pane disableSysListsBox;

  @FXML
  private MenuButton templateSelector;

  @FXML
  private Pane settingsBox;

  @FXML
  private Button saveSQLBtn;

  @FXML
  private PlaylistTableController playlistTableController; //fxml magic! Not unused -> id + "Controller"

  private Stage dialogStage;
  private TableOverviewController tableOverviewController;
  private boolean saveDisabled = true;

  private boolean dirty = false;

  private TreeItem<PlaylistRepresentation> draggedItem;
  private TreeCell<PlaylistRepresentation> dropZone;
  private DropPosition dropPosition;



  @FXML
  private void onCancelClick(ActionEvent e) {
    onClose();
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onSQLSave(ActionEvent e) {
    String sql = sqlText.getText();
    getPlaylist().setPlayListSQL(sql);
    savePlaylist();
  }

  @FXML
  private void onRename(ActionEvent ae) {
    TreeItem<PlaylistRepresentation> selectedItem = treeView.getSelectionModel().getSelectedItem();
    if (selectedItem != null) {
      PlaylistRepresentation playlist = selectedItem.getValue();
      String oldValue = playlist.getName();
      String value = WidgetFactory.showInputDialog(dialogStage, Messages.get("dialog.rename_playlist"), Messages.get("dialog.enter_new_playlist_name"), null, null, playlist.getName());
      rename(value, oldValue, playlist);
    }
  }

  private void rename(String value, String oldValue, PlaylistRepresentation playlist) {
    if (value == null) {
      return; // dialog cancelled
    }
    value = FileUtils.replaceWindowsChars(value);
    if (!StringUtils.isEmpty(value) && !oldValue.equalsIgnoreCase(value)) {
      try {
        playlist.setName(value);

        JFXFuture.supplyAsync(() -> client.getPlaylistsService().savePlaylist(playlist))
            .thenAcceptLater(update -> reload(update, () -> {
              if (update == null) {
                WidgetFactory.showAlert(dialogStage, Messages.get("common.error"), Messages.get("dialog.playlist_renaming_failed_please_report_this_problem"));
              }
              else {
                select(treeView.getRoot(), update);
              }
            }));
      }
      catch (Exception e) {
        LOG.error("Playlist renaming failed: {}", e.getMessage(), e);
        WidgetFactory.showAlert(dialogStage, Messages.get("common.error"), Messages.get("msg.playlist_renaming_failed", e.getMessage()));
      }
    }
  }

  @FXML
  private void onMediaEdit() {
    TreeItem<PlaylistRepresentation> selectedItem = treeView.getSelectionModel().getSelectedItem();
    if (selectedItem != null) {
      dialogStage.close();
      Platform.runLater(() -> {
        TableDialogs.openTableAssetsDialog(tableOverviewController, null, selectedItem.getValue(), VPinScreen.Wheel);
      });
    }
  }

  @FXML
  private void onReload() {
    TreeItem<PlaylistRepresentation> selectedItem = treeView.getSelectionModel().getSelectedItem();
    PlaylistRepresentation selection = selectedItem != null ? selectedItem.getValue() : null;
    JFXFuture.runAsync(() -> client.getPlaylistsService().clearCache())
        .thenLater(() -> reload(null, () -> {
          if (treeView.isShowRoot()) {
            if (selectedItem != null) {
              select(treeView.getRoot(), selection);
            }
            else {
              select(treeView.getRoot(), treeView.getRoot().getValue());
            }
          }
          else {
            List<TreeItem<PlaylistRepresentation>> lists = treeView.getRoot().getChildren();
            if (selection != null) {
              select(treeView.getRoot(), selection);
            }
            else if (!lists.isEmpty()) {
              treeView.getSelectionModel().select(lists.getFirst());
            }
          }
        }));
  }

  @FXML
  private void onPlaylistCreate() {
    if (client.getFrontendService().getFrontendType().equals(FrontendType.Popper)) {
      String description = null;
      String value = WidgetFactory.showInputDialog(dialogStage, Messages.get("dialog.new_playlist"), Messages.get("dialog.enter_new_playlist_name"), description, null, Messages.get("dialog.new_playlist"));
      if (!StringUtils.isEmpty(value)) {
        value = FileUtils.replaceWindowsChars(value);
        int parentId = -1;
        TreeItem<PlaylistRepresentation> parentItem = treeView.getSelectionModel().getSelectedItem();
        if (parentItem != null) {
          parentId = parentItem.getValue().getId();
        }
        else {
          parentId = treeView.getRoot().getValue().getId();
        }

        createPlaylist(value, parentId, getDefaultGameEmulator().getId());
      }
    }
    else if (Features.IS_STANDALONE) {
      // no emulator selection, the playlists have the tables of all emulators
      String value = WidgetFactory.showInputDialog(dialogStage, Messages.get("dialog.new_playlist"), Messages.get("dialog.enter_new_playlist_name"), null, null, Messages.get("dialog.new_playlist"));
      if (!StringUtils.isEmpty(value)) {
        createPlaylist(FileUtils.replaceWindowsChars(value), -1, null);
      }
    }
    else {
      PlaylistDialogs.openCreatePlaylistDialog(this);
    }
  }

  public void createPlaylist(String value, int parentId, @Nullable Integer emulatorId) {
    try {
      PlaylistRepresentation newPlayList = new PlaylistRepresentation();
      newPlayList.setName(value);
      newPlayList.setUseDefaults(true);
      newPlayList.setVisible(true);
      newPlayList.setEmulatorId(emulatorId);
      newPlayList.setParentId(parentId);
      newPlayList.setMenuColor((int) Long.parseLong("FFFFFF", 16));
      newPlayList.setMediaName("pl_" + FileUtils.replaceWindowsChars(value));

      //workaround for PinballX
      if (!Features.PLAYLIST_EXTENDED && !Features.IS_STANDALONE) {
        newPlayList.setEmulatorId(getDefaultGameEmulator().getId());
      }

      JFXFuture
          .supplyAsync(() -> client.getPlaylistsService().savePlaylist(newPlayList))
          .thenAcceptLater(update -> reload(update, () -> {
            select(treeView.getRoot(), update);
          }))
          .onErrorLater(e -> {
            LOG.error("Playlist creation failed: {}", e.getMessage(), e);
            WidgetFactory.showAlert(dialogStage, Messages.get("common.error"), Messages.get("msg.playlist_creation_failed", e.getMessage()));
          });
    }
    catch (Exception e) {
    }
  }

  @FXML
  private void onPlaylistDelete() {
    TreeItem<PlaylistRepresentation> selectedItem = treeView.getSelectionModel().getSelectedItem();
    if (selectedItem != null) {
      PlaylistRepresentation value = selectedItem.getValue();

      String help2 = null;
      String btnText = Messages.get("dialog.delete_playlist");
      if (!selectedItem.getChildren().isEmpty()) {
        help2 = Messages.get("dialog.child_playlists_deleted_hint");
        btnText = Messages.get("tables.table_delete.delete_all");
      }

      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_playlist"), Messages.get("msg.delete_playlist", value.getName()), help2, btnText);
      if (result.isPresent() && result.get().equals(ButtonType.OK) && !selectedItem.getChildren().isEmpty()) {
        // deleting a playlist with child playlists is recursive, so ask a second time
        result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_playlist_children_confirm", value.getName()),
            Messages.get("msg.delete_playlist_children_count", countDescendants(selectedItem)),
            Messages.get("msg.delete_playlist_cannot_be_undone"), btnText);
      }
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        JFXFuture.runAsync(() -> client.getPlaylistsService().delete(value.getId()))
            .thenLater(() -> reload(value, () -> {
            }));
      }
    }
  }

  private int countDescendants(TreeItem<PlaylistRepresentation> item) {
    int count = 0;
    for (TreeItem<PlaylistRepresentation> child : item.getChildren()) {
      count += 1 + countDescendants(child);
    }
    return count;
  }

  public void setData(Stage stage, TableOverviewController tableOverviewController, PlaylistRepresentation selectedPlaylist) {
    this.dialogStage = stage;
    this.tableOverviewController = tableOverviewController;
    this.playlistTableController.setStage(dialogStage);

    dialogStage.setOnHiding(new EventHandler<WindowEvent>() {
      @Override
      public void handle(WindowEvent event) {
        if (dirty) {
          EventManager.getInstance().notifyTablesChanged();
        }
      }
    });

    reload(selectedPlaylist, null);
  }

  private void select(TreeItem<PlaylistRepresentation> root, PlaylistRepresentation selectedPlaylist) {
    if (root.getValue() == null || selectedPlaylist == null) {
      onReload();
      return;
    }

    if (root.getValue().getId() == selectedPlaylist.getId()) {
      treeView.getSelectionModel().select(root);
    }
    else {
      List<TreeItem<PlaylistRepresentation>> children = root.getChildren();
      for (TreeItem<PlaylistRepresentation> child : children) {
        select(child, selectedPlaylist);
      }
    }
  }

  private void refreshView(Optional<PlaylistRepresentation> value) {
    saveDisabled = true;

    dialogStage.setTitle(Messages.get("dialog.playlist_manager"));
    deleteBtn.setDisable(true);

    sqlText.setDisable(value.isEmpty() || !value.get().isSqlPlayList());
    if (sqlText.isDisabled()) {
      sqlText.setText("");
    }

    renameBtn.setDisable(value.isEmpty());
    sqlCheckbox.setDisable(value.isEmpty());
    visibilityCheckbox.setDisable(value.isEmpty());
    uglyCheckbox.setDisable(value.isEmpty());
    defaultMediaCheckbox.setDisable(value.isEmpty());
    disableSysListsCheckbox.setDisable(value.isEmpty());
    colorPicker.setDisable(value.isEmpty());
    dofCommandText.setDisable(value.isEmpty());
    dofCommandText.setText("");
    mediaNameText.setDisable(value.isEmpty());
    mediaNameText.setText("");
    passcodeText.setDisable(value.isEmpty());
    passcodeText.setText("");
    saveSQLBtn.setDisable(value.isEmpty());
    templateSelector.setDisable(value.isEmpty() || !value.get().isSqlPlayList());

    errorContainer.setVisible(false);
    playlistTitleLabel.setText(value.map(PlaylistRepresentation::getName).orElse("-"));

    assetManagerBtn.setDisable(value.isEmpty());
    if (value.isPresent()) {
      PlaylistRepresentation plList = value.get();
      dialogStage.setTitle(Messages.get("dialog.playlist_manager_with_name", plList.getName()));
      playlistTableController.setData(value);
      // "Favorites" and "Most Played" are no stored playlists in Standalone mode
      boolean generated = Features.IS_STANDALONE && plList.getId() <= 0;
      deleteBtn.setDisable(plList.getId() == 0 || generated);
      renameBtn.setDisable(generated);
      treeView.setEditable(!generated);

      errorContainer.setVisible(!StringUtils.isEmpty(plList.getSqlError()));
      errorLabel.setText(plList.getSqlError());

      sqlText.setText(plList.getPlayListSQL());
      sqlCheckbox.setSelected(plList.isSqlPlayList());
      visibilityCheckbox.setSelected(plList.isVisible());
      uglyCheckbox.setSelected(plList.isUglyList());
      defaultMediaCheckbox.setSelected(plList.isUseDefaults());
      disableSysListsCheckbox.setSelected(plList.isHideSysLists());
      dofCommandText.setText(plList.getDofCommand());
      mediaNameText.setText(plList.getMediaName());

      if (plList.getPassCode() != 0) {
        passcodeText.setText(String.valueOf(plList.getPassCode()));
      }
      else {
        passcodeText.setText("");
      }

      colorPicker.setValue(Color.web(WidgetFactory.hexColor(plList.getMenuColor())));
    }
    else {
      playlistTableController.setData(Optional.empty());
    }

    saveDisabled = false;
  }

  private void expandAll(TreeItem<PlaylistRepresentation> node) {
    node.setExpanded(true);
    node.getChildren().forEach(this::expandAll);
  }

  private void buildTreeModel(TreeItem<PlaylistRepresentation> parent) {
    PlaylistRepresentation value = parent.getValue();
    List<PlaylistRepresentation> children = value.getChildren();
    for (PlaylistRepresentation child : children) {
      TreeItem<PlaylistRepresentation> childNode = new TreeItem<>(child);
      parent.getChildren().add(childNode);
      buildTreeModel(childNode);
    }
  }

  private void reload(PlaylistRepresentation playlist, Runnable r) {
    JFXFuture.supplyAsync(() -> client.getPlaylistsService().getPlaylistTree())
        .thenAcceptLater(playListRoot -> {
          TreeItem<PlaylistRepresentation> root = new TreeItem<>(playListRoot);
          buildTreeModel(root);
          treeView.setRoot(root);
          treeView.setShowRoot(Features.PLAYLIST_EXTENDED);
          expandAll(root);

          if (playlist != null) {
            select(treeView.getRoot(), playlist);
          }
          else {
            select(treeView.getRoot(), treeView.getRoot().getValue());
          }

          // execute
          if (r != null) {
            r.run();
          }
          // finally refresh the sidebar
          if (playlist != null) {
            refreshSidebar(playlist);
          }
        });
  }

  @Override
  public void onDialogCancel() {
    onClose();
  }

  private void onClose() {

  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    for (Label caption : List.of(playlistsCaption, settingsCaption, optionsCaption, sqlCaption, gamesCaption)) {
      caption.setText(caption.getText().toUpperCase());
    }

    treeView.setEditable(true);
    settingsBox.managedProperty().bindBidirectional(settingsBox.visibleProperty());
    saveSQLBtn.setDisable(true);

    assetManagerSeparator.managedProperty().bindBidirectional(assetManagerSeparator.visibleProperty());
    assetManagerBtn.managedProperty().bindBidirectional(assetManagerBtn.visibleProperty());
    colorPickerBox.managedProperty().bindBidirectional(colorPickerBox.visibleProperty());
    dofCommandBox.managedProperty().bindBidirectional(dofCommandBox.visibleProperty());
    mediaNameBox.managedProperty().bindBidirectional(mediaNameBox.visibleProperty());
    passcodeBox.managedProperty().bindBidirectional(passcodeBox.visibleProperty());
    uglyBox.managedProperty().bindBidirectional(uglyBox.visibleProperty());
    visibleBox.managedProperty().bindBidirectional(visibleBox.visibleProperty());
    mediaDefaultsBox.managedProperty().bindBidirectional(mediaDefaultsBox.visibleProperty());
    disableSysListsBox.managedProperty().bindBidirectional(disableSysListsBox.visibleProperty());

    FrontendType frontendType = client.getFrontendService().getFrontendType();
    templateSelector.setVisible(frontendType.equals(FrontendType.Popper));
    hintLabel.setVisible(frontendType.equals(FrontendType.Popper));

    settingsBox.setVisible(Features.PLAYLIST_EXTENDED);
    // the playlists of the Standalone mode have no media
    assetManagerSeparator.setVisible(!Features.IS_STANDALONE);
    assetManagerBtn.setVisible(!Features.IS_STANDALONE);

    colorPickerBox.setVisible(frontendType.equals(FrontendType.Popper));
    templateSelector.setDisable(true);

    if (!frontendType.equals(FrontendType.Popper)) {
      uglyBox.setVisible(false);
      mediaDefaultsBox.setVisible(false);
      disableSysListsBox.setVisible(false);
      dofCommandBox.setVisible(false);
      passcodeBox.setVisible(false);
    }
    else {
      Set<Map.Entry<String, String>> entries = SQL_TEMPLATES.entrySet();
      for (Map.Entry<String, String> entry : entries) {
        MenuItem item = new MenuItem(entry.getKey());
        item.setOnAction(new EventHandler<ActionEvent>() {
          @Override
          public void handle(ActionEvent event) {
            sqlText.setText(formatQuery(entry.getValue()));
            onSQLSave(event);
          }

          private String formatQuery(String value) {
            TreeItem<PlaylistRepresentation> selectedItem = treeView.getSelectionModel().getSelectedItem();
            PlaylistRepresentation pl = selectedItem.getValue();

            int emuId = getDefaultGameEmulator().getId();
            value = value.replaceAll("\\[EMULATOR_ID\\]", String.valueOf(emuId));
            return value;
          }
        });
        templateSelector.getItems().add(item);
      }

    }

    errorContainer.managedProperty().bindBidirectional(errorContainer.visibleProperty());

    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);

    treeView.selectionModelProperty().get().selectedItemProperty().addListener(new ChangeListener<TreeItem<PlaylistRepresentation>>() {
      @Override
      public void changed(ObservableValue<? extends TreeItem<PlaylistRepresentation>> observable, TreeItem<PlaylistRepresentation> oldValue, TreeItem<PlaylistRepresentation> newValue) {
        if (newValue != null && newValue.getValue() != null) {
          PlaylistRepresentation value = newValue.getValue();
          refreshView(Optional.of(value));
        }
        else {
          refreshView(Optional.empty());
        }
      }
    });
    treeView.setCellFactory(t -> {
      final HBox cellNode = new HBox();

      cellNode.setAlignment(Pos.CENTER_LEFT);
      cellNode.setSpacing(6);

      final Label label = new Label();
      label.setGraphicTextGap(6);
      final Label graphics = new Label();
      cellNode.getChildren().add(graphics);
      cellNode.getChildren().add(label);

      final TextField directEditField = new TextField();

      TreeCell<PlaylistRepresentation> cell = new TreeCell<PlaylistRepresentation>() {
        @Override
        protected void updateItem(PlaylistRepresentation child, boolean empty) {
          super.updateItem(child, empty);
          if (empty) {
            setGraphic(null);
          }
          else {
            setGraphic(cellNode);
          }
        }

        @Override
        public void startEdit() {
          super.startEdit();
          String oldValue = getPlaylist().getName();
          directEditField.setText(oldValue);
          Platform.runLater(() -> {
            directEditField.requestFocus();
            directEditField.selectAll();
          });
          directEditField.setOnKeyReleased(new EventHandler<KeyEvent>() {
            @Override
            public void handle(KeyEvent t) {
              if (t.getCode() == KeyCode.ENTER) {
                String name = directEditField.getText();
                if (!StringUtils.isEmpty(name)) {
                  rename(name, oldValue, getPlaylist());
                }
                commitEdit(getPlaylist());
                //OLE done already in rename ?? 
                //savePlaylist();
              }
              else if (t.getCode() == KeyCode.ESCAPE) {
                cancelEdit();
              }
            }
          });
          setGraphic(directEditField);
        }
      };
      cell.itemProperty().addListener((obs, oldItem, newItem) -> {
        if (newItem != null) {
          label.setText(newItem.getName());
          FontIcon icon = null;
          String tooltip = null;
          if (newItem.isSqlPlayList()) {
            tooltip = Messages.get("dialog.playlist_sql");
            icon = WidgetFactory.createIcon("mdi2d-database-search-outline", 16, ThemeColors.MUTED);

          }
          else {
            tooltip = Messages.get("dialog.playlist_curated");
            icon = WidgetFactory.createIcon("mdi2f-format-list-checkbox", 16, ThemeColors.MUTED);
          }

          label.setGraphic(icon);
          label.setTooltip(new Tooltip(tooltip));

          if (!StringUtils.isEmpty(newItem.getSqlError())) {
            label.setStyle(CELL_ERROR_STYLE);
            label.setTooltip(new Tooltip(newItem.getSqlError()));
          }
          else if (!newItem.isVisible()) {
            label.setStyle(CELL_DISABLED_STYLE);
          }
          else {
            label.setStyle(CELL_DEFAULT_STYLE);
          }

          Label playlistIcon = WidgetFactory.createPlaylistIcon(newItem, uiSettings);
          TableOverviewController.createPlaylistTooltip(newItem, playlistIcon);
          graphics.setGraphic(playlistIcon.getGraphic());
        }
      });

      if (client.getFrontendService().getFrontendType().equals(FrontendType.Popper)) {
        cell.setOnDragDetected((MouseEvent event) -> dragDetected(event, cell));
        cell.setOnDragOver((DragEvent event) -> dragOver(event, cell));
        cell.setOnDragExited((DragEvent event) -> {
          if (Objects.equals(dropZone, cell)) {
            clearDropLocation();
          }
        });
        cell.setOnDragDropped((DragEvent event) -> drop(event, cell));
        cell.setOnDragDone((DragEvent event) -> {
          clearDropLocation();
          draggedItem = null;
        });
      }

      return cell;
    });

    sqlCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        sqlText.setDisable(!newValue);
        templateSelector.setDisable(!newValue);
        if (!newValue) {
          errorContainer.setVisible(false);
          getPlaylist().setSqlError(null);
          saveSQLBtn.setDisable(true);
        }
        getPlaylist().setSqlPlayList(newValue);
        savePlaylist();
      }
    });

    visibilityCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        getPlaylist().setVisible(newValue);
        savePlaylist();
      }
    });

    uglyCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        getPlaylist().setUglyList(newValue);
        savePlaylist();
      }
    });

    disableSysListsCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        getPlaylist().setHideSysLists(newValue);
        savePlaylist();
      }
    });

    defaultMediaCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        getPlaylist().setUseDefaults(newValue);
        savePlaylist();
      }
    });

    sqlText.textProperty().addListener(new ChangeListener<String>() {
      @Override
      public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue) {
        saveSQLBtn.setDisable(false);
      }
    });

    dofCommandText.textProperty().addListener(new ChangeListener<String>() {
      @Override
      public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue) {
        if (saveDisabled) {
          return;
        }

        debouncer.debounce("dofCommand", () -> {
          getPlaylist().setDofCommand(newValue);
          savePlaylist();
        }, 500);
      }
    });

    passcodeText.textProperty().addListener(new ChangeListener<String>() {
      @Override
      public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue) {
        if (saveDisabled) {
          return;
        }

        if (StringUtils.isEmpty(newValue)) {
          getPlaylist().setPassCode(0);
          savePlaylist();
          return;
        }

        try {
          Integer.parseInt(newValue);
        }
        catch (NumberFormatException e) {
          passcodeText.setText(oldValue);
          return;
        }

        if (newValue.length() < 4) {
          return;
        }

        if (newValue.length() > 4) {
          passcodeText.setText(oldValue);
          return;
        }
        getPlaylist().setPassCode(Integer.parseInt(newValue));
        savePlaylist();
      }
    });

    mediaNameText.textProperty().addListener(new ChangeListener<String>() {
      @Override
      public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue) {
        if (saveDisabled) {
          return;
        }

        if (StringUtils.isEmpty(newValue)) {
          String v = "pl_" + getPlaylist().getName();
          mediaNameText.setText(v);
          return;
        }

        String value = FileUtils.replaceWindowsChars(newValue);
        if (!value.equalsIgnoreCase(newValue)) {
          mediaNameText.setText(value);
          return;
        }

        if (!value.startsWith("pl_")) {
          value = "pl_" + getPlaylist().getName();
          mediaNameText.setText(value);
          return;
        }

        debouncer.debounce("mediaNameText", () -> {
          getPlaylist().setMediaName(newValue);
          savePlaylist();
        }, 500);
      }
    });

    colorPicker.valueProperty().addListener((observableValue, color, t1) -> {
      String colorhex = PreferenceBindingUtil.toHexString(t1);
      if (colorhex.startsWith("#")) {
        colorhex = colorhex.substring(1);
      }
      getPlaylist().setMenuColor((int) Long.parseLong(colorhex, 16));
      savePlaylist();
    });
  }

  private void clearDropLocation() {
    if (dropZone != null) {
      dropZone.setStyle("");
    }
    dropZone = null;
    dropPosition = null;
  }

  /**
   * Determines where the dragged playlist would end up when dropped onto the given cell:
   * upper quarter = before the target, lower quarter = after the target, otherwise as child of the target.
   * The root playlist can only receive children.
   */
  private DropPosition getDropPosition(DragEvent event, TreeCell<PlaylistRepresentation> treeCell) {
    TreeItem<PlaylistRepresentation> target = treeCell.getTreeItem();
    if (target.getParent() == null) {
      return DropPosition.INTO;
    }
    double height = treeCell.getHeight();
    double y = event.getY();
    if (y < height * 0.25) {
      return DropPosition.BEFORE;
    }
    if (y > height * 0.75) {
      return DropPosition.AFTER;
    }
    return DropPosition.INTO;
  }

  private boolean isDropAllowed(TreeItem<PlaylistRepresentation> target) {
    if (draggedItem == null || target == null || target.getValue() == null) {
      return false;
    }
    // a playlist can't be dropped onto itself or into one of its own sub-playlists
    TreeItem<PlaylistRepresentation> item = target;
    while (item != null) {
      if (item == draggedItem) {
        return false;
      }
      item = item.getParent();
    }
    return true;
  }

  private void dragOver(DragEvent event, TreeCell<PlaylistRepresentation> treeCell) {
    if (!event.getDragboard().hasContent(PLAYLIST_FORMAT)) {
      return;
    }
    TreeItem<PlaylistRepresentation> target = treeCell.getTreeItem();
    if (!isDropAllowed(target)) {
      clearDropLocation();
      return;
    }

    event.acceptTransferModes(TransferMode.MOVE);
    DropPosition position = getDropPosition(event, treeCell);
    if (!Objects.equals(dropZone, treeCell) || position != dropPosition) {
      clearDropLocation();
      dropZone = treeCell;
      dropPosition = position;
      dropZone.setStyle(position.style);
    }
    event.consume();
  }

  private void drop(DragEvent event, TreeCell<PlaylistRepresentation> treeCell) {
    if (!event.getDragboard().hasContent(PLAYLIST_FORMAT)) {
      return;
    }
    TreeItem<PlaylistRepresentation> target = treeCell.getTreeItem();
    if (!isDropAllowed(target)) {
      clearDropLocation();
      return;
    }

    DropPosition position = getDropPosition(event, treeCell);
    TreeItem<PlaylistRepresentation> oldParent = draggedItem.getParent();
    TreeItem<PlaylistRepresentation> newParent = position == DropPosition.INTO ? target : target.getParent();

    // move the tree item
    oldParent.getChildren().remove(draggedItem);
    switch (position) {
      case BEFORE: {
        newParent.getChildren().add(newParent.getChildren().indexOf(target), draggedItem);
        break;
      }
      case AFTER: {
        newParent.getChildren().add(newParent.getChildren().indexOf(target) + 1, draggedItem);
        break;
      }
      default: {
        newParent.getChildren().add(draggedItem);
        newParent.setExpanded(true);
      }
    }

    PlaylistRepresentation moved = draggedItem.getValue();
    moved.setParentId(newParent.getValue().getId());
    applyPlaylistOrder(newParent);
    if (oldParent != newParent) {
      applyPlaylistOrder(oldParent);
    }

    PlaylistOrder order = new PlaylistOrder();
    collectPlaylistOrder(order, treeView.getRoot());

    event.setDropCompleted(true);
    event.consume();
    clearDropLocation();
    draggedItem = null;
    dirty = true;

    JFXFuture.runAsync(() -> {
          // the parent change must be persisted first, the order update re-reads the playlists from the database
          client.getPlaylistsService().savePlaylist(moved);
          client.getPlaylistsService().savePlaylistOrder(order);
          client.getPlaylistsService().clearCache();
        })
        .thenLater(() -> reload(moved, null))
        .onErrorLater(e -> {
          LOG.error("Failed to move playlist: {}", e.getMessage(), e);
          WidgetFactory.showAlert(dialogStage, Messages.get("common.error"), Messages.get("msg.failed_to_save_playlist", e.getMessage()));
          onReload();
        });
  }

  private void dragDetected(MouseEvent event, TreeCell<PlaylistRepresentation> treeCell) {
    TreeItem<PlaylistRepresentation> item = treeCell.getTreeItem();
    // empty cells and the root can't be dragged
    if (item == null || item.getValue() == null || item.getParent() == null) {
      return;
    }
    draggedItem = item;
    Dragboard db = treeCell.startDragAndDrop(TransferMode.MOVE);
    ClipboardContent content = new ClipboardContent();
    content.put(PLAYLIST_FORMAT, String.valueOf(item.getValue().getId()));
    db.setContent(content);
    db.setDragView(treeCell.snapshot(null, null));
    event.consume();
  }

  private PlaylistRepresentation getPlaylist() {
    return treeView.getSelectionModel().getSelectedItem().getValue();
  }

  private void savePlaylist() {
    if (saveDisabled) {
      return;
    }

    TreeItem<PlaylistRepresentation> selectedItem = treeView.getSelectionModel().getSelectedItem();
    playlistTableController.setData(Optional.empty());
    if (selectedItem != null) {
      PlaylistRepresentation value = selectedItem.getValue();
      try {
        PlaylistRepresentation update = client.getPlaylistsService().savePlaylist(value);
        selectedItem.setValue(update);
        dirty = true;

        Platform.runLater(() -> {
          playlistTableController.setData(Optional.of(update));

          if (update.isSqlPlayList()) {
            errorLabel.setText(update.getSqlError());
            errorContainer.setVisible(!StringUtils.isEmpty(update.getSqlError()));
            saveSQLBtn.setDisable(true);
          }
          List<PlaylistGame> games = update.getGames();
          for (PlaylistGame playlistGame : games) {
            EventManager.getInstance().notifyTableChange(playlistGame.getId(), null);
          }
        });
      }
      catch (Exception e) {
        LOG.error("Failed to save playlist: {}", e.getMessage(), e);
        Platform.runLater(() -> {
          WidgetFactory.showAlert(dialogStage, Messages.get("common.error"), Messages.get("msg.failed_to_save_playlist", e.getMessage()));
        });
      }
    }
  }

  private void collectPlaylistOrder(PlaylistOrder order, TreeItem<PlaylistRepresentation> node) {
    List<TreeItem<PlaylistRepresentation>> children = node.getChildren();
    for (TreeItem<PlaylistRepresentation> child : children) {
      order.getPlaylistToOrderId().put(child.getValue().getId(), child.getValue().getDisplayOrder());
      collectPlaylistOrder(order, child);
    }
  }

  private GameEmulatorRepresentation getDefaultGameEmulator() {
    List<GameEmulatorRepresentation> gameEmulators = client.getEmulatorService().getVpxGameEmulators();
    gameEmulators.sort((o1, o2) -> o2.getId() - o1.getId());
    return gameEmulators.size() > 0 ? gameEmulators.getFirst() : null;
  }


  /**
   * Renumbers the display order of the direct children of the given node, matching their position in the tree.
   */
  private void applyPlaylistOrder(TreeItem<PlaylistRepresentation> node) {
    int orderId = 1000;
    for (TreeItem<PlaylistRepresentation> child : node.getChildren()) {
      child.getValue().setDisplayOrder(orderId++);
    }
  }

  public void refreshSidebar(PlaylistRepresentation playlist) {
    tableOverviewController.refreshPlaylists();
    TablesSidebarController sidebarController = tableOverviewController.getTablesController().getTablesSideBarController();
    TablesSidebarPlaylistsController playlistsController = sidebarController.getTablesSidebarPlaylistController();
    playlistsController.refreshView();
    playlistsController.refreshPlaylist(playlist, false);
  }
}
