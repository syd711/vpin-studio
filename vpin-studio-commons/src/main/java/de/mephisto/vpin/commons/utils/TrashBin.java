package de.mephisto.vpin.commons.utils;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.io.File;
import java.lang.invoke.MethodHandles;

public class TrashBin {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * Without a trash bin {@link #moveTo(File)} deletes the file.
   */
  public static boolean isSupported() {
    return Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH);
  }

  public static boolean moveTo(@Nullable File file) {
    if (file != null) {
      if (isSupported()) {
        if (!Desktop.getDesktop().moveToTrash(file)) {
          LOG.error("Failed moving file to trash: " + file.getAbsolutePath());
          return false;
        }

      }
      else {
        if (!file.delete()) {
          LOG.error("Failed fallback deletion of trash bin file: " + file.getAbsolutePath());
          return false;
        }
      }
    }
    return true;
  }
}
