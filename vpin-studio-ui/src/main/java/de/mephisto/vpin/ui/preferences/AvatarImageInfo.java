package de.mephisto.vpin.ui.preferences;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.util.Iterator;
import java.util.Locale;

/**
 * The details of an avatar image, read from the image data and not from its file name or mime type.
 */
public record AvatarImageInfo(@NonNull String format, int width, int height, long size) {
  private final static Logger LOG = LoggerFactory.getLogger(AvatarImageInfo.class);

  /**
   * @return null if there is no data or if it is not a supported image
   */
  @Nullable
  public static AvatarImageInfo read(byte @Nullable [] data) {
    if (data == null || data.length == 0) {
      return null;
    }
    try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) {
        LOG.warn("The avatar has an unknown image format.");
        return null;
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(in);
        return new AvatarImageInfo(reader.getFormatName().toUpperCase(Locale.ROOT), reader.getWidth(0), reader.getHeight(0), data.length);
      }
      finally {
        reader.dispose();
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to read avatar details: {}", e.getMessage());
      return null;
    }
  }

  @NonNull
  public String fileExtension() {
    return "JPEG".equals(format) ? "jpg" : format.toLowerCase(Locale.ROOT);
  }
}
