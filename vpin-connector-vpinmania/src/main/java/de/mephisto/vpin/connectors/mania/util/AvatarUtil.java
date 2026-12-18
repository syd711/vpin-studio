package de.mephisto.vpin.connectors.mania.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;

public class AvatarUtil {
  private final static Logger LOG = LoggerFactory.getLogger(AvatarUtil.class);

  public static void write(BufferedImage image, File file) throws IOException {
    if (file.getName().endsWith(".png")) {
      writePNG(image, file);
    }
    if (file.getName().endsWith(".jpg") || file.getName().endsWith(".jpeg")) {
      writeJPG(image, file);
    }
  }

  public static BufferedImage read(File file) throws IOException {
    return ImageIO.read(file);
  }

  public static byte[] toBytes(BufferedImage image) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, "PNG", out);
    return out.toByteArray();
  }

  private static void writeJPG(BufferedImage image, File file) throws IOException {
    FileOutputStream fileOutputStream = null;
    try {
      long writeDuration = System.currentTimeMillis();
      fileOutputStream = new FileOutputStream(file);
      BufferedOutputStream imageOutputStream = new BufferedOutputStream(fileOutputStream);
      ImageIO.write(image, "JPG", imageOutputStream);
      imageOutputStream.close();
      long duration = System.currentTimeMillis() - writeDuration;
      LOG.info("Writing \"" + file.getAbsolutePath() + "\" took " + duration + "ms.");
    } finally {
      if (fileOutputStream != null) {
        fileOutputStream.close();
      }
    }
  }

  private static void writePNG(BufferedImage image, File file) throws IOException {
    FileOutputStream fileOutputStream = null;
    try {
      long writeDuration = System.currentTimeMillis();
      fileOutputStream = new FileOutputStream(file);
      BufferedOutputStream imageOutputStream = new BufferedOutputStream(fileOutputStream);
      ImageIO.write(image, "PNG", imageOutputStream);
      imageOutputStream.close();
      long duration = System.currentTimeMillis() - writeDuration;
      LOG.info("Writing " + file.getAbsolutePath() + " took " + duration + "ms.");
    } finally {
      if (fileOutputStream != null) {
        fileOutputStream.close();
      }
    }
  }
}
