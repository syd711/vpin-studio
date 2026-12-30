package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.altsound.AltSound;
import de.mephisto.vpin.restclient.altsound.AltSoundFormats;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.altsound.Rom2AltSoundInfo;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.StudioEventListener;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.validation.GameValidationTexts;
import de.mephisto.vpin.ui.util.DismissalUtil;
import de.mephisto.vpin.ui.util.LocalizedValidation;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import de.mephisto.vpin.commons.utils.i18n.Messages;

import static de.mephisto.vpin.ui.Studio.Features;

public class TablesSidebarAltSoundController implements Initializable, StudioEventListener {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Button altSoundBtn;

  @FXML
  private Button reloadBtn;

  @FXML
  private Button restoreBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Button uploadBtn;

  @FXML
  private Button rom2AltSoundBtn;

  @FXML
  private Label nameLabel;

  @FXML
  private Label entriesLabel;

  @FXML
  private Label filesLabel;

  @FXML
  private Label lastModifiedLabel;

  @FXML
  private Label bundleSizeLabel;

  @FXML
  private Label formatLabel;

  @FXML
  private VBox dataRoot;

  @FXML
  private VBox emptyDataBox;

  @FXML
  private VBox dataBox;

  @FXML
  private VBox errorBox;

  @FXML
  private Label errorTitle;

  @FXML
  private Label errorText;

  @FXML
  private Pane altSoundRoot;

  private Optional<GameRepresentation> game = Optional.empty();

  private TablesSidebarController tablesSidebarController;

  private AltSound altSound;
  private ValidationState validationState;

  // Add a public no-args constructor
  public TablesSidebarAltSoundController() {
  }

  @FXML
  private void onUpload() {
    TableDialogs.openAltSoundUploadDialog(this.game.orElse(null), null, null, null);
  }

  @FXML
  private void onRom2AltSound() {
    game.ifPresent(TableDialogs::openRom2AltSoundDialog);
  }

  @FXML
  private void onDelete() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_altsound_package_for_table", this.game.get().getGameDisplayName()));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      ProgressDialog.createProgressDialog(new AltSoundDeleteProgressModel(this.game.get()));
      this.onReload();
    }
  }

  @FXML
  private void onAltSoundEdit() {
    if (game.isPresent() && game.get().isAltSoundAvailable() && altSound != null) {
      if (altSound.getFormat() == null || altSound.getFormat().equals(AltSoundFormats.altsound)) {
        tablesSidebarController.getTableOverviewController().showAltSoundEditor(this.game.get(), altSound);
      }
      else if (altSound.getFormat().equals(AltSoundFormats.gsound)) {
        if (altSound.getFilesize() == -1) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.invalid_configuration"), Messages.get("dialog.the_table_must_be_played_once_so"));
          return;
        }
        // the editor works on its own instance, so that closing it discards the unsaved changes
        AltSound editorAltSound = Studio.client.getAltSoundService().getAltSound(this.game.get().getId());
        tablesSidebarController.getTableOverviewController().showAltSound2Editor(this.game.get(), editorAltSound);
      }
      else if (altSound.getFormat().equals(AltSoundFormats.legacy)) {
        WidgetFactory.showInformation(Studio.stage, Messages.get("msg.alt_sound_legacy_format"), Messages.get("msg.alt_sound_legacy_format_hint"));
      }
      else {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.unknown_alt_sound_format", String.valueOf(altSound.getFormat())));
      }
    }
  }

  @FXML
  private void onDismiss() {
    GameRepresentation g = game.get();
    DismissalUtil.dismissValidation(g, this.validationState);
  }


  @FXML
  private void onReload() {
    this.reloadBtn.setDisable(true);
    tablesSidebarController.getTableOverviewController().closeEditors();

    if (game.isPresent()) {
      Platform.runLater(() -> {
        Studio.client.getGameService().reload(this.game.get().getId());
        ProgressDialog.createProgressDialog(new AltSoundRefreshProgressModel(game.get()));
        this.reloadBtn.setDisable(false);
        EventManager.getInstance().notifyTableChange(this.game.get().getId(), this.game.get().getRom());
      });
    }
  }

  @FXML
  private void onRestore() {
    if (game.isPresent() && game.get().isAltSoundAvailable()) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("dialog.restore_backup"), Messages.get("dialog.revert_all_changes_and_restore_the_original"), null, Messages.get("dialog.restore_backup_2"));
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        tablesSidebarController.getTableOverviewController().closeEditors();
        Studio.client.getAltSoundService().restoreAltSound(game.get().getId());
        EventManager.getInstance().notifyTableChange(game.get().getId(), game.get().getRom());
      }
    }
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    dataBox.managedProperty().bindBidirectional(dataBox.visibleProperty());
    emptyDataBox.managedProperty().bindBidirectional(emptyDataBox.visibleProperty());
    errorBox.managedProperty().bindBidirectional(errorBox.visibleProperty());
    dataBox.setVisible(false);
    emptyDataBox.setVisible(true);
    deleteBtn.setDisable(true);
    rom2AltSoundBtn.managedProperty().bind(rom2AltSoundBtn.visibleProperty());
    rom2AltSoundBtn.setVisible(false);
    EventManager.getInstance().addListener(this);
  }

  @Override
  public void thirdPartyVersionUpdated(@NonNull ComponentType type) {
    if (type == ComponentType.rom2altsound) {
      Platform.runLater(() -> refreshRom2AltSoundButton(this.game));
    }
  }

  public void setGame(Optional<GameRepresentation> game) {
    this.game = game;
    this.refreshView(game);
  }

  public void refreshView(Optional<GameRepresentation> g) {
    this.validationState = null;
    reloadBtn.setDisable(g.isEmpty());

    dataBox.setVisible(false);
    emptyDataBox.setVisible(true);
    uploadBtn.setDisable(g.isEmpty() || StringUtils.isEmpty(g.get().getRom()));
    refreshRom2AltSoundButton(g);
    deleteBtn.setDisable(true);
    altSoundBtn.setDisable(true);
    restoreBtn.setDisable(true);

    nameLabel.setText("-");
    entriesLabel.setText("-");
    filesLabel.setText("-");
    bundleSizeLabel.setText("-");
    lastModifiedLabel.setText("-");
    formatLabel.setText("-");

    errorBox.setVisible(false);

    if (g.isPresent() && g.get().isAltSoundAvailable()) {
      GameRepresentation game = g.get();
      JFXFuture.supplyAsync(() -> Studio.client.getAltSoundService().getAltSound(game.getId()))
          .thenAcceptLater(altSound -> {
            this.altSound = altSound;

            boolean altSoundAvailable = altSound != null;
            dataBox.setVisible(altSoundAvailable);
            emptyDataBox.setVisible(!altSoundAvailable);

            deleteBtn.setDisable(!altSoundAvailable);
            altSoundBtn.setDisable(!altSoundAvailable);
            restoreBtn.setDisable(!altSoundAvailable);

            if (altSound != null) {
              nameLabel.setText(altSound.getName());
              entriesLabel.setText(String.valueOf(altSound.getEntries().size()));
              filesLabel.setText(String.valueOf(altSound.getFiles()));

              long filesize = altSound.getFilesize();
              if (filesize == -1) {
                formatLabel.setText(Messages.get("dialog.altsound_format_not_played", altSound.getFormat()));
              }
              else {
                bundleSizeLabel.setText(FileUtils.readableFileSize(altSound.getFilesize()));
                lastModifiedLabel.setText(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(altSound.getModificationDate()));
                formatLabel.setText(altSound.getFormat());
              }

              List<ValidationState> validationStates = altSound.getValidationStates();
              errorBox.setVisible(!validationStates.isEmpty());
              if (!validationStates.isEmpty()) {
                validationState = validationStates.getFirst();
                LocalizedValidation validationResult = GameValidationTexts.getValidationResult(game, validationState);
                errorTitle.setText(validationResult.getLabel());
                errorText.setText(validationResult.getText());
              }
            }
          });
    }
  }

  /**
   * Only visible if the rom2altsound component is installed.
   * Only enabled for tables with a ROM and without ALT sound, and when rom2altsound supports the ROM.
   */
  private void refreshRom2AltSoundButton(Optional<GameRepresentation> g) {
    rom2AltSoundBtn.setDisable(true);
    if (!Features.ROM2ALTSOUND_ENABLED || g.isEmpty()) {
      rom2AltSoundBtn.setVisible(false);
      return;
    }

    int gameId = g.get().getId();
    boolean applicable = !StringUtils.isEmpty(g.get().getRom()) && !g.get().isAltSoundAvailable();
    JFXFuture.supplyAsync(() -> Studio.client.getAltSoundService().isRom2AltSoundAvailable())
        .thenAcceptLater(installed -> {
          rom2AltSoundBtn.setVisible(installed);
          if (installed && applicable) {
            checkRom(gameId);
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to check the rom2altsound installation: {}", e.getMessage());
          rom2AltSoundBtn.setVisible(false);
        });
  }

  private void checkRom(int gameId) {
    JFXFuture.supplyAsync(() -> {
          Rom2AltSoundInfo info = Studio.client.getAltSoundService().getRom2AltSoundInfo(gameId);
          return info != null && info.isSupported() && !info.isAltSoundExists();
        })
        .thenAcceptLater(enabled -> {
          // the selection may have changed meanwhile
          if (this.game.isPresent() && this.game.get().getId() == gameId) {
            rom2AltSoundBtn.setDisable(!enabled);
          }
        })
        .onErrorLater(e -> LOG.error("Failed to check the ROM of game {} for rom2altsound: {}", gameId, e.getMessage()));
  }

  public void setSidebarController(TablesSidebarController tablesSidebarController) {
    this.tablesSidebarController = tablesSidebarController;
  }
}
