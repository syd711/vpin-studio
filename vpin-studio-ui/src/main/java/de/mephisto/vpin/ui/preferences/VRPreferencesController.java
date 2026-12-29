package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.vr.VRFilesInfo;
import de.mephisto.vpin.restclient.vr.VRProfile;
import de.mephisto.vpin.restclient.textedit.TextEditorFile;
import de.mephisto.vpin.restclient.textedit.TextEditorFileTypes;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.ToolbarController;
import de.mephisto.vpin.ui.events.EventManager;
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
import javafx.util.StringConverter;
import org.apache.commons.lang3.StringUtils;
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
  private Button useDmdBtn;

  @FXML
  private Button useVpxBtn;

  @FXML
  private ComboBox<VRProfile> profileCombo;

  @FXML
  private Button profileRenameBtn;

  @FXML
  private Button profileDeleteBtn;

  /**
   * True while the combo box is updated, no profile is activated then.
   */
  private boolean refreshingProfiles;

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

  @FXML
  private void onUseCurrentDmdDeviceIni() {
    useCurrentFile(false, vrFiles != null && vrFiles.isDmdDeviceIniVrAvailable(), "DMDDevice.ini");
  }

  @FXML
  private void onUseCurrentVPinballXIni() {
    useCurrentFile(true, vrFiles != null && vrFiles.isvPinballXIniVrAvailable(), "VPinballX.ini");
  }

  private void useCurrentFile(boolean vpxIni, boolean replace, String fileName) {
    GameEmulatorRepresentation emulator = emulatorCombo.getValue();
    if (emulator == null) {
      return;
    }
    if (replace) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("pref.vr.use_current_confirm", fileName, getProfileName(profileCombo.getValue())));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return;
      }
    }
    try {
      client.getVRService().useCurrentFile(emulator.getId(), vpxIni);
    }
    catch (Exception e) {
      LOG.error("Failed to use the current {} for VR: {}", fileName, e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
    }
    refreshFiles(emulator);
  }

  //-------------------- Profiles -------------------------------------------------------------------------------------

  @FXML
  private void onProfileCreate() {
    String name = WidgetFactory.showInputDialog(Studio.stage, Messages.get("pref.vr.profile_new_title"), Messages.get("pref.vr.profile_name"),
        Messages.get("pref.vr.profile_new_description", getProfileName(profileCombo.getValue())), null, "");
    if (!StringUtils.isBlank(name)) {
      changeProfiles(() -> client.getVRService().createProfile(name));
    }
  }

  @FXML
  private void onProfileRename() {
    VRProfile profile = profileCombo.getValue();
    String name = WidgetFactory.showInputDialog(Studio.stage, Messages.get("pref.vr.profile_rename_title"), Messages.get("pref.vr.profile_name"), null, null, profile.getName());
    if (!StringUtils.isBlank(name) && !name.trim().equals(profile.getName())) {
      changeProfiles(() -> client.getVRService().renameProfile(profile.getId(), name));
    }
  }

  @FXML
  private void onProfileDelete() {
    VRProfile profile = profileCombo.getValue();
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("pref.vr.profile_delete_confirm", profile.getName()), Messages.get("pref.vr.profile_delete_hint"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      changeProfiles(() -> client.getVRService().deleteProfile(profile.getId()));
    }
  }

  private void changeProfiles(Runnable change) {
    try {
      change.run();
    }
    catch (Exception e) {
      LOG.error("Failed to change the VR profiles: {}", e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
    }
    refreshProfiles();
    refreshFiles(emulatorCombo.getValue());
    ToolbarController.INSTANCE.preferencesChanged(PreferenceNames.VR_SETTINGS, null);
    //the VR .ini files of the tables depend on the profile
    EventManager.getInstance().notifyTablesChanged();
  }

  private void refreshProfiles() {
    client.getPreferenceService().clearCache(PreferenceNames.VR_SETTINGS);
    VRSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
    List<VRProfile> profiles = new ArrayList<>(List.of(new VRProfile(VRProfile.DEFAULT_ID, null)));
    profiles.addAll(settings.getProfiles());

    refreshingProfiles = true;
    try {
      profileCombo.setItems(FXCollections.observableList(profiles));
      profileCombo.setValue(profiles.stream().filter(p -> p.getId().equals(settings.getActiveProfileId())).findFirst().orElse(profiles.getFirst()));
    }
    finally {
      refreshingProfiles = false;
    }
    boolean defaultProfile = VRProfile.DEFAULT_ID.equals(profileCombo.getValue().getId());
    profileRenameBtn.setDisable(defaultProfile);
    profileDeleteBtn.setDisable(defaultProfile);
  }

  private static String getProfileName(VRProfile profile) {
    return profile != null && profile.getName() != null ? profile.getName() : Messages.get("pref.vr.profile_default");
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

    profileCombo.setConverter(new StringConverter<>() {
      @Override
      public String toString(VRProfile profile) {
        return getProfileName(profile);
      }

      @Override
      public VRProfile fromString(String string) {
        return null;
      }
    });
    refreshProfiles();
    profileCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (!refreshingProfiles && newValue != null) {
        //not inside of the selection event, the items are set again
        Platform.runLater(() -> changeProfiles(() -> client.getVRService().activateProfile(newValue.getId())));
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
    useDmdBtn.setDisable(vrFiles == null || vrFiles.getDmdDeviceIniFile() == null);
    useVpxBtn.setDisable(vrFiles == null || vrFiles.getvPinballXIniFile() == null);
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
