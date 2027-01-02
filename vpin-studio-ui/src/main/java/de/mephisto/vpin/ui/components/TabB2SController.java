package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.components.B2SServerVariant;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TabB2SController extends AbstractComponentTab implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(TabB2SController.class);

  @FXML
  private Button registerBtn;

  private final VBox variantSection = new VBox(8);
  private final Label installedVariantLabel = new Label();
  private final ComboBox<B2SServerVariant> variantCombo = new ComboBox<>();
  private final Label variantHint = new Label();

  /** true while the selection is updated with the state of the server */
  private boolean updatingVariant;

  @FXML
  private void onPrefsB2S() {
    PreferencesController.open("backglass");
  }


  @FXML
  private void onRegister() {
    File folder = client.getBackglassServiceClient().getBackglassServerFolder();
    if (folder != null) {
      File exe = new File(folder, "B2SBackglassServerRegisterApp.exe");
      super.openFile(exe);
    }
    else {
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.the_server_was_unable_to_determine_the_2"));
    }

  }

  /**
   * Adds the selection of the server variant on top of the left column.
   */
  private void initVariantSection() {
    Label caption = new Label(Messages.get("components.b2s.variant").toUpperCase());
    caption.getStyleClass().add("sm-caption");

    variantCombo.setItems(FXCollections.observableArrayList(B2SServerVariant.values()));
    variantCombo.setMaxWidth(Double.MAX_VALUE);
    variantCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(B2SServerVariant variant) {
        return variant != null ? toVariantLabel(variant, null) : "";
      }

      @Override
      public B2SServerVariant fromString(String s) {
        return null;
      }
    });
    variantCombo.valueProperty().addListener((obs, oldValue, newValue) -> {
      if (!updatingVariant && newValue != null) {
        onVariantSelected(newValue);
      }
    });

    installedVariantLabel.getStyleClass().add("sm-text");
    installedVariantLabel.setWrapText(true);
    variantHint.getStyleClass().add("sm-small");
    variantHint.setWrapText(true);
    variantHint.setMinHeight(Region.USE_PREF_SIZE);

    variantSection.getChildren().setAll(caption, installedVariantLabel, variantCombo, variantHint);
    variantSection.managedProperty().bind(variantSection.visibleProperty());
    variantSection.setVisible(false);
    componentUpdateController.getLeftContent().getChildren().addFirst(variantSection);
  }

  private void onVariantSelected(B2SServerVariant variant) {
    // not within the selection event of the combo box
    Platform.runLater(() -> {
      try {
        client.getComponentService().setVariant(getComponentType(), variant);
        componentUpdateController.fetchReleases();
      }
      catch (Exception e) {
        LOG.error("Failed to select the B2S server variant: {}", e.getMessage(), e);
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        refresh();
      }
    });
  }

  private void refreshVariant(ComponentRepresentation component) {
    B2SServerVariant installed = component.getInstalledVariant();
    B2SServerVariant variant = component.getVariant();
    // older servers do not know the variants
    variantSection.setVisible(variant != null);
    if (variant == null) {
      return;
    }

    updatingVariant = true;
    variantCombo.setValue(variant);
    updatingVariant = false;

    installedVariantLabel.setText(installed != null
        ? Messages.get("components.b2s.variant.installed", toVariantLabel(installed, component.getInstalledFileVersion()))
        : Messages.get("components.b2s.variant.not_installed"));
    variantHint.setText(component.isVariantSwitch()
        ? Messages.get("components.b2s.variant.switch_hint", toVariantLabel(installed, null), toVariantLabel(variant, null))
        : Messages.get(variant == B2SServerVariant.PRO ? "components.b2s.variant.pro_hint" : "components.b2s.variant.standard_hint"));
  }

  static String toVariantLabel(B2SServerVariant variant, @Nullable String version) {
    String name = Messages.get(variant == B2SServerVariant.PRO ? "components.b2s.variant.pro" : "components.b2s.variant.standard");
    return version != null ? name + " " + version : name;
  }

  @Nullable
  @Override
  protected String getInstallWarning() {
    return component.isVariantSwitch() ? Messages.get("components.b2s.variant.switch_warning",
        toVariantLabel(component.getInstalledVariant(), null), toVariantLabel(component.getVariant(), null)) : super.getInstallWarning();
  }

  /**
   * The servers have different assembly versions, so Windows does not find a new variant until it is registered.
   */
  @Override
  public void postProcessing(boolean simulate) {
    // the component still has the state before the installation
    B2SServerVariant variant = component.getVariant();
    if (simulate || variant == null || variant == component.getInstalledVariant() || !client.getSystemService().isLocal()) {
      return;
    }
    if (variant == client.getComponentService().getComponent(getComponentType()).getInstalledVariant()) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("components.b2s.variant.register_title"),
          Messages.get("components.b2s.variant.register_text", toVariantLabel(variant, null)), null, Messages.get("components.b2s.variant.register"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        onRegister();
      }
    }
  }

  @Override
  protected String getRemoteInstallHint() {
    return Messages.get("components.remote_hint.b2s");
  }

  @Override
  protected String getVpx109HintKey() {
    return "components.vpx109_hint.b2s";
  }

  @Override
  protected ComponentType getComponentType() {
    return ComponentType.b2sbackglass;
  }


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize();
    initVariantSection();
  }

  @Override
  protected void refreshTab(ComponentRepresentation component) {
    refreshVariant(component);
    openFolderButton.setDisable(!component.isInstalled());
    registerBtn.setDisable(!component.isInstalled() || !client.getSystemService().isLocal());
  }
}
