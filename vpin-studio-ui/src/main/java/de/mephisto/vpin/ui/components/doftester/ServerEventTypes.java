package de.mephisto.vpin.ui.components.doftester;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.doftester.ServerEventType;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * Display texts of the server events that fire custom DOF events.
 */
public class ServerEventTypes {

  public static String getLabel(@Nullable ServerEventType type) {
    return type == null ? "-" : Messages.get("components.doftester.server_event." + type.name().toLowerCase(Locale.ROOT));
  }

  public static String getDescription(@Nullable ServerEventType type) {
    return type == null ? "" : Messages.get("components.doftester.server_event." + type.name().toLowerCase(Locale.ROOT) + ".hint");
  }
}
