package de.mephisto.vpin.server;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

import java.io.File;

import static de.mephisto.vpin.commons.SystemInfo.RESOURCES;

/**
 * Publishes the port of the server ("server.port") as "studio.server.port", which SystemUtil#getPort() reads for the curl
 * calls in the scripts of the frontends and for the REST clients inside the server. Runs before any bean is created.
 */
public class ServerPortInitializer implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {
  private final static Logger LOG = LoggerFactory.getLogger(ServerPortInitializer.class);

  static final String CLIENT_PORT_PROPERTY = "studio.server.port";

  @Override
  public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
    int port = parsePort(event.getEnvironment().getProperty("server.port"));
    if (port > 0) {
      System.setProperty(CLIENT_PORT_PROPERTY, String.valueOf(port));
      ServerUpdatePreProcessing.updateFrontendScripts(new File(RESOURCES, "scripts/"), port);
    }
  }

  /**
   * @return the port, or -1 if there is no fixed one
   */
  static int parsePort(String value) {
    try {
      return StringUtils.isBlank(value) ? -1 : Integer.parseInt(value.trim());
    }
    catch (NumberFormatException e) {
      LOG.warn("Invalid server port \"{}\"", value);
      return -1;
    }
  }
}
