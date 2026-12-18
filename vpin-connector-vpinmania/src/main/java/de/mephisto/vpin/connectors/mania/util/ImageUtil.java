package de.mephisto.vpin.connectors.mania.util;

import org.imgscalr.Scalr;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

public class ImageUtil {
  private final static Logger LOG = LoggerFactory.getLogger(ImageUtil.class);

  @SuppressWarnings("unused")
  public static BufferedImage loadImage(File file) throws IOException {
    if (!file.exists()) {
      throw new FileNotFoundException("File not found " + file.getAbsolutePath());
    }
    try {
      return ImageIO.read(file);
    } catch (IOException e) {
      LOG.error("Failed to read " + file.getAbsolutePath() + ": " + e.getMessage(), e);
      throw e;
    }
  }

  public static BufferedImage resizeImage(BufferedImage originalImage, int targetWidth) {
    return Scalr.resize(originalImage, Scalr.Method.QUALITY, Scalr.Mode.AUTOMATIC, targetWidth, Scalr.OP_ANTIALIAS);
  }
}
