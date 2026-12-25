package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.vr.VRFilesInfo;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.preferences.dialogs.PreferencesDialogs;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.FileChooser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.*;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;

public class VRPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(VRPreferencesController.class);

  @FXML
  private CheckBox enabledCheckbox;

  @FXML
  private ComboBox<GameEmulatorRepresentation> emulatorCombo;

  @FXML
  private Label dmdDeviceIniText;

  @FXML
  private Label dmdDeviceIniTextVr;

  @FXML
  private Label vPinballXIniText;

  @FXML
  private Label vPinballXIniTextVr;

  @FXML
  private Button editBtn;

  @FXML
  private Button editBtn1;

  @FXML
  private Label sharedFilesHint;

  @FXML
  private Label overriddenIniHint;

  private VRFilesInfo vrFiles;

  @FXML
  private void onButtonRecord() {
    PreferencesDialogs.openButtonRecorder();
  }

  @FXML
  private void onDocumentationLink() {
    Studio.browse("https://github.com/syd711/vpin-studio/wiki/VR-Support");
  }

  @FXML
  private void onDMDDeviceIniUpload() {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_dmddevice_ini"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(".ini", "DMDDevice.ini"));

    upload(fileChooser.showOpenDialog(Studio.stage));
  }

  @FXML
  private void onVPinballXIniUpload() {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("dialog.select_vpinballx_ini"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(".ini", "VPinballX.ini"));

    upload(fileChooser.showOpenDialog(Studio.stage));
  }

  private void upload(File file) {
    GameEmulatorRepresentation emulator = emulatorCombo.getValue();
    if (file != null && file.exists() && emulator != null) {
      Platform.runLater(() -> {
        ProgressResultModel result = ProgressDialog.createProgressDialog(new VRFileUploadProgressModel(Messages.get("dialog.uploading_file", file.getName()), file, emulator.getId()));
        if (result != null && result.getWithError() > 0) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("pref.vr.upload_failed", file.getName()));
        }
        refreshFiles(emulator);
      });
    }
  }

  @FXML
  private void onEditDmdDeviceIni() {
    if (vrFiles != null) {
      edit(vrFiles.getDmdDeviceIniVrEditPath(), Messages.get("pref.vr.dmddevice_ini_vr"));
    }
  }

  @FXML
  private void onEditVPinballXIni() {
    if (vrFiles != null) {
      edit(vrFiles.getvPinballXIniVrEditPath(), Messages.get("pref.vr.vpinballx_ini_vr"));
    }
  }

  /**
   * Edits the current VR version: the file in the resources folder, or the runtime file while the VR mode is active.
   */
  private void edit(String path, String title) {
    if (path == null) {
      return;
    }
    try {
      TextEditorFile textEditorFile = new TextEditorFile(TextEditorFileTypes.LOCAL_GAME_FILE);
      textEditorFile.setPath(path);
      Dialogs.openTextEditor(textEditorFile, title);
    }
    catch (Exception e) {
      LOG.error("Failed to open {}: {}", path, e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_open_ini_file", e.getMessage()));
    }
    refreshFiles(emulatorCombo.getValue());
  }


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    VRSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);

    enabledCheckbox.setSelected(settings.isEnabled());
    enabledCheckbox.selectedProperty().addListener(new ChangeListener<Boolean>() {
      @Override
      public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
        //reload, the VR mode may have been toggled since this page was opened
        client.getPreferenceService().clearCache(PreferenceNames.VR_SETTINGS);
        VRSettings current = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
        current.setEnabled(newValue);
        client.getPreferenceService().setJsonPreference(current);
      }
    });

    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    List<GameEmulatorRepresentation> emulators = new ArrayList<>(client.getEmulatorService().getGameEmulatorsUncached());
    List<GameEmulatorRepresentation> filtered = emulators.stream()
        .filter(e -> e.isEnabled())
        .filter(e -> e.isVpxEmulator())
        .filter(e -> !uiSettings.getIgnoredEmulatorIds().contains(Integer.valueOf(e.getId())))
        .sorted(Comparator.comparing(GameEmulatorRepresentation::getName))
        .collect(Collectors.toList());

    this.emulatorCombo.setItems(FXCollections.observableList(filtered));
    this.emulatorCombo.setDisable(filtered.isEmpty());
    this.emulatorCombo.valueProperty().addListener(new ChangeListener<GameEmulatorRepresentation>() {
      @Override
      public void changed(ObservableValue<? extends GameEmulatorRepresentation> observable, GameEmulatorRepresentation oldValue, GameEmulatorRepresentation newValue) {
        refreshFiles(newValue);
      }
    });

    if (!filtered.isEmpty()) {
      this.emulatorCombo.getSelectionModel().selectFirst();
    }
    else {
      refreshFiles(null);
    }
  }

  private void refreshFiles(GameEmulatorRepresentation newValue) {
    vrFiles = newValue != null ? client.getVRService().getVRFiles(newValue.getId()) : null;

    setFileLabel(dmdDeviceIniText, vrFiles != null ? vrFiles.getDmdDeviceIni() : null);
    setFileLabel(vPinballXIniText, vrFiles != null ? vrFiles.getvPinballXIni() : null);

    setVRFileLabel(dmdDeviceIniTextVr, "pref.vr.file_not_uploaded", vrFiles != null ? vrFiles.getDmdDeviceIniVr() : null,
        vrFiles != null && vrFiles.isDmdDeviceIniVrAvailable(), vrFiles != null && vrFiles.isDmdDeviceIniVrActive());
    boolean overridden = vrFiles != null && vrFiles.isvPinballXIniOverridden();
    overriddenIniHint.setManaged(overridden);
    overriddenIniHint.setVisible(overridden);
    setVRFileLabel(vPinballXIniTextVr, overridden ? "pref.vr.file_optional" : "pref.vr.file_not_uploaded", vrFiles != null ? vrFiles.getvPinballXIniVr() : null,
        vrFiles != null && vrFiles.isvPinballXIniVrAvailable(), vrFiles != null && vrFiles.isvPinballXIniVrActive());

    List<String> hints = new ArrayList<>();
    if (vrFiles != null) {
      addSharedHint(hints, vrFiles.getDmdDeviceIni(), vrFiles.getDmdDeviceIniSharedWith(), vrFiles.getDmdDeviceIniVrUsedOf());
      addSharedHint(hints, vrFiles.getvPinballXIni(), vrFiles.getvPinballXIniSharedWith(), vrFiles.getvPinballXIniVrUsedOf());
    }
    sharedFilesHint.setText(String.join("\n", hints));
    sharedFilesHint.setManaged(!hints.isEmpty());
    sharedFilesHint.setVisible(!hints.isEmpty());

    editBtn.setDisable(vrFiles == null || vrFiles.getDmdDeviceIniVrEditPath() == null);
    editBtn1.setDisable(vrFiles == null || vrFiles.getvPinballXIniVrEditPath() == null);
  }

  private static void addSharedHint(List<String> hints, String path, List<String> sharedWith, String vrUsedOf) {
    if (path == null || sharedWith.isEmpty()) {
      return;
    }
    String hint = Messages.get("pref.vr.file_shared", new File(path).getName(), String.join(", ", sharedWith));
    if (vrUsedOf != null) {
      hint += " " + Messages.get("pref.vr.file_shared_used", vrUsedOf);
    }
    hints.add(hint);
  }

  private static void setFileLabel(Label label, String path) {
    label.setText(path != null ? path : "-");
    label.setTooltip(path != null ? new Tooltip(path) : null);
  }

  private static void setVRFileLabel(Label label, String missingKey, String path, boolean available, boolean active) {
    if (path == null) {
      setFileLabel(label, null);
      return;
    }
    String text = path;
    if (active) {
      text = Messages.get("pref.vr.file_active", path);
    }
    else if (!available) {
      text = Messages.get(missingKey, path);
    }
    label.setText(text);
    label.setTooltip(new Tooltip(text));
  }
}
