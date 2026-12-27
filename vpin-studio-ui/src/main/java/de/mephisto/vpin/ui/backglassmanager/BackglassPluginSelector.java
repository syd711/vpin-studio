package de.mephisto.vpin.ui.backglassmanager;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.directb2s.TableBackglassPlugin;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.components.VpxPluginsSection;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.util.StringConverter;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.IntConsumer;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Selects the plugin of VPX 10.9 that shows the backglass of a table, used by the "Backglass" section of the tables and by
 * the backglass manager. Only visible if there is something to select, see {@link TableBackglassPlugin#hasChoice()}.
 */
public class BackglassPluginSelector {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassPluginSelector.class);

  /** the entry for the plugin of the VPinballX.ini */
  private static final String DEFAULT = "";

  private final Pane root;
  private final ComboBox<String> comboBox;
  private final Label warning;
  private final IntConsumer changeListener;

  private int gameId = -1;
  @Nullable
  private TableBackglassPlugin plugin;
  private int generation;
  private boolean refreshing;

  /**
   * @param changeListener called with the id of the table after another plugin has been selected
   */
  public BackglassPluginSelector(@NonNull Pane root, @NonNull ComboBox<String> comboBox, @NonNull Label warning, @NonNull IntConsumer changeListener) {
    this.root = root;
    this.comboBox = comboBox;
    this.warning = warning;
    this.changeListener = changeListener;
    comboBox.setConverter(new StringConverter<>() {
      @Override
      public String toString(String id) {
        return getLabel(id);
      }

      @Override
      public String fromString(String text) {
        return null;
      }
    });
    comboBox.valueProperty().addListener((observable, oldValue, newValue) -> {
      if (!refreshing && newValue != null) {
        save(newValue);
      }
    });
    setVisible(root, false);
  }

  public void load(@Nullable GameRepresentation game) {
    GameEmulatorRepresentation emulator = game != null ? client.getEmulatorService().getGameEmulator(game.getEmulatorId()) : null;
    load(game != null ? game.getId() : -1, emulator != null && emulator.isB2SPluginEmulator());
  }

  /**
   * @param supported false if the emulator is not VPX 10.9
   */
  public void load(int gameId, boolean supported) {
    int current = ++generation;
    if (this.gameId != gameId || !supported) {
      setVisible(root, false);
    }
    this.gameId = gameId;
    if (gameId <= 0 || !supported) {
      return;
    }
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().getBackglassPlugin(gameId))
        .thenAcceptLater(result -> {
          // another table has been selected meanwhile
          if (current == generation) {
            refresh(result);
          }
        })
        .onErrorLater(e -> LOG.error("Failed to read the backglass plugin of game {}: {}", gameId, e.getMessage()));
  }

  private void refresh(@Nullable TableBackglassPlugin plugin) {
    this.plugin = plugin;
    boolean visible = plugin != null && plugin.hasChoice();
    setVisible(root, visible);
    if (!visible) {
      return;
    }

    refreshing = true;
    try {
      comboBox.getItems().clear();
      comboBox.getItems().add(DEFAULT);
      comboBox.getItems().addAll(plugin.getInstalledPlugins());
      String value = plugin.getSelectedPlugin() != null ? plugin.getSelectedPlugin() : DEFAULT;
      if (plugin.isConflict() || plugin.getMissingPlugin() != null) {
        // nothing is preselected, so that every entry can be chosen to solve it
        value = null;
      }
      else if (!comboBox.getItems().contains(value)) {
        // the table disables all plugins
        comboBox.getItems().add(value);
      }
      comboBox.setValue(value);
      comboBox.setDisable(false);
    }
    finally {
      refreshing = false;
    }

    String text = null;
    if (plugin.isConflict()) {
      text = Messages.get("backglass.plugin.conflict");
    }
    else if (plugin.getMissingPlugin() != null) {
      text = Messages.get("backglass.plugin.missing", VpxPluginsSection.getBackglassPluginName(plugin.getMissingPlugin()));
    }
    warning.setText(text != null ? text : "");
    setVisible(warning, text != null);
  }

  private void save(@NonNull String value) {
    if (TableBackglassPlugin.NONE.equals(value)) {
      return;
    }
    int id = gameId;
    int current = ++generation;
    TableBackglassPlugin former = plugin;
    comboBox.setDisable(true);
    JFXFuture.supplyAsync(() -> client.getBackglassServiceClient().setBackglassPlugin(id, DEFAULT.equals(value) ? null : value))
        .thenAcceptLater(result -> {
          if (current == generation) {
            refresh(result);
          }
          changeListener.accept(id);
        })
        .onErrorLater(e -> {
          if (current == generation) {
            refresh(former);
          }
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("backglass.plugin.save_failed"), e.getMessage());
        });
  }

  @NonNull
  private String getLabel(@Nullable String id) {
    if (id == null) {
      return "";
    }
    if (DEFAULT.equals(id)) {
      return Messages.get("backglass.plugin.default", getLabel(plugin != null ? plugin.getDefaultPlugin() : TableBackglassPlugin.NONE));
    }
    return TableBackglassPlugin.NONE.equals(id) ? Messages.get("backglass.plugin.none") : VpxPluginsSection.getBackglassPluginName(id);
  }

  private static void setVisible(@NonNull Node node, boolean visible) {
    node.setVisible(visible);
    node.setManaged(visible);
  }
}
