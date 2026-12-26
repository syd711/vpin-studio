package de.mephisto.vpin.commons.utils.media;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class ImageViewer extends AssetMediaPlayer {
    private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private ImageView imageView;

  public void render(String url,  @Nullable VPinScreen screen, boolean invertPlayfield) {
    disposed = false;
    setLoading();
      JFXFuture.supplyAsync(() -> new Image(url)).thenAcceptLater(i -> {
        if (disposed) {
          return;
        }
        if (i.isError()) {
          // a 404, e.g. media that was deleted while the list was loaded
          if (i.getException() instanceof java.io.FileNotFoundException) {
            LOG.warn("Image not found: {}", i.getException().getMessage());
            setCenter(new Label(Messages.get("dialog.no_media_found")));
          }
          else {
            LOG.error("Image failed to load: {}", i.getException().getMessage(), i.getException());
            setCenter(getErrorLabel());
          }
            return;
        }
      renderImage(i, screen, invertPlayfield);
    });
  }

  private void renderImage(@NonNull Image image, @Nullable VPinScreen screen, boolean invertPlayfield) {
    this.imageView = new ImageView(image);
    setCenter(imageView);
    imageView.setPreserveRatio(true);

    if (mediaOptions == null || mediaOptions.isAutoRotate()) {
      boolean rotated = false;
      if (VPinScreen.PlayField.equals(screen)) {
        if (image.getWidth() > image.getHeight()) {
          imageView.setRotate(90 + (invertPlayfield ? 180 : 0));
          rotated = true;
        }
      }
      else if (VPinScreen.Loading.equals(screen)) {
        if (image.getWidth() > image.getHeight()) {
          imageView.setRotate(90);
          rotated = true;
        }
      }
      setRotated(rotated);
    }
  }

  public void scaleForTemplate(ImageView cardPreview) {
    if (imageView != null) {
      imageView.setPreserveRatio(false);
      imageView.setFitWidth(cardPreview.getFitWidth());
      imageView.setFitHeight(cardPreview.getFitWidth() / 16 * 9);
    }
  }

  @Override
  public void disposeMedia() {
    super.disposeMedia();
    if (imageView != null) {
      imageView.setImage(null);
    }
  }
}
