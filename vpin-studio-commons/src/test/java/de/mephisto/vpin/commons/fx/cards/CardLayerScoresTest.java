package de.mephisto.vpin.commons.fx.cards;

import de.mephisto.vpin.restclient.cards.CardData;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import javafx.application.Platform;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The position of the scores must only depend on the template, not on the zoom or the length of the scores (#959).
 */
public class CardLayerScoresTest {
  private static final double[] ZOOMS = {0.5, 1, 1.5};
  private static final String[] SCORES = {
      "HHH   75,000,000\nHHH   55,000,000\nHHH   40,000,000",
      "HHH   5,205\nHHH   3,699\nHHH   2,225",
      // does not fit, so the font size is reduced
      "HHHHHHHHHHHHHHH   75,000,000,000\nHHHHHHHHHHHHHHH   55,000,000,000\nHHHHHHHHHHHHHHH   40,000,000,000",
      // invisible characters at the line ends
      "HHH   75,000,000      \r\nHHH   55,000,000\r\nHHH   40,000,000"
  };

  private static final int WIDTH = 1100;
  private static final int HEIGHT = 500;

  @Test
  public void testCentered() throws Exception {
    runOnFxThread(() -> {
      for (String scores : SCORES) {
        for (double zoom : ZOOMS) {
          double[] margins = render(scores, CardTemplate.CENTER | CardTemplate.MIDDLE, zoom);
          assertEquals(margins[0], margins[1], 12, "horizontal, zoom " + zoom + ", " + scores);
          assertEquals(margins[2], margins[3], 25, "vertical, zoom " + zoom + ", " + scores);
        }
      }
    });
  }

  @Test
  public void testRightBottom() throws Exception {
    runOnFxThread(() -> {
      for (String scores : SCORES) {
        for (double zoom : ZOOMS) {
          double[] margins = render(scores, CardTemplate.RIGHT | CardTemplate.BOTTOM, zoom);
          assertEquals(6, margins[1], 12, "right, zoom " + zoom + ", " + scores);
          assertEquals(15, margins[3], 25, "bottom, zoom " + zoom + ", " + scores);
        }
      }
    });
  }

  /**
   * @return the left, right, top and bottom margin around the rendered text in template coordinates
   */
  private static double[] render(String scores, int alignment, double zoom) {
    CardTemplate template = new CardTemplate();
    template.setRawScore(true);
    template.setFontColor("#000000");
    template.setScoreFontName("Monospaced");
    template.setScoreFontStyle("Regular");
    template.setScoreFontSize(80);
    template.setRowMargin(5);
    template.setScoresAlignment(alignment);

    CardData data = new CardData();
    data.setRawScore(scores);

    CardLayerScores layer = new CardLayerScores();
    layer.setWidth(WIDTH * zoom);
    layer.setHeight(HEIGHT * zoom);
    layer.draw(template, data, zoom, zoom);

    SnapshotParameters parameters = new SnapshotParameters();
    parameters.setFill(Color.TRANSPARENT);
    WritableImage image = layer.snapshot(parameters, null);

    int width = (int) image.getWidth();
    int height = (int) image.getHeight();
    int minX = width;
    int maxX = -1;
    int minY = height;
    int maxY = -1;
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        if ((image.getPixelReader().getArgb(x, y) >>> 24) > 64) {
          minX = Math.min(minX, x);
          maxX = Math.max(maxX, x);
          minY = Math.min(minY, y);
          maxY = Math.max(maxY, y);
        }
      }
    }
    assertTrue(maxX >= 0, "nothing rendered");
    return new double[]{minX / zoom, (width - 1 - maxX) / zoom, minY / zoom, (height - 1 - maxY) / zoom};
  }

  private static void runOnFxThread(Runnable runnable) throws Exception {
    CountDownLatch latch = new CountDownLatch(1);
    // a failure on the FX thread does not reach JUnit, so it is passed back to the test thread
    AtomicReference<Throwable> error = new AtomicReference<>();
    Runnable test = () -> {
      try {
        runnable.run();
      }
      catch (Throwable e) {
        error.set(e);
      }
      finally {
        latch.countDown();
      }
    };
    try {
      Platform.startup(test);
    }
    catch (IllegalStateException e) {
      // toolkit already started by another test in this JVM
      Platform.runLater(test);
    }
    assertTrue(latch.await(60, TimeUnit.SECONDS), "rendering timed out");
    if (error.get() != null) {
      fail(error.get());
    }
  }
}
