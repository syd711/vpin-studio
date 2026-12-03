package de.mephisto.vpin.ui.tables.panels;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.pinvol.PinVolPreferences;
import de.mephisto.vpin.restclient.pinvol.PinVolTableEntry;
import de.mephisto.vpin.restclient.pinvol.PinVolUpdate;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.util.FrontendUtil.addIntegerValidation;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class PinVolSettingsController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
    private VBox root;

    @FXML
    private VBox systemVolumeRoot;

    @FXML
    private VBox tableSettingsBox;

    @FXML
    private Label tableLabel;

    @FXML
    private Label systemVolumeLabel;

    @FXML
    private Button saveBtn;

    @FXML
    private Spinner<Integer> systemVolPrimarySpinner;
    @FXML
    private Spinner<Integer> systemVolSecondarySpinner;
    @FXML
    private Spinner<Integer> systemVolBassSpinner;
    @FXML
    private Spinner<Integer> systemVolRearSpinner;
    @FXML
    private Spinner<Integer> systemVolFrontSpinner;

    @FXML
    private Spinner<Integer> tableVolPrimarySpinner;
    @FXML
    private Spinner<Integer> tableVolSecondarySpinner;
    @FXML
    private Spinner<Integer> tableVolBassSpinner;
    @FXML
    private Spinner<Integer> tableVolRearSpinner;
    @FXML
    private Spinner<Integer> tableVolFrontSpinner;

    private Stage stage;
    private List<GameRepresentation> games;

    private final BooleanProperty dirty = new SimpleBooleanProperty(false);

    private boolean loaded = false;
    // true while the spinners are filled, these changes are not made by the user
    private boolean loading = false;
    private boolean systemChanged = false;
    private boolean tableChanged = false;

    @FXML
    private void onSave() {
        save(true);
    }

    @FXML
    private void onDefaults() {
        PinVolPreferences pinVolTablePreferences = client.getPinVolService().getPinVolTablePreferences();

        int primary = pinVolTablePreferences.getDefaultVol();
        int secondary = pinVolTablePreferences.getDefaultVol();
        int bass = 0;
        int rear = 0;
        int front = 0;
        List<PinVolTableEntry> tableEntries = pinVolTablePreferences.getTableEntries();
        if (!tableEntries.isEmpty()) {
            primary = 0;
            secondary = 0;
        }
        for (PinVolTableEntry tableEntry : tableEntries) {
            primary += tableEntry.getPrimaryVolume();
            secondary += tableEntry.getSecondaryVolume();
            bass += tableEntry.getSsfBassVolume();
            rear += tableEntry.getSsfRearVolume();
            front += tableEntry.getSsfFrontVolume();
        }

        if (!tableEntries.isEmpty()) {
            primary = primary / tableEntries.size();
            secondary = secondary / tableEntries.size();
            bass = bass / tableEntries.size();
            rear = rear / tableEntries.size();
            front = front / tableEntries.size();
        }

        tableVolPrimarySpinner.getValueFactory().setValue(primary);
        tableVolSecondarySpinner.getValueFactory().setValue(secondary);
        tableVolBassSpinner.getValueFactory().setValue(bass);
        tableVolRearSpinner.getValueFactory().setValue(rear);
        tableVolFrontSpinner.getValueFactory().setValue(front);
    }

    public void setData(Stage stage, List<GameRepresentation> games, boolean showSystemVolume) {
        this.stage = stage;
        this.games = games;

        if (!showSystemVolume || !Studio.isServerWindows()) {
            systemVolumeRoot.setVisible(false);
            tableLabel.setVisible(false);
        }

        tableSettingsBox.setVisible(!games.isEmpty());
        systemVolumeLabel.setVisible(!games.isEmpty() && Studio.isServerWindows());
        saveBtn.setVisible(games.isEmpty());

        if (games.size() == 1) {
            tableLabel.setText(Messages.get("tables.pinvol_settings.pinvol_settings_for", games.getFirst().getGameDisplayName()));
        } else {
            tableLabel.setText(Messages.get("tables.pinvol_settings.pinvol_settings_for_tables", games.size()));
        }

        // PinVol changes the volumes too, so always start with the current values
        reload(true);
    }

    public void reload(boolean clearCache) {
        loading = true;
        try {
            loaded = false;
            if (clearCache) {
                client.getPinVolService().clearCache();
            }
            PinVolPreferences preferences = client.getPinVolService().getPinVolTablePreferences();
            int ssfDbLimit = preferences.getSsfDbLimit();

            PinVolTableEntry systemVolume = preferences.getSystemVolume();
            setSpinnerValues(systemVolPrimarySpinner, 0, 100, systemVolume.getPrimaryVolume());
            setSpinnerValues(systemVolSecondarySpinner, 0, 100, systemVolume.getSecondaryVolume());
            setSpinnerValues(systemVolBassSpinner, -ssfDbLimit, ssfDbLimit, systemVolume.getSsfBassVolume());
            setSpinnerValues(systemVolFrontSpinner, -ssfDbLimit, ssfDbLimit, systemVolume.getSsfFrontVolume());
            setSpinnerValues(systemVolRearSpinner, -ssfDbLimit, ssfDbLimit, systemVolume.getSsfRearVolume());

            PinVolTableEntry entry = null;
            for (GameRepresentation game : games) {
                entry = preferences.getTableEntry(game.getGameFileName(), client.getEmulatorService().isVpxGame(game), client.getEmulatorService().isFpGame(game));
                if (entry != null) {
                    break;
                }
            }
            if (entry == null) {
                entry = preferences.createDefaultEntry(null);
            }
            setSpinnerValues(tableVolPrimarySpinner, 0, 100, entry.getPrimaryVolume());
            setSpinnerValues(tableVolSecondarySpinner, 0, 100, entry.getSecondaryVolume());
            setSpinnerValues(tableVolBassSpinner, -ssfDbLimit, ssfDbLimit, entry.getSsfBassVolume());
            setSpinnerValues(tableVolFrontSpinner, -ssfDbLimit, ssfDbLimit, entry.getSsfFrontVolume());
            setSpinnerValues(tableVolRearSpinner, -ssfDbLimit, ssfDbLimit, entry.getSsfRearVolume());
            loaded = true;
        } catch (Exception e) {
            LOG.error("Failed initializing PinVOL panel: {}", e.getMessage(), e);
        } finally {
            loading = false;
            resetChanges();
        }
    }

    private void resetChanges() {
        systemChanged = false;
        tableChanged = false;
        dirty.set(false);
    }

    private void setSpinnerValues(Spinner<Integer> spinner, int min, int max, int value) {
        SpinnerValueFactory.IntegerSpinnerValueFactory factory = (SpinnerValueFactory.IntegerSpinnerValueFactory) spinner.getValueFactory();
        factory.setMin(min);
        factory.setMax(max);
        factory.setValue(Math.clamp(value, min, max));
    }

    public boolean save(boolean notifyTableChange) {
        if (!dirty.get()) {
            return true;
        }

        if (!loaded) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("dialog.failed_to_save_pinvol_settings_no_system"));
            return false;
        }

        PinVolUpdate update = new PinVolUpdate();
        if (systemChanged) {
            update.setSystemVolume(createEntry(systemVolPrimarySpinner, systemVolSecondarySpinner, systemVolBassSpinner, systemVolRearSpinner, systemVolFrontSpinner));
        }
        if (tableChanged) {
            update.setGameIds(games.stream().map(GameRepresentation::getId).collect(Collectors.toList()));
            update.setTableVolume(createEntry(tableVolPrimarySpinner, tableVolSecondarySpinner, tableVolBassSpinner, tableVolRearSpinner, tableVolFrontSpinner));
        }

        try {
            client.getPinVolService().save(update);
            resetChanges();
        } catch (Exception e) {
            LOG.error("Failed to save pinvol update: {}", e.getMessage(), e);
            WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_pinvol_update", e.getMessage()));
            return false;
        }

        if (notifyTableChange) {
            for (GameRepresentation game : games) {
                EventManager.getInstance().notifyTableChange(game.getId(), null);
            }
        }
        return true;
    }

    private static PinVolTableEntry createEntry(Spinner<Integer> primary, Spinner<Integer> secondary, Spinner<Integer> bass, Spinner<Integer> rear, Spinner<Integer> front) {
        PinVolTableEntry entry = new PinVolTableEntry();
        entry.setPrimaryVolume(primary.getValue());
        entry.setSecondaryVolume(secondary.getValue());
        entry.setSsfBassVolume(bass.getValue());
        entry.setSsfRearVolume(rear.getValue());
        entry.setSsfFrontVolume(front.getValue());
        return entry;
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        systemVolumeRoot.managedProperty().bindBidirectional(systemVolumeRoot.visibleProperty());
        tableLabel.managedProperty().bindBidirectional(tableLabel.visibleProperty());
        systemVolumeLabel.managedProperty().bindBidirectional(systemVolumeLabel.visibleProperty());
        tableSettingsBox.managedProperty().bindBidirectional(tableSettingsBox.visibleProperty());
        saveBtn.managedProperty().bindBidirectional(saveBtn.visibleProperty());

        for (Spinner<Integer> spinner : List.of(systemVolPrimarySpinner, systemVolSecondarySpinner, systemVolBassSpinner, systemVolRearSpinner, systemVolFrontSpinner)) {
            initSpinner(spinner, () -> systemChanged = true);
        }
        for (Spinner<Integer> spinner : List.of(tableVolPrimarySpinner, tableVolSecondarySpinner, tableVolBassSpinner, tableVolRearSpinner, tableVolFrontSpinner)) {
            initSpinner(spinner, () -> tableChanged = true);
        }
    }

    private void initSpinner(Spinner<Integer> spinner, Runnable onChange) {
        spinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 100, 50));
        addIntegerValidation(spinner);
        spinner.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue == null) {
                // the text has been cleared
                spinner.getValueFactory().setValue(oldValue);
            } else if (!loading) {
                onChange.run();
                dirty.set(true);
            }
        });
    }

    public BooleanProperty dirtyProperty() {
        return dirty;
    }


}

