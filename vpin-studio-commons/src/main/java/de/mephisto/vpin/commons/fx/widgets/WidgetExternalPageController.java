package de.mephisto.vpin.commons.fx.widgets;

import de.mephisto.vpin.commons.fx.ServerFX;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.layout.StackPane;
import javafx.scene.web.WebView;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ResourceBundle;

public class WidgetExternalPageController extends WidgetController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private WebView webView;

  @FXML
  private StackPane viewStack;

  public WidgetExternalPageController() {
  }


  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    webView.setZoom(0.5);
    webView.getEngine().setUserStyleSheetLocation(ServerFX.class.getResource("web-style.css").toString());
  }

  /**
   * Loads the page, a URL without a scheme is loaded as https.
   */
  public void load(String pageUrl) {
    String normalized = normalizeUrl(pageUrl);
    if (normalized == null) {
      LOG.info("No external page URL set for the overlay.");
      return;
    }
    LOG.info("Loading external overlay page {}", normalized);
    webView.getEngine().load(normalized);
  }

  /**
   * Unloads the page, otherwise media on it keeps playing while the overlay is hidden.
   */
  public void dispose() {
    webView.getEngine().load("about:blank");
  }

  static String normalizeUrl(String pageUrl) {
    if (StringUtils.isBlank(pageUrl)) {
      return null;
    }
    String url = pageUrl.trim();
    //"host:port/path" has no scheme, so only "scheme://" and the scheme-only forms count
    if (!url.matches("(?i)^[a-z][a-z0-9+.-]*://.*") && !url.matches("(?i)^(about|data|file):.*")) {
      url = "https://" + url;
    }
    return url;
  }
}
