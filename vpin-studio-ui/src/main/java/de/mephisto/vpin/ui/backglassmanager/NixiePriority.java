package de.mephisto.vpin.ui.backglassmanager;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import javafx.scene.control.ButtonType;
import javafx.stage.Stage;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Lets the Nixie plugin of VPX 10.9 draw the ScoreView of a table, if the DMD image of the backglass hides its layout.
 */
public class NixiePriority {
  private final static Logger LOG = LoggerFactory.getLogger(NixiePriority.class);

  /**
   * @param renderer one of the renderers of {@link NixieSettings}
   */
  @NonNull
  public static String getRendererLabel(@Nullable String renderer) {
    if (NixieSettings.RENDERER_PUP.equals(renderer)) {
      return Messages.get("backglass.nixie.renderer_pup");
    }
    return Messages.get(NixieSettings.RENDERER_B2S.equals(renderer) ? "backglass.nixie.renderer_b2s" : "backglass.nixie.renderer_nixie");
  }

  /**
   * To be called after the layout file (.nix) of a table has been changed: only asks if the layout is hidden.
   *
   * @param finished called if the check, the question and the change are done
   */
  public static void checkLayoutHidden(@NonNull Stage stage, int gameId, @Nullable Runnable finished) {
    Runnable done = finished != null ? finished : () -> {
    };
    JFXFuture.supplyAsync(() -> client.getVpxService().isNixieLayoutHidden(gameId))
        .thenAcceptLater(hidden -> {
          if (!hidden) {
            done.run();
            return;
          }
          Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("backglass.nixie_priority.title"),
              Messages.get("backglass.nixie_priority.help"), Messages.get("backglass.nixie_priority.help2"), Messages.get("backglass.nixie_priority.button"));
          if (result.isPresent() && result.get() == ButtonType.OK) {
            prioritize(stage, gameId, done);
          }
          else {
            done.run();
          }
        })
        .onErrorLater(ex -> {
          LOG.error("Failed to check the ScoreView of table {}: {}", gameId, ex.getMessage());
          done.run();
        });
  }

  public static void prioritize(@NonNull Stage stage, int gameId, @NonNull Runnable finished) {
    JFXFuture.supplyAsync(() -> client.getVpxService().prioritizeNixie(gameId))
        .thenAcceptLater(changed -> finished.run())
        .onErrorLater(ex -> {
          WidgetFactory.showAlert(stage, Messages.get("common.error"), ex.getMessage());
          finished.run();
        });
  }
}
