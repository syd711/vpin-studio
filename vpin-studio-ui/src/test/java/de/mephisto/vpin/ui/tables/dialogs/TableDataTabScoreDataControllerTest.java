package de.mephisto.vpin.ui.tables.dialogs;

import javafx.application.Platform;
import javafx.scene.control.ComboBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class TableDataTabScoreDataControllerTest {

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

  /**
   * The ROM of the current table is kept, no matter if the ROMs of the previous or the current table are suggested (#1155).
   */
  @Test
  void testSwitchTable() throws Exception {
    runFx(() -> {
      for (List<String> suggestions : List.of(List.of("mm_109c", "afm_113b"), List.of("mm_109c"), List.<String>of())) {
        for (String rom : new String[]{"mm_109c", "other", "", null}) {
          ComboBox<String> comboBox = new ComboBox<>();
          comboBox.setEditable(true);
          TableDataTabScoreDataController.setComboBoxValue(comboBox, "afm_113b");
          TableDataTabScoreDataController.setSuggestions(comboBox, List.of("mm_109c", "afm_113b"));

          TableDataTabScoreDataController.setComboBoxValue(comboBox, rom);
          TableDataTabScoreDataController.setSuggestions(comboBox, suggestions);

          assertEquals(rom, comboBox.getValue());
          assertEquals(rom != null ? rom : "", comboBox.getEditor().getText());
        }
      }
    });
  }

  @Test
  void testUncommittedText() throws Exception {
    runFx(() -> {
      ComboBox<String> comboBox = new ComboBox<>();
      comboBox.setEditable(true);
      comboBox.getEditor().setText("typed");

      // kept when the suggestions arrive, but not for the next table
      TableDataTabScoreDataController.setSuggestions(comboBox, List.of("afm_113b"));
      assertEquals("typed", comboBox.getEditor().getText());
      TableDataTabScoreDataController.setComboBoxValue(comboBox, null);
      assertEquals("", comboBox.getEditor().getText());
      assertNull(comboBox.getValue());
    });
  }

  private static void runFx(Runnable r) throws Exception {
    CompletableFuture.runAsync(r, Platform::runLater).get(20, TimeUnit.SECONDS);
  }
}
