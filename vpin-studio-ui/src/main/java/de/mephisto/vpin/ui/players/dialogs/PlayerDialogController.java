package de.mephisto.vpin.ui.players.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.AccountVisibility;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.iscored.IScoredSettings;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.restclient.wovp.WOVPSettings;
import de.mephisto.vpin.restclient.wovp.WovpStatus;
import de.mephisto.vpin.ui.preferences.WovpAccountUI;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import eu.hansolo.tilesfx.Tile;
import eu.hansolo.tilesfx.TileBuilder;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.TextAlignment;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;

import static de.mephisto.vpin.ui.Studio.*;

public class PlayerDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(PlayerDialogController.class);

  @FXML
  private Button saveBtn;

  @FXML
  private TextField nameField;

  @FXML
  private TextField initialsField;

  @FXML
  private TextField maniaNameField;

  @FXML
  private TextField iScoredNameField;

  @FXML
  private CheckBox adminRoleCheckbox;

  @FXML
  private CheckBox achievementsCheckbox;

  @FXML
  private CheckBox vpinManiaPlayerCheckbox;

  @FXML
  private CheckBox visibilityCheckbox;

  @FXML
  private Label initialsOverlayLabel;

  @FXML
  private BorderPane avatarPane;

  @FXML
  private StackPane avatarStack;

  @FXML
  private VBox tournamentGroup;

  @FXML
  private Node iScoredBox;

  @FXML
  private VBox wovpGroup;

  @FXML
  private TextField wovpApiKeyField;

  @FXML
  private Button wovpTestBtn;

  @FXML
  private Label wovpAccountLabel;

  /**
   * The working copy that is edited, the player passed by the caller stays untouched until it has been saved.
   */
  private PlayerRepresentation player;

  /**
   * The saved player, null if the dialog has been cancelled.
   */
  private PlayerRepresentation result;

  private List<PlayerRepresentation> players = List.of();
  private String originalInitials;
  private boolean originalAdministrative;

  private Tile avatar;
  private File avatarFile;

  /**
   * The asset of the existing avatar: overwritten when the avatar is changed or reset, so no orphaned asset remains.
   */
  private long avatarAssetId = -1;

  private Cabinet cabinet;
  private Account maniaAccount;
  private boolean maniaAccountLoading;
  private boolean maniaAccountUnavailable;

  @FXML
  private void onCancelClick(ActionEvent e) {
    this.result = null;
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onSaveClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();

    String conflict = getConflict();
    if (conflict != null) {
      WidgetFactory.showAlert(stage, conflict);
      return;
    }

    boolean maniaPlayer = this.vpinManiaPlayerCheckbox.isSelected();
    if (this.maniaAccount != null && !maniaPlayer) {
      Optional<ButtonType> confirmation = WidgetFactory.showConfirmation(stage, Messages.get("dialog.vpin_mania_player"),
          Messages.get("msg.the_player_is_a_registered_vpin_mania_2", this.player.getName()), Messages.get("dialog.this_will_delete_the_online_account_and"));
      if (confirmation.isEmpty() || !confirmation.get().equals(ButtonType.OK)) {
        return;
      }
    }

    // an account that could not be loaded is left alone, so an outage never removes the link
    boolean syncMania = Features.MANIA_ENABLED && cabinet != null && !maniaAccountLoading && !maniaAccountUnavailable;
    AccountVisibility visibility = visibilityCheckbox.isSelected() ? AccountVisibility.searchable : AccountVisibility.hidden;
    PlayerSaveProgressModel model = new PlayerSaveProgressModel(this.player, syncMania, maniaPlayer, this.maniaNameField.getText(),
        visibility, this.avatarFile, this.avatarAssetId, this.avatarStack);
    ProgressResultModel progressResult = ProgressDialog.createProgressDialog(stage, model);

    PlayerRepresentation saved = null;
    List<String> messages = new ArrayList<>();
    for (Object o : progressResult.getResults()) {
      if (o instanceof PlayerRepresentation p) {
        saved = p;
      }
      else if (o != null) {
        messages.add(String.valueOf(o));
      }
    }

    if (!messages.isEmpty()) {
      WidgetFactory.showAlert(stage, String.join("\n", messages));
    }

    // on failure the dialog stays open, so the input is not lost and the save can be retried
    if (saved != null) {
      this.result = saved;
      stage.close();
    }
  }

  @FXML
  private void onWovpTest() {
    String key = StringUtils.trimToNull(wovpApiKeyField.getText());
    if (key == null) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getWovpService().test(key))
        .thenAcceptLater(response -> WovpAccountUI.showValidation(wovpAccountLabel, response))
        .onErrorLater(e -> LOG.error("Failed to test the WOVP API key: {}", e.getMessage(), e));
  }

  /**
   * Shows the WOVP account of the player's saved key, as known by the server.
   */
  private void showWovpAccount() {
    long playerId = this.player.getId();
    String savedKey = this.player.getWovpApiKey();
    JFXFuture.supplyAsync(() -> client.getWovpService().getApiKeyPlayers())
        .thenAcceptLater(statuses -> {
          //the key may have been edited in the meantime
          if (!StringUtils.equals(StringUtils.trimToNull(wovpApiKeyField.getText()), StringUtils.trimToNull(savedKey))) {
            return;
          }
          WovpStatus.WovpApiKeyStatus status = statuses.stream()
              .filter(s -> s.getStudioPlayerId() != null && s.getStudioPlayerId() == playerId).findFirst().orElse(null);
          WovpAccountUI.showStatus(wovpAccountLabel, status);
        })
        .onErrorLater(e -> LOG.error("Failed to read the WOVP accounts: {}", e.getMessage(), e));
  }

  @FXML
  private void onDelete() {
    this.avatarFile = null;
    this.player.setAvatar(null);
    this.avatar.setImage(loadBlankAvatar());
    this.validateInput();
  }

  @FXML
  private void onFileSelect(ActionEvent event) {
    Stage stage = (Stage) ((Button) event.getSource()).getScene().getWindow();

    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("players.player_edit.select_image_title"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("players.player_edit.image_files"), "*.png", "*.jpg", "*.jpeg"));

    File selection = fileChooser.showOpenDialog(stage);
    if (selection == null) {
      return;
    }

    ProgressResultModel progressResult = ProgressDialog.createProgressDialog(stage, new AvatarGeneratorProgressModel(avatar, selection));
    Object o = progressResult.getResults().isEmpty() ? null : progressResult.getResults().getFirst();
    if (o instanceof File file) {
      this.avatarFile = file;
      this.initialsOverlayLabel.setText("");
    }
    else if (o != null) {
      WidgetFactory.showAlert(stage, String.valueOf(o));
    }
  }

  private void createAvatarTile() {
    avatar = TileBuilder.create()
        .skinType(Tile.SkinType.IMAGE)
        .maxSize(200, 200)
        .backgroundColor(Color.TRANSPARENT)
        .image(loadBlankAvatar())
        .backgroundImageKeepAspect(true)
        .imageMask(Tile.ImageMask.ROUND)
        .textSize(Tile.TextSize.BIGGER)
        .textAlignment(TextAlignment.CENTER)
        .build();
    avatarPane.setCenter(avatar);
  }

  private static Image loadBlankAvatar() {
    return new Image(de.mephisto.vpin.ui.Studio.class.getResourceAsStream("avatar-blank.png"));
  }

  private void showPlayerAvatar() {
    if (this.player.getAvatar() != null) {
      this.initialsOverlayLabel.setText("");
      Image image = new Image(client.getAssetService().getAsset(AssetType.AVATAR, this.player.getAvatar().getUuid()));
      avatar.setImage(image);
    }
  }

  /**
   * The same rules the server checks: changed initials must be unique and there is only one default player.
   */
  @Nullable
  private String getConflict() {
    String initials = this.player.getInitials();
    boolean initialsChanged = !StringUtils.equalsIgnoreCase(initials, originalInitials);
    boolean adminGranted = this.player.isAdministrative() && !originalAdministrative;

    for (PlayerRepresentation other : players) {
      if (other.getId() == this.player.getId()) {
        continue;
      }
      if (initialsChanged && StringUtils.equalsIgnoreCase(initials, other.getInitials())) {
        return Messages.get("players.player_edit.initials_in_use", initials, other.getName());
      }
      if (adminGranted && other.isAdministrative()) {
        return Messages.get("players.player_edit.default_player_in_use", other.getName());
      }
    }
    return null;
  }

  private void validateInput() {
    String name = nameField.getText();
    String initials = initialsField.getText();

    // the mania state decides whether the account is kept or deleted, so wait for it
    boolean valid = !StringUtils.isEmpty(name) && !StringUtils.isEmpty(initials) && initials.length() == 3 && !maniaAccountLoading;
    this.saveBtn.setDisable(!valid);

    if (this.avatarFile == null && this.player.getAvatar() == null && !StringUtils.isEmpty(initials)) {
      this.initialsOverlayLabel.setText(StringUtils.left(initials, 3).toUpperCase());
    }
    else if (!StringUtils.isEmpty(name) && StringUtils.isEmpty(initials) && (this.avatarFile == null && this.player.getAvatar() == null)) {
      this.initialsOverlayLabel.setText(StringUtils.left(name, 3).toUpperCase());
    }
  }

  private void updateManiaControls() {
    boolean editable = Features.MANIA_ENABLED && cabinet != null && !maniaAccountLoading && !maniaAccountUnavailable;
    boolean maniaPlayer = vpinManiaPlayerCheckbox.isSelected();
    vpinManiaPlayerCheckbox.setDisable(!editable);
    maniaNameField.setDisable(!editable || !maniaPlayer);
    visibilityCheckbox.setDisable(!editable || !maniaPlayer);
  }

  private void loadManiaAccount() {
    String uuid = this.player.getManiaAccountUuid();
    if (!Features.MANIA_ENABLED || StringUtils.isEmpty(uuid)) {
      return;
    }

    maniaAccountLoading = true;
    updateManiaControls();
    validateInput();

    CompletableFuture.supplyAsync(() -> PlayerSaveProgressModel.findManiaAccount(uuid))
        .whenComplete((account, ex) -> Platform.runLater(() -> {
          maniaAccountLoading = false;
          if (ex != null) {
            LOG.warn("Failed to load VPin Mania account {}: {}", uuid, ex.getMessage());
            maniaAccountUnavailable = true;
          }
          else {
            maniaAccount = account;
            if (account != null) {
              vpinManiaPlayerCheckbox.setSelected(true);
              visibilityCheckbox.setSelected(AccountVisibility.searchable.equals(account.getVisibility()));
              maniaNameField.setText(account.getDisplayName());
            }
          }
          updateManiaControls();
          validateInput();
        }));
  }

  @Override
  public void onDialogCancel() {
    this.result = null;
  }

  /**
   * @return the saved player or null if the dialog has been cancelled
   */
  public PlayerRepresentation getPlayer() {
    return result;
  }

  public void setPlayer(@Nullable PlayerRepresentation p, List<PlayerRepresentation> players) {
    this.players = players;
    if (p != null) {
      // set before the fields are filled: their listeners write into the working copy
      this.player = p.copy();
      this.originalInitials = p.getInitials();
      this.originalAdministrative = p.isAdministrative();
      this.avatarAssetId = p.getAvatar() != null && p.getAvatar().getId() != null ? p.getAvatar().getId() : -1;

      nameField.setText(this.player.getName());
      initialsField.setText(this.player.getInitials());
      iScoredNameField.setText(this.player.getCompetitionName());
      adminRoleCheckbox.setSelected(this.player.isAdministrative());
      achievementsCheckbox.setSelected(this.player.isAchievementsEnabled());
      wovpApiKeyField.setText(this.player.getWovpApiKey());
      if (wovpGroup.isVisible() && !StringUtils.isBlank(this.player.getWovpApiKey())) {
        showWovpAccount();
      }

      showPlayerAvatar();
      loadManiaAccount();
    }
    else {
      this.adminRoleCheckbox.setSelected(players.stream().noneMatch(PlayerRepresentation::isAdministrative));
    }

    boolean otherAdmin = players.stream().anyMatch(other -> other.getId() != this.player.getId() && other.isAdministrative());
    // with several default players (restored by older versions), the others can be deselected
    this.adminRoleCheckbox.setDisable(otherAdmin && !this.player.isAdministrative());
    validateInput();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    tournamentGroup.managedProperty().bindBidirectional(tournamentGroup.visibleProperty());
    tournamentGroup.setVisible(Features.MANIA_ENABLED);
    iScoredBox.managedProperty().bindBidirectional(iScoredBox.visibleProperty());

    wovpGroup.managedProperty().bindBidirectional(wovpGroup.visibleProperty());
    WOVPSettings wovpSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.WOVP_SETTINGS, WOVPSettings.class);
    wovpGroup.setVisible(wovpSettings.isEnabled());
    wovpAccountLabel.setMinWidth(0);
    wovpAccountLabel.setMaxWidth(260);

    IScoredSettings iScoredSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.ISCORED_SETTINGS, IScoredSettings.class);
    iScoredBox.setVisible(iScoredSettings.isEnabled() && Features.ISCORED_ENABLED);

    if (Features.MANIA_ENABLED) {
      cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
      tournamentGroup.setVisible(cabinet != null);
    }

    this.player = new PlayerRepresentation();
    createAvatarTile();

    nameField.textProperty().addListener((observableValue, s, t1) -> {
      player.setName(t1);
      maniaNameField.setPromptText(t1);
      validateInput();
    });

    initialsField.textProperty().addListener((observableValue, s, t1) -> {
      String initials = StringUtils.defaultString(t1).toUpperCase();
      if (initials.length() > 3) {
        initials = initials.substring(0, 3);
        initialsField.setText(initials);
      }
      player.setInitials(initials);
      validateInput();
    });

    iScoredNameField.textProperty().addListener((observableValue, s, t1) -> player.setCompetitionName(t1));
    wovpApiKeyField.textProperty().addListener((observableValue, s, t1) -> {
      player.setWovpApiKey(StringUtils.trimToNull(t1));
      WovpAccountUI.clear(wovpAccountLabel);
    });
    wovpTestBtn.disableProperty().bind(wovpApiKeyField.textProperty().isEmpty());
    adminRoleCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> player.setAdministrative(newValue));
    achievementsCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> player.setAchievementsEnabled(newValue));
    vpinManiaPlayerCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (!newValue) {
        visibilityCheckbox.setSelected(false);
      }
      updateManiaControls();
    });

    Font font = Font.font("Impact", FontPosture.findByName("regular"), 60);
    this.initialsOverlayLabel.setFont(font);

    this.achievementsCheckbox.setSelected(player.isAchievementsEnabled());
    this.vpinManiaPlayerCheckbox.setSelected(false);
    this.visibilityCheckbox.setSelected(false);
    updateManiaControls();
    validateInput();
    this.nameField.requestFocus();
  }
}
