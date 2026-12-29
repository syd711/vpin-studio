package de.mephisto.vpin.ui.tables.panels;

import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.emulators.LaunchConfiguration;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.games.EmulatorCrash;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.GameStatus;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.util.FrontendUtil;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.layout.HBox;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.client;
import static de.mephisto.vpin.ui.Studio.stage;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class PlayButtonController implements Initializable, ChangeListener<LaunchConfiguration> {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final long CRASH_WATCH_INTERVAL_MS = 3000;
  private static final long CRASH_WATCH_MAX_MS = 12 * 60 * 60 * 1000L;
  /**
   * Only the watcher of the last launch keeps running.
   */
  private static volatile long launchCounter = 0;

  @FXML
  private ComboBox<LaunchConfiguration> launchCombo;

  @FXML
  private Button launchBtn;

  @FXML
  private HBox root;

  private GameRepresentation game;

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    this.root.managedProperty().bindBidirectional(this.root.visibleProperty());
  }

  /**
   * Moves the stop button that directly follows the play button closer to it: the toolbars use an item spacing of 8px,
   * the negative left margin leaves the same 2px gap as between the launch combo and the play button.
   * Works for ToolBar items (laid out by an HBox) and plain HBox children.
   */
  public static void attachStopButton(Node stopBtn) {
    HBox.setMargin(stopBtn, new Insets(0, 0, 0, -6));
  }

  public void setVisible(boolean b) {
    this.root.setVisible(b);
  }

  @FXML
  public void onPlay() {
    LaunchConfiguration value = launchCombo.getValue();
    if (value != null) {
      if (value.isLaunchViaFrontend()) {
        new Thread(() -> {
          client.getFrontendService().launchGame(game.getId());
        }).start();
      }
      else {
        onPlay(game, value.getAltExe(), value.getOption());
      }
    }
  }

  public void setData(GameRepresentation game) {
    this.game = game;
    boolean disable = true;
    launchCombo.setDisable(disable);
    launchBtn.setDisable(disable);
    this.launchCombo.getItems().clear();

    if (game == null) {
      return;
    }

    JFXFuture.supplyAsync(
        () -> client.getEmulatorService().getAltExeNames(game.getEmulatorId())
    ).thenAcceptLater(objs -> {
      // another table has been selected in the meantime
      if (this.game != game) {
        return;
      }

      @SuppressWarnings("unchecked")
      List<String> altExeNames = objs;

      List<LaunchConfiguration> items = new ArrayList<>();
      GameEmulatorRepresentation gameEmulator = client.getEmulatorService().getGameEmulator(game.getEmulatorId());

      String exeName = gameEmulator != null ? gameEmulator.getExeName() : null;
      if (!StringUtils.isEmpty(exeName)) {
        // no altExe: the server resolves the default exe at launch time, so a cached exe name can't go stale here
        items.add(new LaunchConfiguration(Messages.get("tables.play_btn.emulator_default"), false, null, null));
      }

      if (client.getFrontendService().getFrontendCached().getFrontendType().equals(FrontendType.Popper)) {
        items.add(new LaunchConfiguration(Messages.get("tables.play_btn.launch_via_popper"), true, null, null));
      }

      if (client.getEmulatorService().isVpxGame(game) && altExeNames != null) {
        for (String altExeName : altExeNames) {
          items.add(new LaunchConfiguration(altExeName, false, altExeName, null));
          if (isCameraModeSupported(altExeName)) {
            items.add(new LaunchConfiguration(Messages.get("msg.camera_mode", String.valueOf(altExeName)), false, altExeName, "cameraMode"));
          }
        }
      }
      else if (client.getEmulatorService().isFpGame(game) && altExeNames != null) {
        for (String altExeName : altExeNames) {
          items.add(new LaunchConfiguration(altExeName, false, altExeName, null));
        }
      }
      else if (client.getEmulatorService().isZenGame(game) && !gameEmulator.getType().equals(EmulatorType.ZenFX2)) {
        items.add(new LaunchConfiguration(Messages.get("tables.play_btn.launch_via_steam"), false, null, null));
      }
      else if (client.getEmulatorService().isZaccariaGame(game)) {
        items.add(new LaunchConfiguration(Messages.get("tables.play_btn.launch_via_steam"), false, null, null));
      }
      else if (client.getEmulatorService().isMameGame(game)) {
        items.add(new LaunchConfiguration(Messages.get("tables.play_btn.launch_via_mame"), false, null, null));
      }

      launchCombo.setItems(FXCollections.observableList(items));
      launchCombo.setDisable(items.isEmpty());
      launchBtn.setDisable(items.isEmpty());

      if (!items.isEmpty()) {
        this.launchCombo.valueProperty().removeListener(this);
        launchCombo.getSelectionModel().select(0);
        UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
        LaunchConfiguration launchConfiguration = uiSettings.getLaunchConfiguration();
        if (launchConfiguration != null && launchCombo.getItems().contains(launchConfiguration)) {
          launchCombo.setValue(launchConfiguration);
        }
        this.launchCombo.valueProperty().addListener(this);
      }
    });
  }

  private boolean isPlayable(GameRepresentation game, GameEmulatorRepresentation gameEmulator) {
    if (game == null) {
      return false;
    }

    if (gameEmulator.isZaccariaEmulator() || gameEmulator.isFxEmulator()) {
      return true;
    }
    return game.getGameFilePath() != null;
  }

  private static boolean isCameraModeSupported(String altExeName) {
    return altExeName.startsWith("VPinballX");
  }

  public void setDisable(boolean b) {
    launchBtn.setDisable(b);
    launchCombo.setDisable(b);
  }

  public static void onPlay(GameRepresentation game, String altExe, String option) {
    if (game != null) {
      UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
      if (uiSettings.isHideVPXStartInfo()) {
        launchGame(game, altExe, option);
        return;
      }

      Frontend frontend = client.getFrontendService().getFrontendCached();

      ConfirmationResult confirmationResult = WidgetFactory.showConfirmationWithCheckbox(stage,
          Messages.get("msg.start_playing_table", game.getGameDisplayName()), Messages.get("dialog.start_table"),
          FrontendUtil.replaceNames(Messages.get("dialog.all_existing_emulator_and_frontend_processes_will"), frontend, Messages.get("dialog.vpx")),
          null, Messages.get("dialog.do_not_show_again"), false);

      if (!confirmationResult.isApplyClicked()) {
        if (confirmationResult.isChecked()) {
          uiSettings.setHideVPXStartInfo(true);
          client.getPreferenceService().setJsonPreference(uiSettings);
        }
        launchGame(game, altExe, option);
      }
    }
  }

  private static void launchGame(GameRepresentation game, String altExe, String option) {
    String error = client.getGameService().playGame(game.getId(), altExe, option);
    if (error != null) {
      WidgetFactory.showAlert(stage, Messages.get("msg.failed_to_launch_table", game.getGameDisplayName()), error);
      return;
    }
    watchForCrash(game);
  }

  /**
   * Polls the game status while the launched game is running and shows the emulator crash the server detected.
   * There is no push channel from the server, the status is cheap to read.
   */
  private static void watchForCrash(GameRepresentation game) {
    long launch = ++launchCounter;
    Thread watcher = new Thread(() -> {
      long end = System.currentTimeMillis() + CRASH_WATCH_MAX_MS;
      while (launch == launchCounter && System.currentTimeMillis() < end) {
        try {
          Thread.sleep(CRASH_WATCH_INTERVAL_MS);
          GameStatus status = client.getGameStatusService().getStatus();
          EmulatorCrash crash = status != null ? status.getCrash() : null;
          if (crash != null && crash.getGameId() == game.getId()) {
            Platform.runLater(() -> showCrash(game, crash));
            return;
          }
          //the crash is stored before the game exit resets the status, so an exit without crash ends the watch
          if (status == null || status.getGameId() != game.getId()) {
            return;
          }
        }
        catch (InterruptedException e) {
          return;
        }
        catch (Exception e) {
          LOG.warn("Failed to read the game status of \"{}\": {}", game.getGameDisplayName(), e.getMessage());
        }
      }
    }, "Emulator Crash Watcher [" + game.getGameDisplayName() + "]");
    watcher.setDaemon(true);
    watcher.start();
  }

  private static void showCrash(GameRepresentation game, EmulatorCrash crash) {
    List<String> details = new ArrayList<>();
    if (!StringUtils.isEmpty(crash.getReason())) {
      details.add(crash.getReason());
    }
    else if (crash.getExitCode() != null) {
      details.add(Messages.get("msg.emulator_crash_exit_code", "0x" + Integer.toHexString(crash.getExitCode()).toUpperCase()));
    }
    if (!StringUtils.isEmpty(crash.getModule())) {
      String location = StringUtils.isEmpty(crash.getFunction()) ? crash.getModule() : crash.getModule() + " (" + crash.getFunction() + ")";
      details.add(Messages.get("msg.emulator_crash_module", location));
    }
    String help1 = String.join("\n", details);
    String help2 = !StringUtils.isEmpty(crash.getCrashReport()) ? Messages.get("msg.emulator_crash_report", crash.getCrashReport()) : null;
    WidgetFactory.showAlert(stage, Messages.get("msg.emulator_crashed", game.getGameDisplayName()), help1, help2);
  }

  @Override
  public void changed(ObservableValue<? extends LaunchConfiguration> observable, LaunchConfiguration oldValue, LaunchConfiguration newValue) {
    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    if (newValue != null) {
      uiSettings.setLaunchConfiguration(newValue);
      client.getPreferenceService().setJsonPreference(uiSettings);
    }
  }
}
