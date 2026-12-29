package de.mephisto.vpin.server.pinvol;

import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;

/**
 * Sends the messages PinVol (Ltek) understands ("reload", "quit", "table start", "table end") to the mailslot of PinVol.
 * The original PinVol has the same mailslot, but ignores them.
 */
class PinVolMailslot {
  private final static Logger LOG = LoggerFactory.getLogger(PinVolMailslot.class);

  static final String PINVOL = "\\\\.\\mailslot\\Pinscape.PinVol";

  private PinVolMailslot() {
  }

  /**
   * @return false if nobody listens on the mailslot. There is no answer, so true does not mean that the message has been
   * processed.
   */
  static boolean send(@NonNull String mailslot, @NonNull String message) {
    try {
      WinNT.HANDLE handle = Kernel32.INSTANCE.CreateFile(mailslot, WinNT.GENERIC_WRITE, WinNT.FILE_SHARE_READ, null,
          WinNT.OPEN_EXISTING, WinNT.FILE_ATTRIBUTE_NORMAL, null);
      if (handle == null || WinBase.INVALID_HANDLE_VALUE.equals(handle)) {
        LOG.info("PinVol does not listen, message \"{}\" was not sent.", message);
        return false;
      }
      try {
        byte[] data = message.getBytes(StandardCharsets.UTF_16LE);
        IntByReference written = new IntByReference();
        return Kernel32.INSTANCE.WriteFile(handle, data, data.length, written, null) && written.getValue() == data.length;
      }
      finally {
        Kernel32.INSTANCE.CloseHandle(handle);
      }
    }
    catch (Exception | LinkageError e) {
      LOG.warn("Failed to send the message \"{}\" to PinVol: {}", message, e.getMessage());
      return false;
    }
  }
}
