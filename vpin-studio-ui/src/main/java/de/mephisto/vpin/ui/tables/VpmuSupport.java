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
import de.mephisto.vpin.ui.tables.dialogs.VpmuRomDialogController;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.commons.utils.FXResizeHelper;
import javafx.scene.control.ButtonType;
import javafx.stage.Stage;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
   * Opens the dialog, or offers to install VPMU first.
   */
  public static void openRomDialog(@NonNull GameRepresentation game) {
    JFXFuture.supplyAsync(() -> client.getVpmuService().getRomInfo(game.getId()))
        .thenAcceptLater(info -> {
          if (info.isInstalled()) {
            openRomDialog(game, info);
            return;
          }
          Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("tables.vpmu.install_confirm", game.getRom()),
              Messages.get("tables.vpmu.install_confirm_hint"), null, Messages.get("tables.vpmu.open_component"));
          if (result.isPresent() && result.get().equals(ButtonType.OK)) {
            NavigationController.navigateTo(NavigationItem.Updates, new NavigationOptions(ComponentType.vpmu));
          }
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
