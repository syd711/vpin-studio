package de.mephisto.vpin.ui;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ResourceBundle;
import java.util.concurrent.ThreadLocalRandom;

public class SplashScreenController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(SplashScreenController.class);

  public final static int FACT_COUNT = 62;

  /**
   * Number of splash pictures in resources/de/mephisto/vpin/ui/splash/ (splash-1.jpg … splash-N.jpg), 800x534 with the
   * dark top/bottom fade already applied. Photos © Stefan Ulrich.
   */
  public final static int IMAGE_COUNT = 16;

  /**
   * @return the resource path (relative to this class) of a randomly picked splash picture
   */
  public static String randomImage() {
    return "splash/splash-" + ThreadLocalRandom.current().nextInt(1, IMAGE_COUNT + 1) + ".jpg";
  }

  @FXML
  private ImageView splashImage;

  @FXML
  private Label versionLabel;

  @FXML
  private Label factLabel;

  @FXML
  private Label statusLabel;

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    versionLabel.setText(Studio.getVersion());
    factLabel.setText("");
    try {
      int i = ThreadLocalRandom.current().nextInt(1, FACT_COUNT + 1);
      String fact = resources.getString("studio.splash.fact." + i);
      factLabel.setText("\"" + fact + "\"");
    }
    catch (Exception e) {
      LOG.error("Splash screen init failed: {}", e.getMessage(), e);
    }
  }

  public void setImage(Image image) {
    splashImage.setImage(image);
  }

  public void setStatus(String status) {
    Platform.runLater(() -> {
      statusLabel.setText(status);
    });
  }
}
