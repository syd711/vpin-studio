package de.mephisto.vpin.commons.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConnectionPropertiesTest {

  @TempDir
  Path tempDir;

  private File file() {
    return tempDir.resolve("config/connection.properties").toFile();
  }

  @Test
  void readingDoesNotWriteTheFile() throws Exception {
    File file = file();
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), "connection1.ip=192.168.1.10\n");

    new ConnectionProperties(file).getConnections();

    assertEquals("connection1.ip=192.168.1.10\n", Files.readString(file.toPath()));
  }

  @Test
  void outdatedInstanceKeepsMacAddressStoredByAnotherInstance() {
    File file = file();
    ConnectionProperties first = new ConnectionProperties(file);
    first.upsertConnection("192.168.1.10", "Cab", "", ConnectionEntry.ConnectionType.CREATED);

    // created before the MAC address is known, e.g. the launcher or the startup check
    ConnectionProperties outdated = new ConnectionProperties(file);
    assertTrue(new ConnectionProperties(file).updateMacAddress("192.168.1.10", "AA:BB:CC:DD:EE:FF"));

    // reads and writes of the outdated instance must not remove it
    List<ConnectionEntry> connections = outdated.getConnections();
    assertEquals(1, connections.size());
    assertEquals("AA:BB:CC:DD:EE:FF", connections.get(0).getMacAddress());
    outdated.updateName("192.168.1.10", "Cabinet");
    outdated.upsertConnection("192.168.1.10", "Cabinet", "", ConnectionEntry.ConnectionType.DISCOVERED);

    ConnectionEntry entry = new ConnectionProperties(file).getConnections().get(0);
    assertEquals("AA:BB:CC:DD:EE:FF", entry.getMacAddress());
    assertEquals("Cabinet", entry.getName());
  }

  @Test
  void removedConnectionsStayRemovedForOtherInstances() {
    File file = file();
    ConnectionProperties a = new ConnectionProperties(file);
    a.upsertConnection("192.168.1.10", "Cab", "AA:BB:CC:DD:EE:FF", ConnectionEntry.ConnectionType.CREATED);
    ConnectionProperties b = new ConnectionProperties(file);

    a.removeConnection("192.168.1.10");
    b.updateName("192.168.1.10", "Other");

    assertTrue(new ConnectionProperties(file).getConnections().isEmpty());
  }
}
