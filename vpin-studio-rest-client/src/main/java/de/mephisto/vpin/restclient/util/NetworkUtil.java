package de.mephisto.vpin.restclient.util;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URI;

public class NetworkUtil {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());


  public static String getMacAddress() {
    try {
      InetAddress localHost = InetAddress.getLocalHost();
      NetworkInterface ni = NetworkInterface.getByInetAddress(localHost);
      byte[] hardwareAddress = ni.getHardwareAddress();

      String[] hexadecimal = new String[hardwareAddress.length];
      for (int i = 0; i < hardwareAddress.length; i++) {
        hexadecimal[i] = String.format("%02X", hardwareAddress[i]);
      }
      return String.join("-", hexadecimal);
    }
    catch (Exception e) {
      LOG.error("Failed to read hardware address: {}", e.getMessage());
    }
    return null;
  }

  /**
   * @return the MAC address of the network adapter bound to the given local address, formatted as
   * "AA:BB:CC:DD:EE:FF", or null for loopback addresses or if it cannot be determined.
   */
  @Nullable
  public static String getMacAddress(@Nullable String localAddress) {
    if (StringUtils.isEmpty(localAddress)) {
      return null;
    }
    try {
      InetAddress address = InetAddress.getByName(localAddress);
      if (address.isLoopbackAddress() || address.isAnyLocalAddress()) {
        return null;
      }
      NetworkInterface ni = NetworkInterface.getByInetAddress(address);
      byte[] hardwareAddress = ni != null ? ni.getHardwareAddress() : null;
      if (hardwareAddress == null || hardwareAddress.length != 6) {
        return null;
      }
      String[] hexadecimal = new String[hardwareAddress.length];
      for (int i = 0; i < hardwareAddress.length; i++) {
        hexadecimal[i] = String.format("%02X", hardwareAddress[i]);
      }
      return String.join(":", hexadecimal);
    }
    catch (Exception e) {
      LOG.warn("Failed to read hardware address of {}: {}", localAddress, e.getMessage());
    }
    return null;
  }

  public static boolean isValidUrl(@Nullable String url) {
    if (StringUtils.isEmpty(url)) {
      return false;
    }
    try {
      new URI(url).toURL();
    }
    catch (Exception e) {
      return false;
    }
    return true;
  }
}
