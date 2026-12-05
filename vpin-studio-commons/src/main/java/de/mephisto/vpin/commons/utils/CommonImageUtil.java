package de.mephisto.vpin.commons.utils;

import boofcv.alg.filter.blur.BlurImageOps;
import boofcv.io.image.ConvertBufferedImage;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.ImageType;
import boofcv.struct.image.Planar;
import de.mephisto.vpin.commons.fx.ServerFX;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import org.imgscalr.Scalr;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import javax.imageio.ImageIO;
import org.apache.commons.io.FilenameUtils;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.invoke.MethodHandles;


public class CommonImageUtil {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  public static Image setClippedImage(ImageView imageView, int radius) {
    javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle(
        imageView.getFitWidth(), imageView.getFitHeight()
    );
    clip.setArcWidth(radius);
    clip.setArcHeight(radius);
    imageView.setClip(clip);

    // snapshot the rounded image.
    SnapshotParameters parameters = new SnapshotParameters();
    parameters.setFill(javafx.scene.paint.Color.TRANSPARENT);
    WritableImage clipped = imageView.snapshot(parameters, null);

    // remove the rounding clip so that our effect can show through.
    imageView.setClip(null);

    // store the rounded image in the imageView.
    imageView.setImage(clipped);
    return clipped;
  }

  /**
   * 500x500 avatar frame: the ring spans 34..473 px, its inner circle 68..431 px on both axes.
   * The transparent padding around the ring is cropped, so the frame fills the avatar.
   */
  private static final String AVATAR_BLANK = "pausemenu/avatar-blank.png";
  private static final int AVATAR_BLANK_CROP_OFFSET = 34;
  private static final int AVATAR_BLANK_CROP_SIZE = 440;
  private static final int AVATAR_INNER_MARGIN = 68 - AVATAR_BLANK_CROP_OFFSET;
  private static final int AVATAR_INNER_SIZE = 364;

  /**
   * @return the cropped 440x440 avatar frame
   */
  private static BufferedImage loadAvatarBlank() throws IOException {
    BufferedImage blank = ImageIO.read(ServerFX.class.getResourceAsStream(AVATAR_BLANK));
    BufferedImage image = new BufferedImage(AVATAR_BLANK_CROP_SIZE, AVATAR_BLANK_CROP_SIZE, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = image.createGraphics();
    g.drawImage(blank, -AVATAR_BLANK_CROP_OFFSET, -AVATAR_BLANK_CROP_OFFSET, null);
    g.dispose();
    return image;
  }

  /**
   * Draws the picture into the inner circle of the avatar frame.
   */
  private static Image createPictureAvatar(Image fxImage) throws IOException {
    BufferedImage image = loadAvatarBlank();
    Graphics2D g = (Graphics2D) image.getGraphics();
    setRendingHints(g);

    int margin = AVATAR_INNER_MARGIN;
    BufferedImage avatarImage = SwingFXUtils.fromFXImage(fxImage, null);
    avatarImage = resizeImage(avatarImage, AVATAR_INNER_SIZE, AVATAR_INNER_SIZE);
    int width = avatarImage.getWidth();
    g.setClip(new Ellipse2D.Float(margin, margin, width, width));
    g.drawImage(avatarImage, margin, margin, width, width, null);

    return SwingFXUtils.toFXImage(image, null);
  }

  public static Image createAvatar(String initials) {
    try {
      // the initials are drawn into the inner circle of the frame
      BufferedImage image = loadAvatarBlank();
      Graphics2D g = (Graphics2D) image.getGraphics();
      setRendingHints(g);

      int fontSize = (int) (AVATAR_INNER_SIZE * 0.41);
      int maxTextWidth = (int) (AVATAR_INNER_SIZE * 0.85);
      g.setFont(new Font("System", Font.BOLD, fontSize));
      while (g.getFontMetrics().stringWidth(initials) > maxTextWidth && fontSize > 10) {
        fontSize -= 4;
        g.setFont(new Font("System", Font.BOLD, fontSize));
      }
      g.setColor(Color.BLACK);

      FontMetrics metrics = g.getFontMetrics();
      int center = AVATAR_INNER_MARGIN + AVATAR_INNER_SIZE / 2;
      int y = center + (metrics.getAscent() - metrics.getDescent()) / 2;
      int x = center - metrics.stringWidth(initials) / 2;
      g.drawString(initials, x, y);


      return SwingFXUtils.toFXImage(image, null);
    } catch (IOException e) {
      LOG.error("Failed to generate avatar image: " + e.getMessage(), e);
    }
    return null;
  }

  public static Image createAvatarFromBytes(byte[] data) {
    try {
      return createPictureAvatar(new Image(new ByteArrayInputStream(data)));
    } catch (Exception e) {
      LOG.error("Failed to generate avatar image: " + e.getMessage(), e);
    }
    return null;
  }

  public static Image createAvatarFromUrl(String url) {
    try {
      return createPictureAvatar(new Image(url));
    } catch (Exception e) {
      LOG.error("Failed to generate avatar image: " + e.getMessage(), e);
    }
    return null;
  }

  /**
   * Enables the anti aliasing for fonts
   */
  public static void setRendingHints(Graphics g) {
    Graphics2D g2d = (Graphics2D) g;
    g2d.setRenderingHint(
        RenderingHints.KEY_TEXT_ANTIALIASING,
        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g2d.setRenderingHint(
        RenderingHints.KEY_ANTIALIASING,
        RenderingHints.VALUE_ANTIALIAS_ON);
  }

  @SuppressWarnings("unused")
  public static BufferedImage loadBackground(File file) throws Exception {
    if (!file.exists()) {
      throw new FileNotFoundException("File not found " + file.getAbsolutePath());
    }
    return ImageIO.read(file);
  }

  @SuppressWarnings("unused")
  public static BufferedImage rotateLeft(BufferedImage image) {
    GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
    GraphicsDevice gd = ge.getDefaultScreenDevice();
    GraphicsConfiguration gc = gd.getDefaultConfiguration();
    return create(image, -Math.PI / 2, gc);
  }

  @SuppressWarnings("unused")
  public static BufferedImage rotateRight(BufferedImage image) {
    GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
    GraphicsDevice gd = ge.getDefaultScreenDevice();
    GraphicsConfiguration gc = gd.getDefaultConfiguration();
    return create(image, Math.PI / 2, gc);
  }

  private static BufferedImage create(BufferedImage image, double angle, GraphicsConfiguration gc) {
    double sin = Math.abs(Math.sin(angle)), cos = Math.abs(Math.cos(angle));
    int w = image.getWidth(), h = image.getHeight();
    int neww = (int) Math.floor(w * cos + h * sin), newh = (int) Math.floor(h
        * cos + w * sin);
    int transparency = image.getColorModel().getTransparency();
    BufferedImage result = gc.createCompatibleImage(neww, newh, transparency);
    Graphics2D g = result.createGraphics();
    g.translate((neww - w) / 2, (newh - h) / 2);
    g.rotate(angle, w / 2, h / 2);
    g.drawRenderedImage(image, null);
    return result;
  }

  @SuppressWarnings("unused")
  public static void setDefaultColor(Graphics g, String fontColor) {
    Color decode = Color.decode(fontColor);
    g.setColor(decode);
    setRendingHints(g);
  }

  @SuppressWarnings("unused")
  public static void applyAlphaComposites(BufferedImage image, float alphaWhite, float alphaBlack) {
    Graphics g = image.getGraphics();
    int imageWidth = image.getWidth();
    int imageHeight = image.getHeight();

    if (alphaWhite > 0) {
      float value = alphaWhite / 100;
      Graphics2D g2d = (Graphics2D) g.create();
      g2d.setColor(Color.WHITE);
      Rectangle rect = new Rectangle(0, 0, imageWidth, imageHeight);
      g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, value));
      g2d.fill(rect);
      g2d.dispose();
    }

    if (alphaBlack > 0) {
      float value = alphaBlack / 100;
      Graphics2D g2d = (Graphics2D) g.create();
      g2d.setColor(Color.BLACK);
      Rectangle rect = new Rectangle(0, 0, imageWidth, imageHeight);
      g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, value));
      g2d.fill(rect);
      g2d.dispose();
    }
  }

  @SuppressWarnings("unused")
  public static void drawBorder(BufferedImage image, int strokeWidth) {
    if (strokeWidth > 0) {
      Graphics2D graphics = (Graphics2D) image.getGraphics();
      graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      graphics.setStroke(new BasicStroke(strokeWidth));
      int width = image.getWidth();
      int height = image.getHeight();

      graphics.setColor(Color.WHITE);
      graphics.drawRect(strokeWidth / 2, strokeWidth / 2, width - strokeWidth, height - strokeWidth);
    }
  }

  public static BufferedImage resizeImage(BufferedImage originalImage, int targetWidth, int targetHeight) {
    return Scalr.resize(originalImage, Scalr.Method.QUALITY, Scalr.Mode.AUTOMATIC, targetWidth, targetHeight, Scalr.OP_ANTIALIAS);
  }

  public static BufferedImage crop(BufferedImage image, int xRatio, int yRatio) {
    int width = image.getWidth();
    int height = image.getHeight();

    int targetWidth = width;
    int targetHeight = width / xRatio * yRatio;
    if (targetHeight > height) {
      targetWidth = image.getHeight() / yRatio * xRatio;
      targetHeight = height;
    }

    int x = 0;
    int y = 0;
    if (targetWidth < width) {
      x = (width / 2) - (targetWidth / 2);
    }

    return image.getSubimage(x, y, targetWidth, targetHeight);
  }

  @SuppressWarnings("unused")
  public static BufferedImage blurImage(BufferedImage originalImage, int radius) {
      Planar<GrayF32> input = ConvertBufferedImage.convertFrom(originalImage, true, ImageType.pl(3, GrayF32.class));
      Planar<GrayF32> output = input.createSameShape();
      BlurImageOps.gaussian(input, output, -1, radius, null);
      return ConvertBufferedImage.convertTo(output, null, true);
  }

  public static void write(BufferedImage image, File file) throws IOException {
    if (file.getName().endsWith(".png")) {
      writePNG(image, file);
    }
    if (file.getName().endsWith(".jpg") || file.getName().endsWith(".jpeg")) {
      writeJPG(image, file);
    }
  }

  private static void writeJPG(BufferedImage image, File file) throws IOException {
    long writeDuration = System.currentTimeMillis();
    BufferedOutputStream imageOutputStream = new BufferedOutputStream(new FileOutputStream(file));
    ImageIO.write(image, "JPG", imageOutputStream);
    imageOutputStream.close();
    long duration = System.currentTimeMillis() - writeDuration;
    LOG.info("Writing " + file.getAbsolutePath() + " took " + duration + "ms.");
  }

  private static void writePNG(BufferedImage image, File file) throws IOException {
    long writeDuration = System.currentTimeMillis();
    BufferedOutputStream imageOutputStream = new BufferedOutputStream(new FileOutputStream(file));
    ImageIO.write(image, "PNG", imageOutputStream);
    imageOutputStream.close();
    long duration = System.currentTimeMillis() - writeDuration;
    LOG.info("Writing " + file.getAbsolutePath() + " took " + duration + "ms.");
  }

    /**
     * Returns {@code true} if {@code bytes} begins with a WebP file header
     * ({@code RIFF} at offset 0, {@code WEBP} at offset 8).
     */
    private static boolean isWebP(byte[] bytes) {
        return bytes.length >= 12
                && bytes[0]  == (byte) 'R'
                && bytes[1]  == (byte) 'I'
                && bytes[2]  == (byte) 'F'
                && bytes[3]  == (byte) 'F'
                && bytes[8]  == (byte) 'W'
                && bytes[9]  == (byte) 'E'
                && bytes[10] == (byte) 'B'
                && bytes[11] == (byte) 'P';
    }

    public static File convertWebPToPngIfNeeded(File file) {
        try {
            byte[] header = new byte[12];
            try (FileInputStream fis = new FileInputStream(file)) {
                if (fis.read(header) < 12 || !isWebP(header)) {
                    return file;
                }
            }
            LOG.info("Detected WebP content in {}, converting to PNG", file.getAbsolutePath());
            BufferedImage image = ImageIO.read(file);
            if (image == null) {
                LOG.error("WebP decode returned null for file: {}", file.getAbsolutePath());
                return file;
            }

            // If the file has a .webp extension, write to a new .png file and delete the original
            File target = file;
            if (FilenameUtils.getExtension(file.getName()).equalsIgnoreCase("webp")) {
                target = new File(file.getParentFile(), FilenameUtils.getBaseName(file.getName()) + ".png");
            }

            ImageIO.write(image, "PNG", target);

            if (!target.equals(file) && !file.delete()) {
                LOG.warn("Failed to delete original WebP file: {}", file.getAbsolutePath());
            }

            LOG.info("Converted WebP to PNG: {}", target.getAbsolutePath());
            return target;
        } catch (Exception e) {
            LOG.error("Failed to convert WebP file {}: {}", file.getAbsolutePath(), e.getMessage(), e);
            return file;
        }
    }
}
