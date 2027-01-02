package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.utils.Updater;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.RestClient;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.ui.dropins.DropInManager;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ClientTheme;
import de.mephisto.vpin.ui.util.StudioFolderChooser;
import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.ui.util.SystemUtil;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.beans.value.WeakChangeListener;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.collections.FXCollections;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.*;

public class ClientSettingsPreferencesController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(ClientSettingsPreferencesController.class);

  @FXML
  private ComboBox<String> languageComboBox;

  @FXML
  private Label languageRestartHint;

  @FXML
  private ComboBox<ClientTheme> themeComboBox;

  @FXML
  private Label themeRestartHint;

  @FXML
  private Spinner<Integer> fontSizeSpinner;

  /** keeps the spinner in sync with Ctrl +/-; weak, the font size property outlives this page */
  private final ChangeListener<Number> fontSizeListener = (obs, oldSize, newSize) -> fontSizeSpinner.getValueFactory().setValue(newSize.intValue());

  @FXML
  private VBox emulatorList;

  @FXML
  private VBox dropIns;

  @FXML
  private TextField winNetworkShare;

  @FXML
  private Button winNetworkShareTestBtn;

  @FXML
  private Label winNetworkShareStatusLabel;

  @FXML
  private CheckBox uiShowVersion;

  @FXML
  private CheckBox autoEditCheckbox;

  @FXML
  private CheckBox dropInFolderCheckbox;

  @FXML
  private Button dropInFolderButton;

  @FXML
  private RadioButton radioDoNothing;
  @FXML
  private RadioButton radioMoveToFolder;
  @FXML
  private RadioButton radioDoMove;
  @FXML
  private RadioButton radioDoDelete;

  @FXML
  private TextField dropInMoveTargetTextField;
  @FXML
  private Button dropInMoveTargetButton;
  @FXML
  private CheckBox dropInMoveTargetCheckbox;
  @FXML
  private CheckBox dropInMoveTrashCheckbox;
  @FXML
  private CheckBox dropInConfirmDeletionCheckbox;

  @FXML
  private TextField dropInTextField;

  @FXML
  private CheckBox sectionAltColor;
  @FXML
  private CheckBox sectionAltSound;
  @FXML
  private CheckBox sectionBackglass;
  @FXML
  private CheckBox sectionDMD;
  @FXML
  private CheckBox sectionHighscore;
  @FXML
  private CheckBox sectionAssets;
  @FXML
  private CheckBox sectionPov;
  @FXML
  private CheckBox sectionPupPack;
  @FXML
  private CheckBox sectionPlaylists;
  @FXML
  private CheckBox sectionScriptDetails;
  @FXML
  private CheckBox sectionTableData;
  @FXML
  private CheckBox sectionVPinMAME;
  @FXML
  private CheckBox sectionVps;

  @FXML
  private CheckBox columnMusic;
  @FXML
  private CheckBox columnAltColor;
  @FXML
  private CheckBox columnAltSound;
  @FXML
  private CheckBox columnBackglass;
  @FXML
  private CheckBox columnDateAdded;
  @FXML
  private CheckBox columnDateModified;
  @FXML
  private CheckBox columnLauncher;
  @FXML
  private CheckBox columnComment;
  @FXML
  private CheckBox columnBackupDate;
  @FXML
  private CheckBox columnHighscore;
  @FXML
  private CheckBox columnEmulator;
  @FXML
  private CheckBox columnPinVol;
  @FXML
  private CheckBox columnIni;
  @FXML
  private CheckBox columnVbs;
  @FXML
  private CheckBox columnTutorials;
  @FXML
  private CheckBox columnPlaylists;
  @FXML
  private CheckBox columnRating;
  @FXML
  private CheckBox columnAchievements;
  @FXML
  private CheckBox columnPatchVersion;
  @FXML
  private CheckBox columnPov;
  @FXML
  private CheckBox columnRes;
  @FXML
  private CheckBox columnPupPack;
  @FXML
  private CheckBox columnRom;
  @FXML
  private CheckBox columnVersion;
  @FXML
  private CheckBox columnVpsStatus;
  @FXML
  private CheckBox uiHideCustomIcons;
  @FXML
  private CheckBox uiHideGreenMarker;

  @FXML
  private VBox networkSettings;

  public static Debouncer debouncer = new Debouncer();
  private String networkShareTestPath;
  private UISettings uiSettings;
  private final boolean supportsNetworkShare = OSUtil.isWindows() || OSUtil.isMac();

  @FXML
  private void onWinShareTest() {
    SystemUtil.publicUrl = winNetworkShare.getText();
    SystemUtil.openFolder(new File(networkShareTestPath));
  }

  @FXML
  private void onDialogReset() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.reset_all_dialogs"), Messages.get("dialog.all_dialog_sizes_and_positions_will_be"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      LocalUISettings.reset();
    }
  }

  @FXML
  private void onHideReset() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.reset_do_not_show_again_flags"), Messages.get("dialog.all_previously_hidden_dialogs_or_panels_will"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);

      uiSettings.setHideComponentWarning(false);
      uiSettings.setHideDofTesterWarning(false);
      uiSettings.setHideDofCustomEventsWarning(false);
      uiSettings.setHideDismissConfirmations(false);
      uiSettings.setHideVPXStartInfo(false);
      uiSettings.setHideAudioExtractionInfo(false);
      uiSettings.setHideRatingSyncInfo(false);
      uiSettings.setHideFrontendLaunchQuestion(false);
      uiSettings.setHideWheelIconGenerationConfirmation(false);
      uiSettings.setHideLoadingBlankVideoConfirmation(false);
      uiSettings.setAlwaysAddLoadingBlankVideo(false);

      client.getPreferenceService().setJsonPreference(uiSettings);
    }
  }

  @FXML
  private void onDropInFolderSelection() {
    StudioFolderChooser chooser = new StudioFolderChooser();
    chooser.setTitle(Messages.get("dialog.select_dropin_folder"));
    File targetFolder = chooser.showOpenDialog(stage);

    if (targetFolder != null && targetFolder.exists()) {
      LocalUISettings.saveProperty(LocalUISettings.DROP_IN_FOLDER, targetFolder.getAbsolutePath());
      dropInTextField.setText(LocalUISettings.getString(LocalUISettings.DROP_IN_FOLDER));
    }
  }

  @FXML
  private void onDropInMoveTargetFolderSelection() {
    StudioFolderChooser chooser = new StudioFolderChooser();
    chooser.setTitle(Messages.get("dialog.select_target_folder"));
    File targetFolder = chooser.showOpenDialog(stage);
    if (targetFolder != null && targetFolder.exists()) {
      dropInMoveTargetTextField.setText(targetFolder.getAbsolutePath());
    }
  }

  @FXML
  private void onFontSizeReset() {
    fontSizeSpinner.getValueFactory().setValue(LocalUISettings.DEFAULT_FONT_SIZE);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    columnPupPack.managedProperty().bindBidirectional(columnPupPack.visibleProperty());
    sectionPupPack.managedProperty().bindBidirectional(sectionPupPack.visibleProperty());
    sectionAssets.managedProperty().bindBidirectional(sectionAssets.visibleProperty());
    columnRating.managedProperty().bindBidirectional(columnRating.visibleProperty());
    networkSettings.managedProperty().bindBidirectional(networkSettings.visibleProperty());

    dropIns.managedProperty().bindBidirectional(dropIns.visibleProperty());

    dropInFolderCheckbox.setSelected(LocalUISettings.getBoolean(LocalUISettings.DROP_IN_FOLDER_ENABLED));
    dropInFolderCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      updateDropInFields();
      LocalUISettings.saveProperty(LocalUISettings.DROP_IN_FOLDER_ENABLED, t1.toString());
    });

    dropInTextField.setText(LocalUISettings.getString(LocalUISettings.DROP_IN_FOLDER));

    sectionPlaylists.managedProperty().bindBidirectional(sectionPlaylists.visibleProperty());
    columnPlaylists.managedProperty().bindBidirectional(columnPlaylists.visibleProperty());

    columnPupPack.setVisible(Features.PUPPACKS_ENABLED);
    sectionPupPack.setVisible(Features.PUPPACKS_ENABLED);

    sectionPlaylists.setVisible(Features.PLAYLIST_ENABLED);
    columnPlaylists.setVisible(Features.PLAYLIST_ENABLED);
    columnRating.setVisible(Features.RATINGS);

    sectionAssets.setVisible(Features.MEDIA_ENABLED);
    dropIns.setVisible(Features.DROP_IN_FOLDER);

    networkShareTestPath = client.getFrontendService().getFrontend().getInstallationDirectory();

    uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);

    // ---- Language chooser ----
    initLanguageChooser();
    initThemeChooser();

    // ---- Font size ----
    fontSizeSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(LocalUISettings.MIN_FONT_SIZE, LocalUISettings.MAX_FONT_SIZE, LocalUISettings.getFontSize()));
    fontSizeSpinner.valueProperty().addListener((obs, oldSize, newSize) -> WidgetFactory.setFontSize(newSize));
    WidgetFactory.fontSizeProperty().addListener(new WeakChangeListener<>(fontSizeListener));

    // dropin setup
    ToggleGroup toggleGroup = new ToggleGroup();
    radioDoNothing.setToggleGroup(toggleGroup);
    radioMoveToFolder.setToggleGroup(toggleGroup);
    radioDoMove.setToggleGroup(toggleGroup);
    radioDoDelete.setToggleGroup(toggleGroup);

    dropInMoveTargetCheckbox.setSelected(false);
    dropInMoveTrashCheckbox.setSelected(false);
    int postAction = uiSettings.getDropinPostAction();
    switch (postAction) {
      case UISettings.DROP_IN_POSTACTION_DONOTHING:
        radioDoNothing.setSelected(true);
        break;
      case UISettings.DROP_IN_POSTACTION_MOVETOFOLDER:
        radioMoveToFolder.setSelected(true);
        break;
      case UISettings.DROP_IN_POSTACTION_MOVETOTABLEFOLDER:
        // order is important
        dropInMoveTargetCheckbox.setSelected(true);
        radioMoveToFolder.setSelected(true);
        break;
      case UISettings.DROP_IN_POSTACTION_MOVETO:
        radioDoMove.setSelected(true);
        break;
      case UISettings.DROP_IN_POSTACTION_MOVETOTRASH:
        // order is important
        dropInMoveTrashCheckbox.setSelected(true);
        radioDoDelete.setSelected(true);
        break;
      case UISettings.DROP_IN_POSTACTION_DELETE:
        radioDoDelete.setSelected(true);
        break;
      default:
        break;
    }

    // disable fields depending toggle selection
    updateDropInFields();
    toggleGroup.selectedToggleProperty().addListener((obs, old, t) -> {
      updateDropInFields();

      if (t==radioDoNothing) {
        uiSettings.setDropinPostAction(UISettings.DROP_IN_POSTACTION_DONOTHING);
      }
      else if (t==radioMoveToFolder) {
        uiSettings.setDropinPostAction(dropInMoveTargetCheckbox.isSelected() ?
            UISettings.DROP_IN_POSTACTION_MOVETOTABLEFOLDER : UISettings.DROP_IN_POSTACTION_MOVETOFOLDER);
      }
      else if (t==radioDoMove) {
        uiSettings.setDropinPostAction(UISettings.DROP_IN_POSTACTION_MOVETO);
      }
      else if (t==radioDoDelete) {
        uiSettings.setDropinPostAction(dropInMoveTrashCheckbox.isSelected() ?
            UISettings.DROP_IN_POSTACTION_MOVETOTRASH : UISettings.DROP_IN_POSTACTION_DELETE);
      }
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    dropInMoveTargetCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setDropinPostAction(t1? UISettings.DROP_IN_POSTACTION_MOVETOTABLEFOLDER : UISettings.DROP_IN_POSTACTION_MOVETOFOLDER);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    dropInConfirmDeletionCheckbox.setSelected(uiSettings.isConfirmDropInMoveToTrash());
    dropInConfirmDeletionCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setConfirmDropInMoveToTrash(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    // a folder of this client, not shared with other clients
    File postTargetFolder = DropInManager.getPostTargetFolder(uiSettings);
    dropInMoveTargetTextField.setPromptText(Messages.get("dropins.drop_in_manager.no_target_folder"));
    dropInMoveTargetTextField.setText(postTargetFolder != null ? postTargetFolder.getPath() : "");
    dropInMoveTargetTextField.textProperty().addListener((observableValue, old, newFolder) ->
        LocalUISettings.saveProperty(LocalUISettings.DROP_IN_POST_TARGET_FOLDER, newFolder));

    dropInMoveTrashCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      updateDropInFields();
      uiSettings.setDropinPostAction(t1 ? UISettings.DROP_IN_POSTACTION_MOVETOTRASH : UISettings.DROP_IN_POSTACTION_DELETE);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    //-------

    uiShowVersion.setSelected(!uiSettings.isHideVersions());
    uiShowVersion.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setHideVersions(!t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    uiHideCustomIcons.setSelected(uiSettings.isHideCustomIcons());
    uiHideCustomIcons.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setHideCustomIcons(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    uiHideGreenMarker.setSelected(!uiSettings.isHideGreenMarker());
    uiHideGreenMarker.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setHideGreenMarker(!t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    autoEditCheckbox.setSelected(uiSettings.isAutoEditTableData());
    autoEditCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setAutoEditTableData(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    winNetworkShare.setText(uiSettings.getWinNetworkShare());
    winNetworkShare.setDisable(!supportsNetworkShare);
    winNetworkShareStatusLabel.setVisible(supportsNetworkShare && !StringUtils.isEmpty(winNetworkShare.getText()));
    winNetworkShare.textProperty().addListener(new ChangeListener<String>() {
      @Override
      public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue) {
        debouncer.debounce("winNetworkShare", () -> {
          uiSettings.setWinNetworkShare(newValue);

          boolean visible = supportsNetworkShare && !StringUtils.isEmpty(newValue);
          winNetworkShareStatusLabel.setVisible(visible);
          refreshNetworkStatusLabel(newValue);
          client.getPreferenceService().setJsonPreference(uiSettings);
        }, 300);
      }
    });
    winNetworkShareTestBtn.setDisable(!supportsNetworkShare);
    refreshNetworkStatusLabel(uiSettings.getWinNetworkShare());

    List<GameEmulatorRepresentation> gameEmulators = Studio.client.getEmulatorService().getValidatedGameEmulators();
    gameEmulators.sort(Comparator.comparing(GameEmulatorRepresentation::getName));

    for (GameEmulatorRepresentation gameEmulator : gameEmulators) {
      CheckBox checkBox = new CheckBox(gameEmulator.getName());
      checkBox.setUserData(gameEmulator);
      checkBox.setDisable(gameEmulator.isVpxEmulator());
      if (checkBox.isDisabled()) {
        checkBox.setTooltip(new Tooltip(Messages.get("dialog.emulators_with_backglasses_cannot_be_disabled")));
      }
      checkBox.setSelected(checkBox.isDisabled() || !uiSettings.getIgnoredEmulatorIds().contains(gameEmulator.getId()));
      checkBox.getStyleClass().add("sm-text");
      checkBox.selectedProperty().addListener(new ChangeListener<Boolean>() {
        @Override
        public void changed(ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
          if (newValue) {
            uiSettings.getIgnoredEmulatorIds().remove(Integer.valueOf(gameEmulator.getId()));
          }
          else {
            if (!uiSettings.getIgnoredEmulatorIds().contains(Integer.valueOf(gameEmulator.getId()))) {
              uiSettings.getIgnoredEmulatorIds().add(Integer.valueOf(gameEmulator.getId()));
            }
          }
          PreferencesController.markDirty(PreferenceType.serverSettings);

          //update the REST client immediately
          client.getGameService().setIgnoredEmulatorIds(uiSettings.getIgnoredEmulatorIds());
          client.getPreferenceService().setJsonPreference(uiSettings);
        }
      });

      emulatorList.getChildren().add(checkBox);
    }

    // --- Sections ----
    sectionAltColor.setSelected(uiSettings.isSectionAltColor());
    sectionAltColor.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionAltColor(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionAltSound.setSelected(uiSettings.isSectionAltSound());
    sectionAltSound.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionAltSound(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionBackglass.setSelected(uiSettings.isSectionBackglass());
    sectionBackglass.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionBackglass(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionDMD.setSelected(uiSettings.isSectionDMD());
    sectionDMD.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionDMD(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionHighscore.setSelected(uiSettings.isSectionHighscore());
    sectionHighscore.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionHighscore(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionAssets.setSelected(uiSettings.isSectionAssets());
    sectionAssets.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionAssets(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionPov.setSelected(uiSettings.isSectionPov());
    sectionPov.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionPov(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionPupPack.setSelected(uiSettings.isSectionPupPack());
    sectionPupPack.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionPupPack(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionPlaylists.setSelected(uiSettings.isSectionPlaylists());
    sectionPlaylists.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionPlaylists(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionScriptDetails.setSelected(uiSettings.isSectionScriptDetails());
    sectionScriptDetails.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionScriptDetails(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionTableData.setSelected(uiSettings.isSectionTableData());
    sectionTableData.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionTableData(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionVps.setSelected(uiSettings.isSectionVps());
    sectionVps.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionVps(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    sectionVPinMAME.setSelected(uiSettings.isSectionVPinMAME());
    sectionVPinMAME.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setSectionVPinMAME(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });


    // --- Columns ----
    columnAltColor.setSelected(uiSettings.isColumnAltColor());
    columnAltColor.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnAltColor(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnMusic.setSelected(uiSettings.isColumnMusic());
    columnMusic.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnMusic(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnAltSound.setSelected(uiSettings.isColumnAltSound());
    columnAltSound.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnAltSound(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnBackglass.setSelected(uiSettings.isColumnBackglass());
    columnBackglass.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnBackglass(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnDateAdded.setSelected(uiSettings.isColumnDateAdded());
    columnDateAdded.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnDateAdded(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnLauncher.setSelected(uiSettings.isColumnLauncher());
    columnLauncher.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnLauncher(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnComment.setSelected(uiSettings.isColumnComment());
    columnComment.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnComment(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnBackupDate.setSelected(uiSettings.isColumnBackupDate());
    columnBackupDate.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnBackupDate(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnDateModified.setSelected(uiSettings.isColumnDateModified());
    columnDateModified.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnDateModified(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnHighscore.setSelected(uiSettings.isColumnHighscore());
    columnHighscore.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnHighscore(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnEmulator.setSelected(uiSettings.isColumnEmulator());
    columnEmulator.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnEmulator(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnIni.setSelected(uiSettings.isColumnIni());
    columnIni.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnIni(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnVbs.setSelected(uiSettings.isColumnVbs());
    columnVbs.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnVbs(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnTutorials.setSelected(uiSettings.isColumnTutorial());
    columnTutorials.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnTutorial(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnPlaylists.setSelected(uiSettings.isColumnPlaylists());
    columnPlaylists.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnPlaylists(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnPatchVersion.setSelected(uiSettings.isColumnPatchVersion());
    columnPatchVersion.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnPatchVersion(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnPov.setSelected(uiSettings.isColumnPov());
    columnPov.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnPov(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnPinVol.setSelected(uiSettings.isColumnPinVol());
    columnPinVol.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnPinVol(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnAchievements.setSelected(uiSettings.isColumnAchievements());
    columnAchievements.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnAchievements(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnRating.setSelected(uiSettings.isColumnRating());
    columnRating.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnRating(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnRes.setSelected(uiSettings.isColumnRes());
    columnRes.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnRes(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnPupPack.setSelected(uiSettings.isColumnPupPack());
    columnPupPack.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnPupPack(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnRom.setSelected(uiSettings.isColumnRom());
    columnRom.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnRom(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnVersion.setSelected(uiSettings.isColumnVersion());
    columnVersion.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnVersion(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

    columnVpsStatus.setSelected(uiSettings.isColumnVpsStatus());
    columnVpsStatus.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      uiSettings.setColumnVpsStatus(t1);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);
    });

  }

  // -----------------------------------------------------------------------
  // Language chooser
  // -----------------------------------------------------------------------

  /**
   * Populates the language {@link ComboBox} and wires its change listener.
   * The selected value is persisted in the server-side UI settings and triggers an
   * informational restart hint label.
   */
  private void initLanguageChooser() {
    // Language tags to display names shown in the combo-box, in display order
    LinkedHashMap<String, String> languagesByTag = new LinkedHashMap<>();
    languagesByTag.put("en", Messages.get("pref.client.language.english"));
    languagesByTag.put("pt", Messages.get("pref.client.language.portuguese"));
    languagesByTag.put("es", Messages.get("pref.client.language.spanish"));
    languagesByTag.put("de", Messages.get("pref.client.language.german"));
    languagesByTag.put("fr", Messages.get("pref.client.language.french"));
    languagesByTag.put("it", Messages.get("pref.client.language.italian"));

    languageComboBox.setItems(FXCollections.observableArrayList(languagesByTag.values()));

    // Restore current selection from stored preference
    String storedLang = uiSettings.getLanguage();
    String selectedDisplayName = languagesByTag.getOrDefault(storedLang == null ? null : storedLang.toLowerCase(), languagesByTag.get("en"));
    languageComboBox.getSelectionModel().select(selectedDisplayName);

    // Keep the hint hidden initially; show it only after the user makes a change
    languageRestartHint.setManaged(false);
    languageRestartHint.setVisible(false);

    languageComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
      if (newVal == null || newVal.equals(oldVal)) {
        return;
      }
      String langTag = languagesByTag.entrySet().stream()
          .filter(entry -> entry.getValue().equals(newVal))
          .map(Map.Entry::getKey)
          .findFirst()
          .orElse("en");
      uiSettings.setLanguage(langTag);
      PreferencesController.markDirty(PreferenceType.uiSettings);
      client.getPreferenceService().setJsonPreference(uiSettings);

      // Update the REST-client header immediately so future calls already use
      // the new locale (full effect requires restart for FX labels)
      Messages.setLanguage(langTag);
      RestClient.setLocale(Messages.getLocale());

      // Show restart hint
      languageRestartHint.setManaged(true);
      languageRestartHint.setVisible(true);

      // Ask the user whether to restart now to apply the new language
      Optional<ButtonType> result = WidgetFactory.showConfirmation(
          de.mephisto.vpin.ui.Studio.stage,
          Messages.get("pref.client.language.restart_confirm"),
          Messages.get("pref.client.language.restart_message")
      );
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        Updater.restartClient(de.mephisto.vpin.ui.Studio::releaseInstanceLock);
      }
    });
  }

  // -----------------------------------------------------------------------
  // Theme chooser
  // -----------------------------------------------------------------------

  /**
   * Populates the theme {@link ComboBox}. The theme is a local setting of this client, applied after a restart.
   */
  private void initThemeChooser() {
    themeComboBox.setItems(FXCollections.observableArrayList(ClientTheme.values()));
    themeComboBox.setConverter(new StringConverter<>() {
      @Override
      public String toString(ClientTheme theme) {
        return theme == null ? "" : Messages.get(theme.getMessageKey());
      }

      @Override
      public ClientTheme fromString(String string) {
        return null;
      }
    });
    // the stored theme, which differs from the theme in use (ThemeColors.THEME) until the restart
    themeComboBox.getSelectionModel().select(ClientTheme.current());
    boolean pending = ClientTheme.current() != ThemeColors.THEME;
    themeRestartHint.setManaged(pending);
    themeRestartHint.setVisible(pending);

    themeComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
      if (newVal == null || newVal.equals(oldVal)) {
        return;
      }
      LocalUISettings.saveProperty(LocalUISettings.THEME, newVal.getId());
      boolean changed = newVal != ThemeColors.THEME;
      themeRestartHint.setManaged(changed);
      themeRestartHint.setVisible(changed);
      if (!changed) {
        return;
      }

      Optional<ButtonType> result = WidgetFactory.showConfirmation(
          de.mephisto.vpin.ui.Studio.stage,
          Messages.get("pref.client.theme.restart_confirm"),
          Messages.get("pref.client.theme.restart_message")
      );
      if (result.isPresent() && result.get().equals(ButtonType.OK)) {
        Updater.restartClient(de.mephisto.vpin.ui.Studio::releaseInstanceLock);
      }
    });
  }

  /**
   * The options of an action are only enabled if the action is selected, changing them saves the action.
   */
  private void updateDropInFields() {
    boolean enabled = dropInFolderCheckbox.isSelected();
    dropInTextField.setDisable(!enabled);
    dropInFolderButton.setDisable(!enabled);
    radioDoNothing.setDisable(!enabled);
    radioMoveToFolder.setDisable(!enabled);
    radioDoMove.setDisable(!enabled);
    radioDoDelete.setDisable(!enabled);

    boolean move = enabled && radioMoveToFolder.isSelected();
    dropInMoveTargetTextField.setDisable(!move);
    dropInMoveTargetButton.setDisable(!move);
    dropInMoveTargetCheckbox.setDisable(!move);

    boolean delete = enabled && radioDoDelete.isSelected();
    dropInMoveTrashCheckbox.setDisable(!delete);
    // a permanent deletion is always confirmed
    dropInConfirmDeletionCheckbox.setDisable(!delete || !dropInMoveTrashCheckbox.isSelected());
  }

  private void refreshNetworkStatusLabel(String newValue) {
    winNetworkShareTestBtn.setDisable(true);
    Platform.runLater(() -> {
      String path = SystemUtil.resolveNetworkPath(newValue, networkShareTestPath);
      if (StringUtils.isEmpty(newValue) || !supportsNetworkShare) {
        winNetworkShareStatusLabel.setVisible(false);
        return;
      }

      String startsWith = OSUtil.isWindows() ? "\\\\" : OSUtil.isMac() ? "smb://" : null;
      if (startsWith == null) {
        winNetworkShareStatusLabel.setText(Messages.get("pref.client.network.not_supported"));
      }
      else if (!newValue.startsWith(startsWith)) {
        winNetworkShareStatusLabel.setText(Messages.get("pref.client.network.must_begin_with", startsWith));
      }
      else if (path == null) {
        winNetworkShareStatusLabel.setText(Messages.get("pref.client.network.no_matching_path", networkShareTestPath));
      }
      else {
        winNetworkShareStatusLabel.setText(Messages.get("pref.client.network.test_folder", path));
        winNetworkShareTestBtn.setDisable(false);
      }
    });
  }
}
