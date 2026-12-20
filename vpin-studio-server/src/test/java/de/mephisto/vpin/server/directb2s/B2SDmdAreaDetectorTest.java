package de.mephisto.vpin.server.directb2s;

import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

class B2SDmdAreaDetectorTest {

  /**
   * A bright DMD image with a dark 4:1 display window, like the grill artwork of a 3-screen backglass
   */
  @Test
  void findsTheDarkDisplayWindow() {
    BufferedImage image = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    g.setColor(new Color(200, 160, 40));
    g.fillRect(0, 0, 1920, 1080);
    g.setColor(new Color(10, 10, 10));
    g.fillRect(260, 340, 1400, 350);
    g.dispose();

    Rectangle area = B2SDmdAreaDetector.detect(image, B2SDmdAreaDetector.DEFAULT_ASPECT_RATIO);

    assertThat(area).isNotNull();
    // inside the window, padded by 2 pixels (1920 wide image), 4:1
    assertThat(area.x).isBetween(260, 270);
    assertThat(area.y).isBetween(340, 350);
    assertThat(area.x + area.width).isBetween(1650, 1660);
    assertThat(area.y + area.height).isBetween(680, 690);
    assertThat((float) area.width / area.height).isCloseTo(4f, org.assertj.core.data.Offset.offset(0.05f));
  }

  @Test
  void nothingFoundOnABrightImage() {
    BufferedImage image = new BufferedImage(800, 400, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    g.setColor(Color.WHITE);
    g.fillRect(0, 0, 800, 400);
    g.dispose();

    assertThat(B2SDmdAreaDetector.detect(image, B2SDmdAreaDetector.DEFAULT_ASPECT_RATIO)).isNull();
  }

  @Test
  void centeredFallbackFitsTheImage() {
    assertThat(B2SDmdAreaDetector.centered(1920, 1080, 4f)).isEqualTo(new Rectangle(0, 300, 1920, 480));
    assertThat(B2SDmdAreaDetector.centered(400, 50, 4f)).isEqualTo(new Rectangle(100, 0, 200, 50));
  }
}
