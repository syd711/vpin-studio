package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.utils.localsettings.LocalUISettings;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.DeleteDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.DeleteOption;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.TableDeleteProgressModel;
import de.mephisto.vpin.ui.tables.TableOverviewController;
import de.mephisto.vpin.ui.util.ProgressDialog;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;

/**
 * Deletes the selected tables. Only the parts that the emulators of the selection have are offered (see
 * {@link DeleteOption}), parts shared with another table through the ROM are locked.
 */
public class TableDeleteController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final int MAX_LISTED_TABLES = 3;

  @FXML
  private Label titleLabel;
  @FXML
  private Label subtitleLabel;
  @FXML
  private HBox emulatorPills;

  @FXML
  private Button deleteBtn;
  @FXML
  private CheckBox confirmationCheckbox;
  @FXML
  private Label summaryLabel;

  @FXML
  private CheckBox frontendCheckbox;
  @FXML
  private CheckBox keepAssetsCheckbox;

  @FXML
  private CheckBox deleteAllFilesCheckbox;
  @FXML
  private CheckBox deleteAllMediaCheckbox;
  @FXML
  private CheckBox deleteAllSettingsCheckbox;

  @FXML
  private CheckBox vpxFileCheckbox;
  @FXML
  private CheckBox directb2sCheckbox;
  @FXML
  private CheckBox povCheckbox;
  @FXML
  private CheckBox iniCheckbox;
  @FXML
  private CheckBox resCheckbox;
  @FXML
  private CheckBox vbsCheckbox;
  @FXML
  private CheckBox romCheckbox;
  @FXML
  private VBox romBox;
  @FXML
  private Label romHint;

  @FXML
  private CheckBox pupPackCheckbox;
  @FXML
  private CheckBox dmdCheckbox;
  @FXML
  private CheckBox altSoundCheckbox;
  @FXML
  private CheckBox altColorCheckbox;
  @FXML
  private CheckBox musicCheckbox;
  @FXML
  private VBox musicBox;

  @FXML
  private CheckBox highscoreCheckbox;
  @FXML
  private VBox highscoreBox;
  @FXML
  private CheckBox pinVolCheckbox;
  @FXML
  private CheckBox bamCfgCheckbox;
  @FXML
  private CheckBox aliasCheckbox;
  @FXML
  private CheckBox mameConfigCheckbox;
  @FXML
  private CheckBox dmdDeviceIniCheckbox;
  @FXML
  private CheckBox b2sTableSettingsCheckbox;

  @FXML
  private Pane validationContainer;
  @FXML
  private Label validationTitle;
  @FXML
  private Label validationDescription;

  @FXML
  private VBox frontendSelectionField;
  @FXML
  private HBox groupsRow;
  @FXML
  private VBox filesColumn;
  @FXML
  private VBox mediaColumn;
  @FXML
  private VBox settingsColumn;
  @FXML
  private HBox frontendOnlyHint;
  @FXML
  private Label frontendOnlyLabel;

  /**
   * One check box of the dialog. The container is the node that is hidden when no selected table has that part.
   */
  private record Option(DeleteOption option, CheckBox checkBox, Node container) {
  }

  private final List<Option> options = new ArrayList<>();
  private final List<Option> fileOptions = new ArrayList<>();
  private final List<Option> mediaOptions = new ArrayList<>();
  private final List<Option> settingsOptions = new ArrayList<>();
  private Option frontendOption;

  private DeleteDescriptor savedSettings;
  private List<GameRepresentation> games = List.of();
  private TableOverviewController tableOverviewController;

  /**
   * In the shared VPinMAME folder, the ROM may be used by tables that are unknown to the Studio (e.g. via an alias),
   * so it is only deleted when it is selected explicitly.
   */
  private boolean romInSelectAll;
  private boolean updating;

  @FXML
  private void onDeleteClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();

    DeleteDescriptor descriptor = new DeleteDescriptor();
    for (Option option : options) {
      option.option().setSelected(descriptor, isChecked(option));
    }
    if (Features.IS_STANDALONE) {
      //without frontend, the table is only listed as long as its file exists
      descriptor.setDeleteFromFrontend(descriptor.isDeleteTable());
    }
    descriptor.setKeepAssets(keepAssetsCheckbox.isSelected());
    List<Integer> ids = games.stream().map(GameRepresentation::getId).collect(Collectors.toList());
    descriptor.setGameIds(ids);
    descriptor.setSelectionIds(new ArrayList<>(ids));

    LocalUISettings.saveJsonProperty(this.getClass().getSimpleName(), toSettings());

    List<GameRepresentation> selection = new ArrayList<>(games);
    Platform.runLater(() -> {
      ProgressDialog.createProgressDialog(new TableDeleteProgressModel(tableOverviewController, descriptor, selection));
      for (GameRepresentation game : selection) {
        EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
      }
    });

    stage.close();
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onSelectAll() {
    setAll(true);
    keepAssetsCheckbox.setSelected(false);
  }

  @FXML
  private void onSelectNone() {
    updating = true;
    options.stream().filter(this::isAvailable).forEach(o -> o.checkBox().setSelected(false));
    updating = false;
    refreshState();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    frontendOption = add(options, DeleteOption.FRONTEND, frontendCheckbox, frontendSelectionField);

    add(fileOptions, DeleteOption.GAME_FILE, vpxFileCheckbox, vpxFileCheckbox);
    add(fileOptions, DeleteOption.DIRECTB2S, directb2sCheckbox, directb2sCheckbox);
    add(fileOptions, DeleteOption.POV, povCheckbox, povCheckbox);
    add(fileOptions, DeleteOption.INI, iniCheckbox, iniCheckbox);
    add(fileOptions, DeleteOption.RES, resCheckbox, resCheckbox);
    add(fileOptions, DeleteOption.VBS, vbsCheckbox, vbsCheckbox);
    add(fileOptions, DeleteOption.ROM, romCheckbox, romBox);

    add(mediaOptions, DeleteOption.PUP_PACK, pupPackCheckbox, pupPackCheckbox);
    add(mediaOptions, DeleteOption.DMD, dmdCheckbox, dmdCheckbox);
    add(mediaOptions, DeleteOption.ALT_SOUND, altSoundCheckbox, altSoundCheckbox);
    add(mediaOptions, DeleteOption.ALT_COLOR, altColorCheckbox, altColorCheckbox);
    add(mediaOptions, DeleteOption.MUSIC, musicCheckbox, musicBox);

    add(settingsOptions, DeleteOption.HIGHSCORES, highscoreCheckbox, highscoreBox);
    add(settingsOptions, DeleteOption.PINVOL, pinVolCheckbox, pinVolCheckbox);
    add(settingsOptions, DeleteOption.BAM_CFG, bamCfgCheckbox, bamCfgCheckbox);
    add(settingsOptions, DeleteOption.ALIAS, aliasCheckbox, aliasCheckbox);
    add(settingsOptions, DeleteOption.MAME_CFG, mameConfigCheckbox, mameConfigCheckbox);
    add(settingsOptions, DeleteOption.DMD_DEVICE_INI, dmdDeviceIniCheckbox, dmdDeviceIniCheckbox);
    add(settingsOptions, DeleteOption.B2S_TABLE_SETTINGS, b2sTableSettingsCheckbox, b2sTableSettingsCheckbox);

    for (Node node : List.of(validationContainer, validationTitle, validationDescription, groupsRow, filesColumn, mediaColumn,
        settingsColumn, frontendOnlyHint, romHint)) {
      node.managedProperty().bind(node.visibleProperty());
    }
    for (Option option : options) {
      option.container().managedProperty().bind(option.container().visibleProperty());
    }

    savedSettings = LocalUISettings.getJsonProperty(this.getClass().getSimpleName(), DeleteDescriptor.class, new DeleteDescriptor());
    for (Option option : options) {
      option.checkBox().setSelected(option.option().isSelected(savedSettings));
      option.checkBox().selectedProperty().addListener((obs, o, n) -> {
        if (!updating) {
          refreshState();
        }
      });
    }
    keepAssetsCheckbox.setSelected(savedSettings.isKeepAssets());

    bindGroup(deleteAllFilesCheckbox, fileOptions);
    bindGroup(deleteAllMediaCheckbox, mediaOptions);
    bindGroup(deleteAllSettingsCheckbox, settingsOptions);

    confirmationCheckbox.selectedProperty().addListener((obs, o, n) -> refreshState());
  }

  private Option add(List<Option> group, DeleteOption deleteOption, CheckBox checkBox, Node container) {
    Option option = new Option(deleteOption, checkBox, container);
    if (group != options) {
      group.add(option);
    }
    options.add(option);
    return option;
  }

  @Override
  public void onDialogCancel() {

  }

  public void setGames(TableOverviewController tableOverviewController, List<GameRepresentation> selectedGames, List<GameRepresentation> allGames) {
    this.tableOverviewController = tableOverviewController;
    this.games = selectedGames;

    Map<Integer, GameEmulatorRepresentation> emulators = new HashMap<>();
    for (GameRepresentation game : selectedGames) {
      emulators.computeIfAbsent(game.getEmulatorId(), id -> client.getEmulatorService().getGameEmulator(id));
    }

    refreshHeader(selectedGames, emulators);
    refreshSupportedOptions(selectedGames, emulators);
    refreshVariantsCheck(selectedGames, allGames, emulators);
    refreshArchivesCheck(selectedGames, emulators);
    refreshState();
  }

  //-------------------------------------- header

  private void refreshHeader(List<GameRepresentation> selectedGames, Map<Integer, GameEmulatorRepresentation> emulators) {
    if (selectedGames.size() == 1) {
      GameRepresentation game = selectedGames.getFirst();
      titleLabel.setText(Messages.get("tables.table_delete.delete_table", game.getGameDisplayName()));
      subtitleLabel.setText(StringUtils.defaultString(game.getGameFileName()));
      deleteBtn.setText(Messages.get("common.delete"));
    }
    else {
      titleLabel.setText(Messages.get("tables.table_delete.delete_tables", selectedGames.size()));
      List<String> names = selectedGames.stream().map(GameRepresentation::getGameDisplayName).limit(MAX_LISTED_TABLES).toList();
      String listed = String.join(", ", names);
      if (selectedGames.size() > MAX_LISTED_TABLES) {
        listed = Messages.get("tables.table_delete.and_more", listed, selectedGames.size() - MAX_LISTED_TABLES);
      }
      subtitleLabel.setText(listed);
      deleteBtn.setText(Messages.get("tables.table_delete.delete_n_tables", selectedGames.size()));
    }

    emulatorPills.getChildren().clear();
    for (GameEmulatorRepresentation emulator : new LinkedHashSet<>(emulators.values())) {
      if (emulator != null) {
        Label pill = new Label(emulator.getName());
        pill.getStyleClass().addAll("sm-pill", "sm-pill-unknown");
        emulatorPills.getChildren().add(pill);
      }
    }
  }

  //-------------------------------------- emulators

  /**
   * Shows the options that at least one emulator of the selection has. Zen, Zaccaria, Pinball Arcade and "other"
   * tables have no files of their own, only their frontend entry remains.
   */
  private void refreshSupportedOptions(List<GameRepresentation> selectedGames, Map<Integer, GameEmulatorRepresentation> emulators) {
    Set<EmulatorType> types = new LinkedHashSet<>();
    Set<String> frontendOnlyEmulators = new LinkedHashSet<>();
    for (GameEmulatorRepresentation emulator : emulators.values()) {
      EmulatorType type = emulator != null ? emulator.getType() : null;
      types.add(type);
      boolean hasFiles = options.stream().anyMatch(o -> o.option() != DeleteOption.FRONTEND && o.option().isSupported(type));
      if (!hasFiles) {
        frontendOnlyEmulators.add(emulator != null ? emulator.getName() : "?");
      }
    }

    for (Option option : options) {
      boolean supported = types.stream().anyMatch(t -> option.option().isSupported(t));
      if (option.option() == DeleteOption.PUP_PACK) {
        supported &= Features.PUPPACKS_ENABLED;
      }
      if (option.option() == DeleteOption.FRONTEND) {
        supported &= !Features.IS_STANDALONE;
      }
      option.container().setVisible(supported);
    }

    filesColumn.setVisible(fileOptions.stream().anyMatch(o -> o.container().isVisible()));
    mediaColumn.setVisible(mediaOptions.stream().anyMatch(o -> o.container().isVisible()));
    settingsColumn.setVisible(settingsOptions.stream().anyMatch(o -> o.container().isVisible()));
    groupsRow.setVisible(filesColumn.isVisible() || mediaColumn.isVisible() || settingsColumn.isVisible());

    frontendOnlyHint.setVisible(!frontendOnlyEmulators.isEmpty());
    frontendOnlyLabel.setText(Messages.get("tables.table_delete.frontend_only", String.join(", ", frontendOnlyEmulators)));

    //the ROM is part of "select all" only if it is located in the table folder of every selected table
    romInSelectAll = selectedGames.stream()
        .map(g -> emulators.get(g.getEmulatorId()))
        .filter(e -> e != null && e.isVpxEmulator())
        .allMatch(GameEmulatorRepresentation::isPerTableFileStructure);
    romHint.setVisible(!romInSelectAll);
  }

  //-------------------------------------- validation

  private void refreshArchivesCheck(List<GameRepresentation> selectedGames, Map<Integer, GameEmulatorRepresentation> emulators) {
    validationDescription.setVisible(false);
    if (!Features.BACKUPS_ENABLED) {
      return;
    }
    for (GameRepresentation selectedGame : selectedGames) {
      GameEmulatorRepresentation emulator = emulators.get(selectedGame.getEmulatorId());
      if (emulator != null && emulator.isVpxEmulator() && client.getBackupService().getBackupsForGame(selectedGame.getId()).isEmpty()) {
        validationDescription.setVisible(true);
        break;
      }
    }
    validationContainer.setVisible(validationTitle.isVisible() || validationDescription.isVisible());
  }

  /**
   * The ROM files of a VPX table are shared with the tables that use the same ROM, so they are locked if there is such
   * a table that is not deleted. With the per table file structure, ROM, NVRAM, config, music and so on are located in
   * the folder of the table and only shared with the tables of that folder. PUP packs, the DMDDevice.ini and the
   * B2STableSettings.xml stay shared. The server applies the same rule for every table.
   */
  private void refreshVariantsCheck(List<GameRepresentation> selectedGames, List<GameRepresentation> allGames, Map<Integer, GameEmulatorRepresentation> emulators) {
    Set<Integer> selectedIds = selectedGames.stream().map(GameRepresentation::getId).collect(Collectors.toSet());
    Map<Integer, Boolean> vpxEmulators = new HashMap<>();

    boolean romShared = false;
    boolean folderShared = false;
    for (GameRepresentation selectedGame : selectedGames) {
      GameEmulatorRepresentation emulator = emulators.get(selectedGame.getEmulatorId());
      String rom = selectedGame.getRom();
      if (emulator == null || !emulator.isVpxEmulator() || StringUtils.isEmpty(rom)) {
        continue;
      }

      boolean variantExists = false;
      boolean folderVariantExists = false;
      for (GameRepresentation other : allGames) {
        if (selectedIds.contains(other.getId()) || !rom.equalsIgnoreCase(other.getRom())) {
          continue;
        }
        boolean otherIsVpx = vpxEmulators.computeIfAbsent(other.getEmulatorId(), id -> {
          GameEmulatorRepresentation e = emulators.containsKey(id) ? emulators.get(id) : client.getEmulatorService().getGameEmulator(id);
          return e != null && e.isVpxEmulator();
        });
        if (otherIsVpx) {
          variantExists = true;
          folderVariantExists |= isSameFolder(selectedGame, other);
        }
      }

      romShared |= variantExists;
      folderShared |= emulator.isPerTableFileStructure() ? folderVariantExists : variantExists;
    }

    validationTitle.setVisible(romShared);
    validationContainer.setVisible(romShared);

    for (Option option : options) {
      boolean locked = switch (option.option().getSharing()) {
        case ROM -> romShared;
        case ROM_FOLDER -> folderShared;
        case TABLE -> false;
      };
      if (locked) {
        lock(option.checkBox());
      }
    }
  }

  private static boolean isSameFolder(GameRepresentation game, GameRepresentation other) {
    return game.getGameFilePath() != null && other.getGameFilePath() != null
        && folderOf(game.getGameFilePath()).equalsIgnoreCase(folderOf(other.getGameFilePath()));
  }

  private static String folderOf(String gameFilePath) {
    return StringUtils.substringBeforeLast(gameFilePath.replace('\\', '/'), "/");
  }

  private void lock(CheckBox checkBox) {
    updating = true;
    checkBox.setSelected(false);
    updating = false;
    checkBox.setDisable(true);
    FontIcon lockIcon = new FontIcon("mdi2l-lock-outline");
    lockIcon.setIconSize(14);
    lockIcon.getStyleClass().add("c-icon-subtle");
    checkBox.setGraphic(lockIcon);
    checkBox.setContentDisplay(ContentDisplay.RIGHT);
  }

  //-------------------------------------- selection

  private void bindGroup(CheckBox groupCheckbox, List<Option> group) {
    groupCheckbox.selectedProperty().addListener((obs, o, selected) -> {
      if (updating) {
        return;
      }
      updating = true;
      group.stream().filter(this::isInSelectAll).forEach(option -> option.checkBox().setSelected(selected));
      updating = false;
      refreshState();
    });
  }

  private void setAll(boolean selected) {
    updating = true;
    options.stream().filter(this::isInSelectAll).forEach(o -> o.checkBox().setSelected(selected));
    updating = false;
    refreshState();
  }

  private boolean isAvailable(Option option) {
    return option.container().isVisible() && !option.checkBox().isDisabled();
  }

  private boolean isInSelectAll(Option option) {
    return isAvailable(option) && (romInSelectAll || option.option() != DeleteOption.ROM);
  }

  private boolean isChecked(Option option) {
    return isAvailable(option) && option.checkBox().isSelected();
  }

  private void refreshState() {
    updating = true;
    refreshGroup(deleteAllFilesCheckbox, fileOptions);
    refreshGroup(deleteAllMediaCheckbox, mediaOptions);
    refreshGroup(deleteAllSettingsCheckbox, settingsOptions);
    updating = false;

    keepAssetsCheckbox.setDisable(!isChecked(frontendOption));

    long available = options.stream().filter(this::isAvailable).count();
    long checked = options.stream().filter(this::isChecked).count();
    summaryLabel.setText(checked == 0 ? Messages.get("tables.table_delete.summary_none")
        : Messages.get("tables.table_delete.summary_count", checked, available));
    deleteBtn.setDisable(checked == 0 || !confirmationCheckbox.isSelected());
  }

  private void refreshGroup(CheckBox groupCheckbox, List<Option> group) {
    List<Option> members = group.stream().filter(this::isInSelectAll).toList();
    long checked = members.stream().filter(o -> o.checkBox().isSelected()).count();
    groupCheckbox.setDisable(members.isEmpty());
    groupCheckbox.setSelected(!members.isEmpty() && checked == members.size());
    groupCheckbox.setIndeterminate(checked > 0 && checked < members.size());
  }

  /**
   * The selection is remembered for the next deletion. Options that were not offered this time keep their value,
   * e.g. deleting a Pinball FX table does not clear the remembered VPX choices.
   */
  private DeleteDescriptor toSettings() {
    DeleteDescriptor settings = new DeleteDescriptor();
    for (Option option : options) {
      boolean value = isAvailable(option) ? option.checkBox().isSelected() : option.option().isSelected(savedSettings);
      option.option().setSelected(settings, value);
    }
    settings.setKeepAssets(keepAssetsCheckbox.isSelected());
    return settings;
  }
}
