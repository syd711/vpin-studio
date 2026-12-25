package de.mephisto.vpin.server.achievements.spike;

import java.io.IOException;
import java.util.zip.ZipInputStream;

/** Byte-generated test containers with invented counters/scores, not ROMs or cabinet saves. */
final class SpikeTestFixtures {
  private SpikeTestFixtures() {
  }

  static byte[] read(String rom, String name) {
    var resource = SpikeTestFixtures.class.getResourceAsStream("/achievements/spike/synthetic-saves.zip");
    if (resource == null) {
      throw new AssertionError("Missing synthetic SPIKE test resource");
    }
    String path = rom + "/" + name + ".nv";
    try (var zip = new ZipInputStream(resource)) {
      for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (entry.getName().equals(path)) {
          return zip.readAllBytes();
        }
      }
    }
    catch (IOException e) {
      throw new AssertionError("Invalid synthetic SPIKE test resource", e);
    }
    throw new AssertionError("Missing synthetic fixture: " + path);
  }
}
