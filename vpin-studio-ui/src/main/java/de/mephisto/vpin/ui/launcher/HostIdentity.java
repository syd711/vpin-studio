package de.mephisto.vpin.ui.launcher;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Locale;

/**
 * Resolves a host name to an identity that is the same for every name of a machine,
 * so that a cabinet reached via hostname, IP or localhost is recognized as one.
 */
public class HostIdentity {

  /**
   * Identity of every address that belongs to this PC (localhost, own LAN addresses).
   */
  public static final String LOCAL = "local";

  /**
   * @return the address of the host, {@link #LOCAL} for every address of this PC.
   * May block for a DNS lookup, never call it on the FX thread.
   */
  public static String resolve(String host) {
    try {
      InetAddress address = InetAddress.getByName(host);
      if (address.isLoopbackAddress() || address.isAnyLocalAddress() || NetworkInterface.getByInetAddress(address) != null) {
        return LOCAL;
      }
      return address.getHostAddress();
    }
    catch (Exception e) {
      return fallback(host);
    }
  }

  /**
   * @return the identity of the host without any lookup, for hosts that could not be resolved in time.
   */
  public static String fallback(String host) {
    String identity = host.trim().toLowerCase(Locale.ROOT);
    return "localhost".equals(identity) || "127.0.0.1".equals(identity) ? LOCAL : identity;
  }
}
