package de.mephisto.vpin.ui.preferences;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class AvatarImageInfoTest {

  @Test
  public void testPng() throws Exception {
    byte[] data = image("png");
    assertEquals(new AvatarImageInfo("PNG", 40, 30, data.length), AvatarImageInfo.read(data));
    assertEquals("png", AvatarImageInfo.read(data).fileExtension());
  }

  @Test
  public void testJpeg() throws Exception {
    byte[] data = image("jpg");
    assertEquals(new AvatarImageInfo("JPEG", 40, 30, data.length), AvatarImageInfo.read(data));
    assertEquals("jpg", AvatarImageInfo.read(data).fileExtension());
  }

  @Test
  public void testNoImage() {
    assertNull(AvatarImageInfo.read(null));
    assertNull(AvatarImageInfo.read(new byte[0]));
    assertNull(AvatarImageInfo.read("no image".getBytes()));
  }

  private static byte[] image(String format) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), format, out);
    return out.toByteArray();
  }
}
