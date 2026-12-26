package de.mephisto.vpin.ui.mania.panels;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.AccountVisibility;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.mania.util.ManiaAvatarCache;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.maniaClient;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class AccountRowPanelController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(AccountRowPanelController.class);

  @FXML
  private Label nameLabel;

  @FXML
  private CheckBox visibilityCheckbox;

  @FXML
  private Label initialsLabel;

  @FXML
  private ImageView avatarView;

  public void setData(Account account) {
    visibilityCheckbox.setSelected(AccountVisibility.searchable.equals(account.getVisibility()));
    visibilityCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        account.setVisibility(newValue ? AccountVisibility.searchable : AccountVisibility.hidden);
        visibilityCheckbox.setDisable(true);
        JFXFuture.runAsync(() -> {
              try {
                Cabinet defaultCabinetCached = maniaClient.getCabinetClient().getDefaultCabinetCached();
                maniaClient.getAccountClient().update(defaultCabinetCached.getId(), account);
              }
              catch (Exception e) {
                throw new JFXFuture.JFXRuntimeException(e.getMessage(), e);
              }
            })
            .thenLater(() -> visibilityCheckbox.setDisable(false))
            .onErrorLater(e -> {
              LOG.error("Failed to save mania account: {}", e.getMessage(), e);
              visibilityCheckbox.setDisable(false);
              WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_mania_account", e.getMessage()));
            });
      }
    });

    nameLabel.setText(account.getDisplayName());
    initialsLabel.setText(account.getInitials());
    avatarView.setImage(ManiaAvatarCache.getAvatarImage(account.getUuid()));
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
  }
}
