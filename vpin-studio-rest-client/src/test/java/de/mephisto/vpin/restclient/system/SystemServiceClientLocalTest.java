package de.mephisto.vpin.restclient.system;

import org.junit.jupiter.api.Test;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class SystemServiceClientLocalTest {

  @Test
  public void loopbackIsLocal() {
    assertTrue(SystemServiceClient.isLocalUrl("http://localhost:8089/"));
    assertTrue(SystemServiceClient.isLocalUrl("http://127.0.0.1:8089/"));
  }

  @Test
  public void ownNetworkAddressIsLocal() throws Exception {
    Optional<InetAddress> own = Collections.list(NetworkInterface.getNetworkInterfaces()).stream()
        .flatMap(n -> Collections.list(n.getInetAddresses()).stream())
        .filter(a -> a instanceof Inet4Address && !a.isLoopbackAddress())
        .findFirst();
    assumeTrue(own.isPresent(), "no network address");
    assertTrue(SystemServiceClient.isLocalUrl("http://" + own.get().getHostAddress() + ":8089/"));
  }

  @Test
  public void otherAddressIsNotLocal() {
    // TEST-NET-1, never assigned to a machine
    assertFalse(SystemServiceClient.isLocalUrl("http://192.0.2.1:8089/"));
  }
}
