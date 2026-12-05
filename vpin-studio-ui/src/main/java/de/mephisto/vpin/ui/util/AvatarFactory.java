package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.commons.fx.UIDefaults;
import de.mephisto.vpin.ui.Studio;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

import java.io.InputStream;

public class AvatarFactory {

  public static ImageView create(InputStream in) {
    return create(in, UIDefaults.DEFAULT_AVATARSIZE);
  }

  public static ImageView create(InputStream in, double size) {
    if (in == null) {
      in = Studio.class.getResourceAsStream("avatar-blank.png");
    }

    return create(new Image(in), size);
  }

  /**
   * @param image the avatar, the blank avatar if null
   */
  public static ImageView create(Image image, double size) {
    if (image == null) {
      image = new Image(Studio.class.getResourceAsStream("avatar-blank.png"));
    }
    ImageView imageView = new ImageView(image);
    imageView.setFitWidth(size);
    imageView.setPreserveRatio(true);
    imageView.setSmooth(true);

    Rectangle clip = new Rectangle();
    clip.setWidth(size);
    clip.setHeight(size);

    clip.setArcHeight(size);
    clip.setArcWidth(size);
    clip.setStroke(Color.web(ThemeColors.WHITE));
    clip.setStrokeWidth(0);
    imageView.setClip(clip);
    return imageView;
  }
}
