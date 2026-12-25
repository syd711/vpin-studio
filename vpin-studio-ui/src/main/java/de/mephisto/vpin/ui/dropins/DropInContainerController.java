package de.mephisto.vpin.ui.dropins;

import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.commons.utils.TrashBin;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.util.DateUtil;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.tables.TablesController;
import de.mephisto.vpin.ui.util.SystemUtil;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.*;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.apache.commons.io.FilenameUtils;

import java.io.File;
import java.net.URL;
import java.util.*;

public class DropInContainerController implements Initializable {
  private final static int IMAGE_WIDTH = 100;
  private final static int IMAGE_HEIGHT = 75;

  @FXML
  private BorderPane root;

  @FXML
  private VBox dataPanel;

  @FXML
  private VBox dragHandler;

  @FXML
  private Label filenameLabel;

  @FXML
  private Label sizeLabel;

  @FXML
  private Button installBtn;

  @FXML
  private Button openBtn;

  @FXML
  private ImageView imageView;

  @FXML
  private HBox imageWrapper;

  @FXML
  private Separator installSeparator;

  private MenuButton dropInButton;

  private File file;

  @FXML
  private void onOpen() {
    if (file.isFile()) {
      SystemUtil.openFile(file);
    }
    else {
      SystemUtil.openFolder(file);
    }
  }

  @FXML
  private void onDelete() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.delete_file"), Messages.get("msg.move_to_trash_bin", file.getName()));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      if (!TrashBin.moveTo(file)) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.deletion_failed_another_process_is_blocking_this"));
      }
    }
    DropInManager.getInstance().reload();
  }

  @FXML
  private void onInstall() {
    NavigationItem activeNavigation = NavigationController.getActiveNavigation();
    if (activeNavigation.equals(NavigationItem.Tables) && TablesController.INSTANCE.isTablesSelected()) {
      DropInManager.getInstance().install(file);
    }
    else {
      WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.invalid_view"), Messages.get("dialog.drop_ins_can_only_be_installed_when"));
    }
  }

  public void setData(@Nullable MenuButton dropInButton, @NonNull File file) {
    this.dropInButton = dropInButton;
    this.file = file;
    dataPanel.setPrefWidth(180.0);
    imageWrapper.setVisible(true);
    imageView.setImage(null);
    filenameLabel.setText(file.getName());
    filenameLabel.setStyle("-fx-font-size: 1.071em;-fx-font-weight: bold;");
    filenameLabel.setTooltip(new Tooltip(file.getName()));
    sizeLabel.setText(Messages.get("dropins.dropin_container.size_created", FileUtils.readableFileSize(file.length()), DateUtil.formatDateTime(new Date(file.lastModified()))));
    sizeLabel.setStyle("-fx-font-size: 0.929em");

    String suffix = FilenameUtils.getExtension(file.getName()).toLowerCase();
    // images and videos are only used by the asset manager and the bulk importer
    boolean installable = AssetType.isInstallable(null, suffix);
    installBtn.setVisible(installable);
    installSeparator.setVisible(installable);

    boolean imagePreview = Arrays.asList("png", "jpg", "jpeg").contains(suffix);
    if (imagePreview) {
      // loaded in the background, twice the size for scaled displays
      imageView.setImage(new Image(file.toURI().toString(), IMAGE_WIDTH * 2, IMAGE_HEIGHT * 2, true, true, true));
      dataPanel.setPrefWidth(dataPanel.getPrefWidth() + 70);
    }
    else {
      dataPanel.setPrefWidth(dataPanel.getPrefWidth() + IMAGE_WIDTH);
      imageWrapper.setVisible(false);
    }
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    openBtn.setDisable(!OSUtil.isWindows());//TODO

    installBtn.managedProperty().bindBidirectional(installBtn.visibleProperty());
    installSeparator.managedProperty().bindBidirectional(installSeparator.visibleProperty());
    imageWrapper.managedProperty().bindBidirectional(imageWrapper.visibleProperty());
    dragHandler.setStyle("-fx-cursor: hand;");
    dataPanel.setStyle("-fx-cursor: hand;");

    root.setFocusTraversable(true);
    root.setOnMousePressed(e -> root.requestFocus());
    root.setOnKeyPressed(e -> {
      if (e.getCode() == KeyCode.DELETE) {
        onDelete();
        e.consume();
      }
    });

    root.setOnDragDetected(new EventHandler<MouseEvent>() {
      public void handle(MouseEvent event) {
        Dragboard db = root.startDragAndDrop(TransferMode.ANY);
        db.setDragView(root.snapshot(null, null));

        Map<DataFormat, Object> data = new HashMap<>();
        data.put(DataFormat.FILES, Arrays.asList(file));
        db.setContent(data);
        event.consume();
      }
    });

    root.setOnDragDone(new EventHandler<DragEvent>() {
      @Override
      public void handle(DragEvent event) {
        if (dropInButton != null) {
          dropInButton.hide();
        }
      }
    });
  }
}
