package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.restclient.frontend.ScreenMode;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ScreenEntry {
  private final static Logger LOG = LoggerFactory.getLogger(ScreenEntry.class);

  private CSVRecord record;

  public ScreenEntry(@NonNull CSVRecord record) {
    this.record = record;
  }

  public String getPlayList() {
    return record.get(2);
  }

  public String getScreenDes() {
    return record.get(1);
  }

  public int getScreenNum() {
    try {
      return Integer.parseInt(record.get(0));
    }
    catch (Exception e) {
      return -1;
    }
  }

  public boolean isTransparent() {
    try {
      String transparency = record.get(4);
      if (StringUtils.isEmpty(transparency) || transparency.equals("0")) {
        return false;
      }
      return transparency.trim().equals("1");
    }
    catch (Exception e) {
      LOG.warn("Invalid transparency value: {}", e.getMessage());
      return false;
    }
  }

  @Nullable
  public ScreenMode getScreenMode() {
    try {
      String screenMode = record.get(5);
      if (StringUtils.isEmpty(screenMode) || screenMode.equals("0")) {
        return ScreenMode.off;
      }

      if (screenMode.equals("Off") || screenMode.equals("On") || screenMode.equals("Show")) {
        screenMode = screenMode.toLowerCase();
      }

      return ScreenMode.valueOf(screenMode);
    }
    catch (Exception e) {
      LOG.warn("Invalid screen mode: {}", e.getMessage());
      return null;
    }
  }

  public String getPlayFile() {
    return record.get(3);
  }

  /**
   * The screen this one is positioned on ({@code CustomPos} "source screen, x, y, w, h", column 8), as the PUP plugin of
   * VPX 10.9 reads it: sources from 99 on (overlay, absolute placement) and the screen itself position nothing.
   *
   * @return the source screen number, null if the screen has no position on another screen
   */
  @Nullable
  public Integer getCustomPosSource() {
    if (record.size() <= 7 || StringUtils.isBlank(record.get(7))) {
      return null;
    }
    try {
      int source = (int) Math.round(Double.parseDouble(StringUtils.substringBefore(record.get(7), ",").trim()));
      return source >= 0 && source < 99 && source != getScreenNum() ? source : null;
    }
    catch (NumberFormatException e) {
      return null;
    }
  }
}
