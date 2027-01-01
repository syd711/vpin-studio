package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.vpmu.VpmuRomInfo;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.dialogs.VpmuRomDialogController;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.commons.utils.FXResizeHelper;
import javafx.scene.control.ButtonType;
import javafx.stage.Stage;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;

/**
 * Creation of the ROM of a table with VPMU.
 */
public class VpmuSupport {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuSupport.class);

  private VpmuSupport() {
  }

  /**
   * @return true if VPMU can create the ROM of the table
   */
  public static boolean isRomCreationSupported(@Nullable GameRepresentation game) {
    return Features.VPMU_ENABLED && game != null && client.getEmulatorService().isVpxGame(game) && VpmuRomSets.isSupported(game.getRom());
  }

  /**
   * Loads the ROM sets the VPMU version of the server knows. Older servers do not have them, the bundled ones are used then.
   */
  public static void loadRomSets() {
    if (!Features.VPMU_ENABLED) {
      return;
    }
    JFXFuture.runAsync(() -> client.getVpmuService().loadRomSets())
        .onErrorLater(e -> {
          LOG.info("The VPMU ROM sets of the server are not available: {}", e.getMessage());
          VpmuRomSets.setInstalledSets(List.of());
        });
  }

  /**
   * Installs and enables the VPMU plugin for the emulator of the table, or offers to install VPMU first.
   */
  public static void enablePlugin(@NonNull GameRepresentation game) {
    JFXFuture.supplyAsync(() -> {
          try {
            if (!client.getVpmuService().getRomInfo(game.getId()).isInstalled()) {
              return false;
            }
            client.getVpmuService().enablePlugin(game.getId());
            return true;
          }
          catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
          }
        })
        .thenAcceptLater(enabled -> {
          if (!enabled) {
            showInstallation(Messages.get("tables.vpmu.plugin_install_confirm"));
            return;
          }
          EventManager.getInstance().notifyTablesChanged();
          WidgetFactory.showInformation(Studio.stage, Messages.get("msg.vpmu_plugin_enabled"), null);
        })
        .onErrorLater(e -> showError("Failed to enable the VPMU plugin", game, e));
  }

  /**
   * Replaces the old start of the script after a confirmation.
   */
  public static void updateScript(@NonNull GameRepresentation game) {
    Optional<ButtonType> confirmation = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.vpmu_update_script", game.getGameDisplayName()),
        Messages.get("msg.vpmu_update_script_hint"));
    if (confirmation.isEmpty() || !confirmation.get().equals(ButtonType.OK)) {
      return;
    }
    JFXFuture.supplyAsync(() -> {
          try {
            return client.getVpmuService().updateScript(game.getId());
          }
          catch (Exception e) {
            throw new IllegalStateException(e.getMessage(), e);
          }
        })
        .thenAcceptLater(update -> {
          EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
          WidgetFactory.showInformation(Studio.stage, Messages.get("msg.vpmu_script_updated", update.scriptFile()), update.backupFile() != null
              ? Messages.get("msg.vpmu_script_undo_backup", update.backupFile()) : Messages.get("msg.vpmu_script_undo"));
        })
        .onErrorLater(e -> showError("Failed to update the VPMU script", game, e));
  }

  private static void showError(@NonNull String message, @NonNull GameRepresentation game, @NonNull Throwable e) {
    LOG.error("{} of {}: {}", message, game.getGameDisplayName(), e.getMessage(), e);
    WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
  }

  private static void showInstallation(@NonNull String text) {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, text,
        Messages.get("tables.vpmu.install_confirm_hint"), null, Messages.get("tables.vpmu.open_component"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      NavigationController.navigateTo(NavigationItem.Updates, new NavigationOptions(ComponentType.vpmu));
    }
  }

  /**
   * Opens the dialog, or offers to install VPMU first.
   */
  public static void openRomDialog(@NonNull GameRepresentation game) {
    JFXFuture.supplyAsync(() -> client.getVpmuService().getRomInfo(game.getId()))
        .thenAcceptLater(info -> {
          if (info.isInstalled()) {
            openRomDialog(game, info);
            return;
          }
          showInstallation(Messages.get("tables.vpmu.install_confirm", game.getRom()));
        })
        .onErrorLater(e -> {
          LOG.error("Failed to load the VPMU info of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        });
  }

  private static void openRomDialog(@NonNull GameRepresentation game, @NonNull VpmuRomInfo info) {
    Stage stage = Dialogs.createStudioDialogStage(VpmuRomDialogController.class, "dialog-vpmu-rom.fxml", Messages.get("dialog.vpmu_rom"));
    VpmuRomDialogController controller = (VpmuRomDialogController) stage.getUserData();
    controller.setData(stage, game, info);
    FXResizeHelper.install(stage, 30, 6);
    stage.setMinWidth(600);
    stage.setMinHeight(400);
    stage.showAndWait();
  }
}
