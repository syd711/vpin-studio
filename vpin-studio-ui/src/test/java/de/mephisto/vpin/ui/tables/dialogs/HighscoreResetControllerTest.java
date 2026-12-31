package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.highscores.NVRamList;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class HighscoreResetControllerTest {

  private static final String TEMPLATE_HINT = "tables.highscore_reset.the_nvram_file_will_be_replaced_with_a";
  private static final String NO_TEMPLATE_HINT = "tables.highscore_reset.no_resetted_nvram_file_found_for_this_table";

  @BeforeAll
  static void startToolkit() {
    try {
      Platform.startup(() -> {
      });
    }
    catch (IllegalStateException e) {
      // already running
    }
    catch (UnsupportedOperationException e) {
      assumeTrue(false, "No display available");
    }
    Platform.setImplicitExit(false);
  }

  @Test
  void templateWithScoresOnlySupportShowsBothOptions() throws Exception {
    runFx(() -> verifyDialog(true, true));
  }

  @Test
  void noTemplateWithScoresOnlySupportShowsBothOptionsAndPrefersScoresOnly() throws Exception {
    runFx(() -> verifyDialog(false, true));
  }

  @Test
  void templateWithoutScoresOnlySupportShowsReplacementHint() throws Exception {
    runFx(() -> verifyDialog(true, false));
  }

  @Test
  void noTemplateWithoutScoresOnlySupportShowsDeletionWarning() throws Exception {
    runFx(() -> verifyDialog(false, false));
  }

  @Test
  void changingToBulkOrNonNvRamDoesNotKeepScoresOnlySelection() throws Exception {
    runFx(() -> {
      TestDialog dialog = loadDialog(false, true);
      GameRepresentation nvRam = game(1, HighscoreType.NVRam);
      GameRepresentation vpReg = game(2, HighscoreType.VPReg);
      dialog.controller.setGames(List.of(nvRam));
      assertTrue(dialog.controller.isScoresOnlySelected());

      dialog.controller.setGames(List.of(nvRam, vpReg));
      assertVisibility(dialog, "resetModeBox", false);
      assertVisibility(dialog, "singleNVRamLabel", false);
      assertVisibility(dialog, "singleNVRamNoResetLabel", false);
      assertVisibility(dialog, "multiNVRamLabel", true);
      assertVisibility(dialog, "scoreValueBox", true);
      assertFalse(dialog.controller.isScoresOnlySelected());

      dialog.controller.setGames(List.of(vpReg));
      assertVisibility(dialog, "resetModeBox", false);
      assertVisibility(dialog, "singleNVRamLabel", false);
      assertVisibility(dialog, "singleNVRamNoResetLabel", false);
      assertVisibility(dialog, "multiNVRamLabel", false);
      assertVisibility(dialog, "scoreValueBox", true);
      assertFalse(dialog.controller.isScoresOnlySelected());
      assertEquals(1, dialog.controller.supportQueries);
    });
  }

  private static void verifyDialog(boolean template, boolean supported) {
    TestDialog dialog = loadDialog(template, supported);
    dialog.controller.setGames(List.of(game(1, HighscoreType.NVRam)));

    // The server is queried even when there is no reset template.
    assertEquals(1, dialog.controller.supportQueries);
    assertVisibility(dialog, "resetModeBox", supported);
    assertVisibility(dialog, "singleNVRamLabel", template && !supported);
    assertVisibility(dialog, "singleNVRamNoResetLabel", !template && !supported);
    assertVisibility(dialog, "multiNVRamLabel", false);
    assertVisibility(dialog, "scoreValueBox", false);
    assertEquals(supported && !template, dialog.controller.isScoresOnlySelected());

    if (supported) {
      Label hint = (Label) dialog.loader.getNamespace().get("replaceNVRamHint");
      assertEquals(Messages.get(template ? TEMPLATE_HINT : NO_TEMPLATE_HINT), hint.getText());

      RadioButton replace = (RadioButton) dialog.loader.getNamespace().get("replaceNVRamRadio");
      RadioButton scoresOnly = (RadioButton) dialog.loader.getNamespace().get("scoresOnlyRadio");
      assertEquals(template, replace.isSelected());
      assertEquals(!template, scoresOnly.isSelected());

      // Use the same visible radio controls that onSaveClick reads through isScoresOnlySelected().
      scoresOnly.fire();
      assertTrue(dialog.controller.isScoresOnlySelected());
      replace.fire();
      assertFalse(dialog.controller.isScoresOnlySelected());
    }
  }

  private static void assertVisibility(TestDialog dialog, String fxId, boolean visible) {
    Node node = (Node) dialog.loader.getNamespace().get(fxId);
    assertNotNull(node, fxId);
    assertEquals(visible, node.isVisible(), fxId + " visibility");
    assertEquals(visible, node.isManaged(), fxId + " managed");
  }

  private static GameRepresentation game(int id, HighscoreType type) {
    GameRepresentation game = new GameRepresentation();
    game.setId(id);
    game.setHighscoreType(type);
    game.setGameDisplayName("Test table");
    game.setRom("aiq_112h");
    return game;
  }

  private record TestDialog(FXMLLoader loader, TestController controller) {
  }

  // Load the actual dialog FXML and initialize all its controls, substituting only the two REST calls.
  private static TestDialog loadDialog(boolean template, boolean supported) {
    TestController controller = new TestController(template, supported);
    FXMLLoader loader = new FXMLLoader(HighscoreResetController.class.getResource("/de/mephisto/vpin/ui/tables/dialogs/dialog-highscore-reset.fxml"), Messages.getBundle());
    loader.setControllerFactory(type -> {
      if (type == HighscoreResetController.class) {
        return controller;
      }
      try {
        return type.getDeclaredConstructor().newInstance();
      }
      catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    });
    try {
      assertNotNull(loader.load());
      assertSame(controller, loader.getController());
      return new TestDialog(loader, controller);
    }
    catch (IOException e) {
      throw new AssertionError("Could not load the highscore reset dialog", e);
    }
  }

  private static class TestController extends HighscoreResetController {
    private final boolean template;
    private final boolean supported;
    private int supportQueries;

    TestController(boolean template, boolean supported) {
      this.template = template;
      this.supported = supported;
    }

    @Override
    NVRamList getResettedNVRams() {
      NVRamList result = new NVRamList();
      if (template) {
        result.getEntries().add("AIQ_112H");
      }
      return result;
    }

    @Override
    boolean isScoresOnlyResetSupported(GameRepresentation game) {
      supportQueries++;
      assertEquals(1, game.getId());
      return supported;
    }
  }

  private static void runFx(Runnable r) throws Exception {
    CompletableFuture.runAsync(r, Platform::runLater).get(20, TimeUnit.SECONDS);
  }
}
