package de.mephisto.vpin.ui.dropins;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.*;
import de.mephisto.vpin.commons.utils.localsettings.LocalSettingsChangeListener;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.UploadAnalysisDispatcher;
import de.mephisto.vpin.ui.tables.UploadFinalizer;
import de.mephisto.vpin.ui.tables.dialogs.bulk.BulkImportProgressModel;
import de.mephisto.vpin.ui.util.StudioFolderChooser;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class DropInManager implements LocalSettingsChangeListener, StudioEventListener, FolderChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(DropInManager.class);
  private static final int SCAN_DELAY_MS = 100;
  private static final int PENDING_SCAN_DELAY_MS = 2000;
  private static final int MAX_PENDING_SCAN_DELAY_MS = 30000;
  private static final int MAX_LIST_HEIGHT = 600;

  private final Debouncer scanDebouncer = new Debouncer();

  private static DropInManager instance;

  private MenuButton dropInsBtn;

  private volatile File dropinsFolder;
  private FolderMonitoringThread dropinsMonitor;

  private volatile GameRepresentation gameSelection;

  private ListView<File> fileListView;

  // all files of the drop-in folder without filter, null until the folder has been scanned
  private List<File> allFiles;
  // only the result of the latest sort is shown
  private int listVersion = 0;
  // grows while files are still copied, so that a long download does not scan the folder all the time
  private volatile int pendingScanDelay = PENDING_SCAN_DELAY_MS;

  private boolean enabled = false;
  private TextField filter = new TextField();
  private DropInSort sort = DropInSort.DEFAULT;
  private final Map<DropInSort.Field, ToggleButton> sortButtons = new EnumMap<>(DropInSort.Field.class);

  public static DropInManager getInstance() {
    if (instance == null) {
      instance = new DropInManager();
    }
    return instance;
  }

  private DropInManager() {
    // initialize monitoring thread once here
    String dropInPath = LocalUISettings.getString(LocalUISettings.DROP_IN_FOLDER);
    if (dropInPath != null) {
      this.dropinsFolder = new File(dropInPath);
    }
    dropinsMonitor = new FolderMonitoringThread(this, false, true);
    dropinsMonitor.setFolder(dropinsFolder);
    dropinsMonitor.startMonitoring();
  }

  public void init(MenuButton dropInsBtn) {
    // monitor changes
    LocalUISettings.addListener(this);
    EventManager.getInstance().addListener(this);

    dropInsBtn.getStyleClass().add("base-component");

    HBox.setHgrow(filter, Priority.ALWAYS);
    filter.setStyle("-fx-font-size: 1em;");
    filter.setPromptText(Messages.get("dialog.filter_for_assets"));
    HBox.setMargin(filter, new Insets(0, 0, 3, 3));
    filter.textProperty().addListener((observable, oldValue, newValue) -> updateList(filter::requestFocus));

    Button resetBtn = new Button();
    HBox.setMargin(resetBtn, new Insets(0, 3, 3, 0));
    resetBtn.getStyleClass().add("ghost-icon-button");
    ThemeColors.setTextFill(resetBtn, ThemeColors.WHITE);
    resetBtn.setGraphic(WidgetFactory.createIcon("mdi2c-close-thick", ThemeColors.WHITE));
    resetBtn.setOnAction(new EventHandler<ActionEvent>() {
      @Override
      public void handle(ActionEvent event) {
        filter.setText("");
        event.consume();
      }
    });

    this.dropInsBtn = dropInsBtn;
    this.dropInsBtn.setVisible(false);
    this.dropInsBtn.getGraphic().setVisible(false);
    this.dropInsBtn.showingProperty().addListener((obs, oldVal, showing) -> {
      if (showing) {
        Platform.runLater(() -> {
          ScrollBar hBar = (ScrollBar) fileListView.lookup(".scroll-bar:horizontal");
          if (hBar != null) {
            hBar.setVisible(false);
            hBar.setManaged(false);
          }
        });
      }
    });
    this.dropInsBtn.setOnMouseClicked(new EventHandler<MouseEvent>() {
      @Override
      public void handle(MouseEvent event) {
        dropInsBtn.getGraphic().setVisible(false);
      }
    });

    HBox box = new HBox(3);
    box.setAlignment(Pos.CENTER_RIGHT);
    Button btn = new Button(Messages.get("tables.table_delete.delete_all"));
    HBox.setMargin(btn, new Insets(3, 3, 3, 3));
    btn.getStyleClass().add("sm-danger-button");
    btn.setGraphic(WidgetFactory.createIcon("mdi2d-delete-outline"));
    btn.setOnAction(new EventHandler<ActionEvent>() {
      @Override
      public void handle(ActionEvent event) {
        onDeleteAll();
      }
    });
    box.getChildren().add(btn);

    Button bulkImportBtn = new Button(Messages.get("dialog.bulk_importer"));
    HBox.setMargin(bulkImportBtn, new Insets(3, 3, 3, 3));
    bulkImportBtn.getStyleClass().add("sm-button");
    bulkImportBtn.setGraphic(WidgetFactory.createIcon("mdi2f-folder-multiple-image"));
    bulkImportBtn.setOnAction(new EventHandler<ActionEvent>() {
      @Override
      public void handle(ActionEvent event) {
        dropInsBtn.hide();
        TableDialogs.openBulkImporterDialog(dropinsFolder);
      }
    });
    box.getChildren().add(bulkImportBtn);
    box.getChildren().add(new Separator(Orientation.VERTICAL));
    box.getChildren().add(filter);
    box.getChildren().add(resetBtn);

    CustomMenuItem item = new CustomMenuItem();
    item.setUserData("menu");
    item.setContent(box);
    this.dropInsBtn.getItems().addFirst(item);

    sort = DropInSort.fromSetting(LocalUISettings.getString(LocalUISettings.DROP_IN_SORT));
    CustomMenuItem sortItem = new CustomMenuItem(createSortBox(), false);
    sortItem.setUserData("sort");
    this.dropInsBtn.getItems().add(1, sortItem);

    Label placeholder = new Label(Messages.get("dropins.drop_in_manager.no_drop_in_files_found"));
    placeholder.setStyle("-fx-text-fill: " + ThemeColors.TEXT_PLACEHOLDER + "; -fx-font-size: 0.929em;");
    fileListView = new ListView<>();
    fileListView.setPlaceholder(placeholder);
    fileListView.setPrefHeight(50);
    fileListView.setPrefWidth(700);
    fileListView.setMinWidth(700);
    fileListView.setFocusTraversable(false);
    fileListView.setCellFactory(lv -> new DropInListCell(dropInsBtn));
    CustomMenuItem listMenuItem = new CustomMenuItem(fileListView, false);
    listMenuItem.setUserData("list");
    this.dropInsBtn.getItems().add(listMenuItem);

    this.reload();
    localSettingsChanged(LocalUISettings.DROP_IN_FOLDER_ENABLED, LocalUISettings.getString(LocalUISettings.DROP_IN_FOLDER_ENABLED));
  }

  private HBox createSortBox() {
    HBox segments = new HBox();
    segments.setAlignment(Pos.CENTER_LEFT);
    segments.getStyleClass().add("sm-segmented");
    addSortButton(segments, DropInSort.Field.NAME, Messages.get("dropins.drop_in_manager.sort_name"));
    addSortButton(segments, DropInSort.Field.DATE, Messages.get("dropins.drop_in_manager.sort_date"));
    addSortButton(segments, DropInSort.Field.SIZE, Messages.get("dropins.drop_in_manager.sort_size"));
    updateSortButtons();

    Label label = new Label(Messages.get("dropins.drop_in_manager.sort_by"));
    label.getStyleClass().add("sm-text");
    HBox sortBox = new HBox(8, label, segments);
    sortBox.setAlignment(Pos.CENTER_LEFT);
    sortBox.setPadding(new Insets(0, 3, 6, 3));
    return sortBox;
  }

  private void addSortButton(HBox parent, DropInSort.Field field, String text) {
    ToggleButton button = new ToggleButton(text);
    button.setContentDisplay(ContentDisplay.RIGHT);
    button.setFocusTraversable(false);
    button.setOnAction(event -> {
      sort = sort.select(field);
      LocalUISettings.saveProperty(LocalUISettings.DROP_IN_SORT, sort.toSetting());
      updateSortButtons();
      updateList(() -> fileListView.scrollTo(0));
      event.consume();
    });
    sortButtons.put(field, button);
    parent.getChildren().add(button);
  }

  private void updateSortButtons() {
    sortButtons.forEach((field, button) -> {
      boolean active = field == sort.field();
      button.setSelected(active);
      // the invisible arrow of the other buttons reserves the space, so that the buttons keep their width
      FontIcon arrow = WidgetFactory.createIcon(sort.ascending() ? "mdi2a-arrow-up" : "mdi2a-arrow-down", 16, null);
      arrow.setVisible(active);
      button.setGraphic(arrow);
    });
  }

  private void onDeleteAll() {
    List<File> files = new ArrayList<>(fileListView.getItems());
    if (files.isEmpty()) {
      return;
    }
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dropins.drop_in_manager.delete_files", files.size()), Messages.get("dropins.drop_in_manager.delete_files_info"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      long failed = files.stream().filter(f -> !TrashBin.moveTo(f)).count();
      if (failed > 0) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dropins.drop_in_manager.delete_failed", failed));
      }
    }
    reload();
  }

  /**
   * Scans the drop-in folder in the background and updates the menu.
   */
  public void reload() {
    pendingScanDelay = PENDING_SCAN_DELAY_MS;
    reload(SCAN_DELAY_MS);
  }

  private void reload(int delayMs) {
    scanDebouncer.debounce("scan", () -> {
      File folder = dropinsFolder;
      DropInFiles.Scan scan = folder != null && folder.isDirectory() ? DropInFiles.scan(folder) : new DropInFiles.Scan(List.of(), false);
      Platform.runLater(() -> {
        if (Objects.equals(folder, dropinsFolder)) {
          onScanFinished(scan);
        }
      });
    }, delayMs);
  }

  private void onScanFinished(DropInFiles.Scan scan) {
    if (allFiles != null && !new HashSet<>(allFiles).containsAll(scan.files())) {
      dropInsBtn.getGraphic().setVisible(true);
    }
    allFiles = scan.files();
    updateList(null);

    if (scan.pending() && enabled) {
      // there is no event once a copy is finished
      reload(pendingScanDelay);
      pendingScanDelay = Math.min(pendingScanDelay * 2, MAX_PENDING_SCAN_DELAY_MS);
    }
  }

  /**
   * Applies the filter and the sort order to the scanned files. Runs on the JavaFX thread, only the file attributes
   * for the sorting are read in the background.
   */
  private void updateList(@Nullable Runnable finished) {
    int version = ++listVersion;
    DropInSort currentSort = sort;
    String term = StringUtils.defaultString(filter.getText()).toLowerCase();
    List<File> files = allFiles == null ? List.of() : allFiles.stream().filter(f -> f.getName().toLowerCase().contains(term)).toList();
    JFXFuture.supplyAsync(() -> currentSort.sort(files))
        .thenAcceptLater(sorted -> {
          if (version != listVersion) {
            return;
          }
          fileListView.getItems().setAll(sorted);
          fileListView.setPrefHeight(sorted.isEmpty() ? 50 : Math.min(sorted.size() * 90.0, MAX_LIST_HEIGHT));
          if (finished != null) {
            Platform.runLater(finished);
          }
        });
  }

  @Override
  public void localSettingsChanged(@NonNull String key, @Nullable String value) {
    if (key.equals(LocalUISettings.DROP_IN_FOLDER_ENABLED)) {
      if (value != null) {
        enabled = Boolean.parseBoolean(value);
        LOG.info("Drop-in monitoring enabled: " + enabled);
        Platform.runLater(() -> {
          dropInsBtn.setVisible(enabled);
        });

        if (enabled) {
          dropinsMonitor.startMonitoring();
          // files that were added in the meantime are not reported by the monitor
          allFiles = null;
          reload();
        }
        else {
          dropinsMonitor.stopMonitoring();
        }
      }
    }
    else if (key.equals(LocalUISettings.DROP_IN_FOLDER)) {
      if (value != null) {
        File dropFolder = new File(value);
        this.dropinsFolder = dropFolder;
        this.allFiles = null;

        dropinsMonitor.setFolder(dropFolder);
        reload();

        if (dropFolder.exists()) {
          LOG.info("Changed drop-in folder to \"" + dropFolder.getAbsolutePath() + "\"");
          Platform.runLater(() -> {
            dropInsBtn.setVisible(true);
          });
          return;
        }
      }

      Platform.runLater(() -> {
        dropInsBtn.setVisible(false);
      });
    }
  }

  @Override
  public void tablesSelected(List<GameRepresentation> games) {
    this.gameSelection = games.isEmpty() ? null : games.getFirst();
  }

  public void install(File file) {
    GameRepresentation game = gameSelection;
    UploadAnalysisDispatcher.dispatch(file, game, new UploadFinalizer() {
      @Override
      public void run() {
        runPostAction(file, () -> game);
      }

      @Override
      public void tableUploaded(@NonNull UploadDescriptor uploadDescriptor) {
        // a table upload may create a new game, use that one instead of the selection
        int gameId = uploadDescriptor.getGameId();
        runPostAction(file, () -> gameId > 0 ? client.getGameService().getGame(gameId) : null);
      }
    });
  }

  private record PostAction(UISettings settings, @Nullable GameRepresentation game) {
  }

  private void runPostAction(File file, Supplier<GameRepresentation> gameSupplier) {
    JFXFuture.supplyAsync(() -> {
          UISettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
          boolean gameRequired = settings.getDropinPostAction() == UISettings.DROP_IN_POSTACTION_MOVETOTABLEFOLDER;
          return new PostAction(settings, gameRequired ? gameSupplier.get() : null);
        })
        .thenAcceptLater(action -> executePostAction(file, action))
        .onErrorLater(e -> {
          LOG.error("Drop-in post action failed for \"{}\": {}", file.getAbsolutePath(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dropins.drop_in_manager.post_action_failed", file.getName()), e.getMessage());
        });
  }

  private void executePostAction(File file, PostAction action) {
    UISettings uiSettings = action.settings();
    File postTargetFolder = getPostTargetFolder(uiSettings);
    switch (uiSettings.getDropinPostAction()) {
      case UISettings.DROP_IN_POSTACTION_MOVETOFOLDER: {
        if (postTargetFolder == null) {
          logMissingTargetFolder(file);
          break;
        }
        moveFile(file, postTargetFolder, null);
        break;
      }
      case UISettings.DROP_IN_POSTACTION_MOVETOTABLEFOLDER: {
        if (postTargetFolder == null) {
          logMissingTargetFolder(file);
          break;
        }
        if (action.game() != null) {
          moveFile(file, postTargetFolder, BulkImportProgressModel.folderName(action.game()));
        }
        else {
          WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.no_game_selected"), Messages.get("dialog.no_game_selected_so_cannot_determine_target"));
        }
        break;
      }
      case UISettings.DROP_IN_POSTACTION_MOVETO: {
        StudioFolderChooser chooser = new StudioFolderChooser();
        chooser.setTitle(Messages.get("dialog.select_target_folder"));
        File targetFolder = chooser.showOpenDialog(Studio.stage);
        if (targetFolder != null) {
          moveFile(file, targetFolder, null);
        }
        break;
      }
      case UISettings.DROP_IN_POSTACTION_MOVETOTRASH: {
        if (!TrashBin.isSupported()) {
          deleteFile(file);
          break;
        }
        boolean confirmed = true;
        if (uiSettings.isConfirmDropInMoveToTrash()) {
          Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_file_2"), Messages.get("msg.delete", file.getAbsolutePath()), Messages.get("dialog.the_file_will_be_moved_to_the"));
          confirmed = result.isPresent() && result.get().equals(ButtonType.OK);
        }
        if (confirmed && !TrashBin.moveTo(file)) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.cannot_move_file_to_trash"), Messages.get("msg.the_file_couldn_t_be_moved_to", file.getAbsolutePath()));
        }
        break;
      }
      case UISettings.DROP_IN_POSTACTION_DELETE: {
        deleteFile(file);
        break;
      }
      default: {
        // DROP_IN_POSTACTION_DONOTHING
      }
    }
  }

  /**
   * The action is a setting of the server, but the folder is one of this client: without a folder the file is kept.
   */
  private void logMissingTargetFolder(File file) {
    LOG.info("Installed drop-in file \"{}\" is kept, no target folder is set in the client settings.", file.getAbsolutePath());
  }

  private void deleteFile(File file) {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_file_2"), Messages.get("msg.delete_file", file.getAbsolutePath()), Messages.get("dialog.the_file_cannot_be_recovered"));
    boolean confirmed = result.isPresent() && result.get().equals(ButtonType.OK);
    if (confirmed && !file.delete()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.cannot_delete_file"), Messages.get("msg.the_file_couldn_t_be_deleted", file.getAbsolutePath()));
    }
  }

  /**
   * The folder of this client the installed files are moved to. Older versions stored it on the server.
   */
  @Nullable
  public static File getPostTargetFolder(@NonNull UISettings uiSettings) {
    String path = LocalUISettings.getString(LocalUISettings.DROP_IN_POST_TARGET_FOLDER);
    if (StringUtils.isBlank(path)) {
      path = uiSettings.getDropinPostTargetFolder();
    }
    return StringUtils.isBlank(path) ? null : new File(path);
  }

  private void moveFile(File file, @NonNull File target, @Nullable String subfolder) {
    if (!target.exists()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.target_folder_doesn_t_exist"), Messages.get("msg.the_target_folder_doesn_t_exist", target.getAbsolutePath()));
      return;
    }
    if (subfolder != null) {
      target = new File(target, subfolder);
      if (!target.exists() && !target.mkdirs()) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.cannot_create_target_table_folder"), Messages.get("msg.the_target_table_folder_couldn_t_be", target.getAbsolutePath()));
        return;
      }
    }
    File targetFile = new File(target, file.getName());
    if (DropInFiles.isSameFile(file, targetFile)) {
      LOG.info("Drop-in file \"{}\" is already in the target folder.", file.getAbsolutePath());
      return;
    }
    if (targetFile.exists()) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.overwrite_file"), Messages.get("msg.a_file_with_same_name_already_exists", file.getName()), Messages.get("dialog.do_you_want_to_overwrite_it"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return;
      }
    }
    JFXFuture.runAsync(() -> {
          try {
            DropInFiles.move(file, targetFile);
          }
          catch (IOException e) {
            LOG.error("Cannot move file \"{}\" to \"{}\": {}", file.getAbsolutePath(), targetFile.getAbsolutePath(), e.getMessage(), e);
            throw new UncheckedIOException(e);
          }
        })
        .thenLater(this::reload)
        .onErrorLater(e -> WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.file_cannot_be_copied"), Messages.get("msg.the_file_couldn_t_be_copied_in", file.getName())));
  }

  @Override
  public void notifyFolderChange(@NonNull File folder, @Nullable File file) {
    reload();
  }

  private static class DropInListCell extends ListCell<File> {
    private final MenuButton menuButton;
    private BorderPane root;
    private DropInContainerController controller;

    DropInListCell(MenuButton menuButton) {
      this.menuButton = menuButton;
      setPadding(Insets.EMPTY);
    }

    @Override
    protected void updateItem(File file, boolean empty) {
      super.updateItem(file, empty);
      if (empty || file == null) {
        setGraphic(null);
        return;
      }
      if (root == null) {
        try {
          FXMLLoader loader = new FXMLLoader(DropInContainerController.class.getResource("dropin-container.fxml"));
          loader.setResources(Messages.getBundle());
          root = loader.load();
          root.getStyleClass().add("dropin-menu-item");
          controller = loader.getController();
        }
        catch (IOException e) {
          LOG.error("Failed to load drop in container: " + e.getMessage(), e);
          setGraphic(null);
          return;
        }
      }
      controller.setData(menuButton, file);
      setGraphic(root);
    }
  }
}
