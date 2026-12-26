package de.mephisto.vpin.commons;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.W32APIOptions;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

/**
 * The names SDL 3 gives the displays on Windows (SDL {@code WIN_GetDisplayNameVista}): the name of the monitor from its
 * EDID, or the one of its driver (e.g. "Generic PnP Monitor") if it has none. VPX 10.9 identifies the displays with them.
 */
final class SdlDisplayNames {
  private final static Logger LOG = LoggerFactory.getLogger(SdlDisplayNames.class);

  private static final int QDC_ONLY_ACTIVE_PATHS = 2;
  private static final int GET_SOURCE_NAME = 1;
  private static final int GET_TARGET_NAME = 2;

  // sizes and offsets of the structs in wingdi.h, they are the same for 32 and 64 bit
  private static final int PATH_INFO_SIZE = 72;
  private static final int PATH_SOURCE_OFFSET = 0;
  private static final int PATH_TARGET_OFFSET = 20;
  private static final int MODE_INFO_SIZE = 64;
  private static final int SOURCE_NAME_SIZE = 84;
  private static final int SOURCE_GDI_NAME_OFFSET = 20;
  private static final int TARGET_NAME_SIZE = 420;
  private static final int TARGET_FRIENDLY_NAME_OFFSET = 36;
  private static final int DISPLAY_DEVICE_SIZE = 840;
  private static final int DISPLAY_DEVICE_STRING_OFFSET = 68;

  interface DisplayConfig extends Library {
    DisplayConfig INSTANCE = Native.load("user32", DisplayConfig.class, W32APIOptions.UNICODE_OPTIONS);

    int GetDisplayConfigBufferSizes(int flags, IntByReference paths, IntByReference modes);

    int QueryDisplayConfig(int flags, IntByReference pathCount, Pointer paths, IntByReference modeCount, Pointer modes, Pointer topology);

    int DisplayConfigGetDeviceInfo(Pointer packet);

    boolean EnumDisplayDevices(String device, int index, Pointer displayDevice, int flags);
  }

  private SdlDisplayNames() {
  }

  /**
   * @return the names by the device names (\\.\DISPLAYx), empty if they can't be read
   */
  @NonNull
  static Map<String, String> read() {
    Map<String, String> result = new HashMap<>();
    try {
      IntByReference pathCount = new IntByReference();
      IntByReference modeCount = new IntByReference();
      int rc = DisplayConfig.INSTANCE.GetDisplayConfigBufferSizes(QDC_ONLY_ACTIVE_PATHS, pathCount, modeCount);
      if (rc != 0 || pathCount.getValue() == 0) {
        LOG.warn("No display paths available, error code {}", rc);
        return result;
      }
      Memory paths = new Memory((long) pathCount.getValue() * PATH_INFO_SIZE);
      Memory modes = new Memory(Math.max(1L, modeCount.getValue()) * MODE_INFO_SIZE);
      rc = DisplayConfig.INSTANCE.QueryDisplayConfig(QDC_ONLY_ACTIVE_PATHS, pathCount, paths, modeCount, modes, null);
      if (rc != 0) {
        LOG.warn("Reading the display paths failed, error code {}", rc);
        return result;
      }
      for (int i = 0; i < pathCount.getValue(); i++) {
        long path = (long) i * PATH_INFO_SIZE;
        String device = getName(paths, path + PATH_SOURCE_OFFSET, GET_SOURCE_NAME, SOURCE_NAME_SIZE, SOURCE_GDI_NAME_OFFSET);
        // like SDL: the first path wins if a desktop is duplicated to several monitors
        if (device == null || result.containsKey(device)) {
          continue;
        }
        String name = getName(paths, path + PATH_TARGET_OFFSET, GET_TARGET_NAME, TARGET_NAME_SIZE, TARGET_FRIENDLY_NAME_OFFSET);
        if (name == null) {
          name = getDriverName(device);
        }
        if (name != null) {
          result.put(device, name);
        }
      }
    }
    catch (Exception | LinkageError e) {
      LOG.warn("Reading the display names failed: {}", e.getMessage());
    }
    return result;
  }

  /**
   * @param endpoint the offset of the source or target of a path, both start with the adapter (8 bytes) and the id
   */
  @Nullable
  private static String getName(@NonNull Memory paths, long endpoint, int type, int size, int nameOffset) {
    Memory packet = new Memory(size);
    packet.clear();
    packet.setInt(0, type);
    packet.setInt(4, size);
    packet.setLong(8, paths.getLong(endpoint));
    packet.setInt(16, paths.getInt(endpoint + 8));
    if (DisplayConfig.INSTANCE.DisplayConfigGetDeviceInfo(packet) != 0) {
      return null;
    }
    String name = packet.getWideString(nameOffset);
    return name.isEmpty() ? null : name;
  }

  @Nullable
  private static String getDriverName(@NonNull String device) {
    Memory displayDevice = new Memory(DISPLAY_DEVICE_SIZE);
    displayDevice.clear();
    displayDevice.setInt(0, DISPLAY_DEVICE_SIZE);
    if (!DisplayConfig.INSTANCE.EnumDisplayDevices(device, 0, displayDevice, 0)) {
      return null;
    }
    String name = displayDevice.getWideString(DISPLAY_DEVICE_STRING_OFFSET);
    return name.isEmpty() ? null : name;
  }
}
