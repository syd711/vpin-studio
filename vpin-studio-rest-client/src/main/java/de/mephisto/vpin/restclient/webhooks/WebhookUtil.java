package de.mephisto.vpin.restclient.webhooks;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import java.net.URI;

public class WebhookUtil {

  /**
   * A webhook endpoint must be an absolute http or https URL with a host.
   */
  public static boolean isValidEndpoint(@Nullable String url) {
    if (StringUtils.isBlank(url)) {
      return false;
    }
    try {
      URI uri = new URI(url.trim());
      String scheme = uri.getScheme();
      return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) && !StringUtils.isEmpty(uri.getHost());
    }
    catch (Exception e) {
      return false;
    }
  }

  /**
   * Webhook URLs often contain tokens, so only scheme, host and port are written to logs.
   */
  public static String maskUrl(@Nullable String url) {
    if (StringUtils.isBlank(url)) {
      return "<none>";
    }
    try {
      URI uri = new URI(url.trim());
      if (uri.getHost() == null) {
        return "<invalid url>";
      }
      return uri.getScheme() + "://" + uri.getHost() + (uri.getPort() != -1 ? ":" + uri.getPort() : "") + "/***";
    }
    catch (Exception e) {
      return "<invalid url>";
    }
  }
}
