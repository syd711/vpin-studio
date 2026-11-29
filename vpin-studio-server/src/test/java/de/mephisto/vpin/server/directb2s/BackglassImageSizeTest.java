package de.mephisto.vpin.server.directb2s;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BackglassImageSizeTest {

  private static String toBase64(BufferedImage image, String format) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, format, out);
    // backglass files use line wrapped base64
    return Base64.getMimeEncoder().encodeToString(out.toByteArray());
  }

  private static BufferedImage noise(int w, int h) {
    BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Random random = new Random(42);
    for (int x = 0; x < w; x++) {
      for (int y = 0; y < h; y++) {
        image.setRGB(x, y, random.nextInt());
      }
    }
    return image;
  }

  @Test
  public void testSmallImage() throws Exception {
    Dimension size = BackglassService.readImageSize(toBase64(noise(40, 30), "png"));
    assertEquals(new Dimension(40, 30), size);
  }

  @Test
  public void testBigImageReadFromPrefix() throws Exception {
    String base64 = toBase64(noise(600, 400), "png");
    assertTrue(base64.length() > 256 * 1024);
    assertEquals(new Dimension(600, 400), BackglassService.readImageSize(base64));
  }

  @Test
  public void testDataUrlAndJpeg() throws Exception {
    String base64 = "data:image/jpeg;base64," + toBase64(noise(320, 200), "jpg");
    assertEquals(new Dimension(320, 200), BackglassService.readImageSize(base64));
  }
}
