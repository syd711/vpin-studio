package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.LegacyAsset;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.validation.GameValidationTexts;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Selection of the files of the VPX 10.8 installation that are copied to a VPX 10.9 table.
 */
public class LegacyAssetsController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Label tableLabel;

  @FXML
  private Label assetColumnLabel;

  @FXML
  private Label sizeColumnLabel;

  @FXML
  private Label summaryLabel;

  @FXML
  private CheckBox selectAllCheckbox;

  @FXML
  private VBox assetBox;

  @FXML
  private Button saveBtn;

  private final List<CheckBox> checkBoxes = new ArrayList<>();

  /** set while the select-all box is updated from the rows, so its listener does not touch the rows */
  private boolean updatingSelectAll = false;

  private Stage stage;
  private GameRepresentation game;

  @FXML
  private void onSaveClick(ActionEvent e) {
    List<LegacyAsset> selection = checkBoxes.stream().filter(CheckBox::isSelected).map(c -> (LegacyAsset) c.getUserData()).toList();
    if (selection.isEmpty()) {
      return;
    }

    stage.close();
    Platform.runLater(() -> {
      ProgressResultModel result = ProgressDialog.createProgressDialog(Studio.stage, new LegacyAssetsProgressModel(game, selection));
      EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
      if (!result.getResults().isEmpty()) {
        String errors = result.getResults().stream().map(String::valueOf).collect(Collectors.joining("\n"));
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.legacy_assets_copy_failed"), errors);
      }
    });
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    assetColumnLabel.setText(assetColumnLabel.getText().toUpperCase());
    sizeColumnLabel.setText(sizeColumnLabel.getText().toUpperCase());
    selectAllCheckbox.setDisable(true);
    selectAllCheckbox.selectedProperty().addListener((observable, oldValue, newValue) -> {
      if (!updatingSelectAll) {
        checkBoxes.forEach(checkBox -> checkBox.setSelected(newValue));
      }
    });
    refreshSelection();
  }

  public void setData(Stage stage, GameRepresentation game) {
    this.stage = stage;
    this.game = game;
    tableLabel.setText(game.getGameDisplayName());
    assetBox.getChildren().setAll(createEmptyState("mdi2t-timer-sand", Messages.get("common.loading"), null));

    JFXFuture.supplyAsync(() -> client.getGameService().getLegacyAssets(game.getId()))
        .onErrorLater(e -> {
          LOG.error("Failed to read the remaining VPX 10.8 assets: {}", e.getMessage(), e);
          assetBox.getChildren().setAll(createEmptyState("mdi2a-alert-circle-outline", Messages.get("tables.legacy_assets.loading_failed"), e.getMessage()));
        })
        .thenAcceptLater(this::showAssets);
  }

  private void showAssets(List<LegacyAsset> assets) {
    checkBoxes.clear();
    assetBox.getChildren().clear();
    if (assets.isEmpty()) {
      assetBox.getChildren().add(createEmptyState("mdi2c-check-circle-outline", Messages.get("tables.legacy_assets.empty"), null));
    }
    for (LegacyAsset asset : assets) {
      assetBox.getChildren().add(createRow(asset));
    }
    selectAllCheckbox.setDisable(assets.isEmpty());
    refreshSelection();
  }

  /**
   * @return the localized type of the asset, with the screen for frontend media
   */
  static String getName(LegacyAsset asset) {
    String name = GameValidationTexts.getLegacyAssetName(asset.getType(), asset.getId());
    return asset.getScreen() != null ? name + ": " + TableAssetManagerPane.getScreenLabel(asset.getScreen(), false) : name;
  }

  private HBox createRow(LegacyAsset asset) {
    HBox row = new HBox(10);
    row.setAlignment(Pos.CENTER_LEFT);
    row.getStyleClass().addAll("sm-row", "sm-row-clickable");
    row.setPadding(new Insets(6, 10, 6, 10));

    CheckBox checkBox = new CheckBox(getName(asset));
    checkBox.getStyleClass().add("sm-text");
    checkBox.setMnemonicParsing(false);
    checkBox.setMaxWidth(Double.MAX_VALUE);
    checkBox.setUserData(asset);
    checkBox.setSelected(true);
    checkBox.selectedProperty().addListener((observable, oldValue, newValue) -> refreshSelection());
    checkBoxes.add(checkBox);

    Label sourceLabel = new Label(asset.getSource());
    sourceLabel.getStyleClass().addAll("sm-small", "sm-checkbox-hint");
    sourceLabel.setMaxWidth(Double.MAX_VALUE);
    sourceLabel.setMouseTransparent(true);

    VBox nameBox = new VBox(2, checkBox, sourceLabel);
    nameBox.setMinWidth(0);
    HBox.setHgrow(nameBox, Priority.ALWAYS);
    Tooltip.install(row, new Tooltip(Messages.get("tables.legacy_assets.paths", asset.getSource(), asset.getTarget())));

    Label files = createMetaLabel(Messages.get("tables.legacy_assets.files", asset.getFileCount()));
    Label size = createMetaLabel(FileUtils.readableFileSize(asset.getSize()));
    row.getChildren().addAll(nameBox, files, size);
    // a click on the row outside of the check box toggles it too
    row.setOnMouseClicked(event -> {
      if (event.getTarget() == row || event.getTarget() == nameBox) {
        checkBox.setSelected(!checkBox.isSelected());
      }
    });
    return row;
  }

  private static Label createMetaLabel(String text) {
    Label label = new Label(text);
    label.getStyleClass().add("sm-small");
    label.setAlignment(Pos.CENTER_RIGHT);
    label.setMinWidth(80);
    label.setPrefWidth(80);
    label.setMouseTransparent(true);
    return label;
  }

  private HBox createEmptyState(String icon, String title, String text) {
    HBox box = new HBox();
    box.getStyleClass().add("sm-empty-state");
    box.setAlignment(Pos.TOP_LEFT);
    VBox.setMargin(box, new Insets(12));

    FontIcon fontIcon = new FontIcon(icon);
    fontIcon.setIconSize(18);
    fontIcon.getStyleClass().add("c-icon-muted");

    VBox texts = new VBox(2);
    HBox.setHgrow(texts, Priority.ALWAYS);
    Label titleLabel = new Label(title);
    titleLabel.getStyleClass().add("sm-text-bold");
    texts.getChildren().add(titleLabel);
    if (text != null) {
      Label textLabel = new Label(text);
      textLabel.getStyleClass().add("sm-hint");
      textLabel.setWrapText(true);
      texts.getChildren().add(textLabel);
    }
    box.getChildren().addAll(fontIcon, texts);
    return box;
  }

  private void refreshSelection() {
    int total = checkBoxes.size();
    List<LegacyAsset> selected = checkBoxes.stream().filter(CheckBox::isSelected).map(c -> (LegacyAsset) c.getUserData()).toList();
    long size = selected.stream().mapToLong(LegacyAsset::getSize).sum();

    summaryLabel.setText(total == 0 ? "" : Messages.get("tables.legacy_assets.summary", selected.size(), total, FileUtils.readableFileSize(size)));
    saveBtn.setDisable(selected.isEmpty());
    saveBtn.setText(selected.isEmpty() ? Messages.get("tables.legacy_assets.copy") : Messages.get("tables.legacy_assets.copy_n", selected.size()));

    updatingSelectAll = true;
    selectAllCheckbox.setIndeterminate(!selected.isEmpty() && selected.size() < total);
    selectAllCheckbox.setSelected(total > 0 && selected.size() == total);
    updatingSelectAll = false;
  }

  @Override
  public void onDialogCancel() {

  }
}
