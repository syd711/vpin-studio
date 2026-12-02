package de.mephisto.vpin.ui;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.commons.utils.FXResizeHelper;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.representations.PreferenceEntryRepresentation;
import de.mephisto.vpin.ui.mania.ManiaSettingsController;
import de.mephisto.vpin.ui.mania.util.ManiaHelper;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class HeaderResizeableController implements Initializable {
  private static final PseudoClass MAXIMIZED = PseudoClass.getPseudoClass("maximized");
  private final static Logger LOG = LoggerFactory.getLogger(HeaderResizeableController.class);
  private final Debouncer debouncer = new Debouncer();

  @FXML
  private Button maximizeBtn;

  @FXML
  private Button minimizeBtn;

  @FXML
  private Button maniaOpenBtn;

  @FXML
  private Button maniaBtn;

  @FXML
  private Label maniaIconLabel;

  @FXML
  private Label titleLabel;

  @FXML
  private BorderPane header;

  private static MouseEvent event;
  private static Button FRIENDS_BTN;

  @FXML
  private void onMouseClick(MouseEvent e) {
    if (e.getClickCount() == 2) {
      FXResizeHelper helper = (FXResizeHelper) getStage().getUserData();
      boolean isMaximize = helper.switchWindowedMode(e);
      refreshWindowMaximizedState(isMaximize);
    }
  }

  @FXML
  private void onManiaOpen() {
    Studio.browse("https://app.vpin-mania.net");
  }

  @FXML
  private void onMania() {
    if (ToolbarController.newVersion != null) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.update", String.valueOf(ToolbarController.newVersion)), Messages.get("dialog.you_need_the_latest_vpin_studio_version"), null, Messages.get("dialog.update_2"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        Dialogs.openUpdateDialog();
      }
      return;
    }

    if (!ManiaHelper.isRegistered()) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.registration_required"), Messages.get("dialog.you_need_to_register_your_cabinet_for"), null, Messages.get("dialog.register_cabinet"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        boolean register = ManiaHelper.register();
        if (register) {
          toggleManiaView();
        }
      }
      return;
    }

    Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
    if (cabinet != null) {
      toggleManiaView();
    }
  }

  public static void toggleManiaView() {
    boolean open = ManiaSettingsController.toggle();
    if (open) {
      if (!FRIENDS_BTN.getStyleClass().contains("bar-button-selected")) {
        FRIENDS_BTN.getStyleClass().add("bar-button-selected");
      }
    }
    else {
      FRIENDS_BTN.getStyleClass().remove("bar-button-selected");
    }
  }

  private Stage getStage() {
    if (header.getScene() != null) {
      return (Stage) header.getScene().getWindow();
    }
    return null;
  }

  @FXML
  private void onCloseClick() {
    Studio.exit();
  }

  @FXML
  private void onDragDone() {
    if (titleLabel.getText() != null && !titleLabel.getText().contains("Launcher")) {
      debouncer.debounce("position", () -> {
        int y = (int) getStage().getY();
        int x = (int) getStage().getX();
        int width = (int) getStage().getWidth();
        int height = (int) getStage().getHeight();
        if (width > 0 && height > 0) {
          LocalUISettings.saveLocation(x, y, width, height);
        }
      }, 500);
    }
  }

  @FXML
  private void onMaximize() {
    FXResizeHelper helper = (FXResizeHelper) getStage().getUserData();
    boolean isMaximize = helper.switchWindowedMode(event);
    refreshWindowMaximizedState(isMaximize);
  }

  private void refreshWindowMaximizedState(boolean isMaximized) {
    FontIcon icon = WidgetFactory.createIcon(isMaximized ? "mdi2w-window-restore" : "mdi2w-window-maximize");
    icon.setIconSize(16);
    maximizeBtn.setGraphic(icon);

    header.pseudoClassStateChanged(MAXIMIZED, isMaximized);
    if (header.getScene() != null && header.getScene().getRoot() != null) {
      header.getScene().getRoot().pseudoClassStateChanged(MAXIMIZED, isMaximized);
    }
  }

  @FXML
  private void onHideClick() {
    getStage().setIconified(true);
  }

  public void setTitle(String title) {
    titleLabel.setText(title);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    header.setUserData(this);

    FRIENDS_BTN = maniaBtn;

    maniaBtn.managedProperty().bindBidirectional(maniaBtn.visibleProperty());
    maniaOpenBtn.managedProperty().bindBidirectional(maniaOpenBtn.visibleProperty());
    maniaBtn.setVisible(Features.MANIA_SOCIAL_ENABLED && Features.MANIA_ENABLED);
    maniaOpenBtn.setVisible(Features.MANIA_SOCIAL_ENABLED && Features.MANIA_ENABLED);

    if (Features.MANIA_SOCIAL_ENABLED && Features.MANIA_ENABLED) {
      ManiaHelper.isRegistered();
    }

    Image maniaImage = new Image(Studio.class.getResourceAsStream("mania.png"));
    ImageView iconMedia = new ImageView(maniaImage);
    iconMedia.setFitWidth(18);
    iconMedia.setFitHeight(18);
    maniaIconLabel.setGraphic(iconMedia);

    // both bar buttons follow the client font size (Ctrl +/-), the link button has no text that would grow it
    WidgetFactory.bindIconSizeToFontSize(iconMedia);
    WidgetFactory.bindIconSizesToFontSize(maniaOpenBtn);

    titleLabel.setText("VPin Studio (" + Studio.getVersion() + ")");
    PreferenceEntryRepresentation systemNameEntry = client.getPreferenceService().getPreference(PreferenceNames.SYSTEM_NAME);
    String name = UIDefaults.VPIN_NAME;
    if (!StringUtils.isEmpty(systemNameEntry.getValue())) {
      name = systemNameEntry.getValue();
    }
    titleLabel.setText("VPin Studio (" + Studio.getVersion() + ") - " + name);

    Platform.runLater(() -> {
      Stage stage = getStage();
      if (stage != null) {
        stage.xProperty().addListener((observable, oldValue, newValue) -> onDragDone());
        stage.yProperty().addListener((observable, oldValue, newValue) -> onDragDone());
        stage.widthProperty().addListener((observable, oldValue, newValue) -> {
          refreshWindowMaximizedState(FXResizeHelper.isMaximized(stage));
          onDragDone();
        });
        stage.heightProperty().addListener((observable, oldValue, newValue) -> {
          refreshWindowMaximizedState(FXResizeHelper.isMaximized(stage));
          onDragDone();
        });


        header.setOnMouseMoved(new EventHandler<MouseEvent>() {
              @Override
              public void handle(MouseEvent event) {
                  HeaderResizeableController.event = event;
              }
          });

          boolean isMaximize = FXResizeHelper.isMaximized(stage);
          refreshWindowMaximizedState(isMaximize);
      }


    });

  }
}
