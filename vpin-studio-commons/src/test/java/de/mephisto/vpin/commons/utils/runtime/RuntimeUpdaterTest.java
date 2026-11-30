package de.mephisto.vpin.commons.utils.runtime;

import de.mephisto.vpin.restclient.system.RuntimeInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class RuntimeUpdaterTest {

  @Test
  public void testParseDistroVersion() {
    assertEquals("25.34.17", RuntimeUpdater.parseDistroVersion("Zulu25.34+17-CA"));
    assertEquals("25.38.201", RuntimeUpdater.parseDistroVersion("Zulu25.38+201-CA"));
    assertEquals("25.34.17", RuntimeUpdater.parseDistroVersion("25.34.17"));
    assertNull(RuntimeUpdater.parseDistroVersion("Oracle Corporation"));
    assertNull(RuntimeUpdater.parseDistroVersion(null));
  }

  @Test
  public void testCompareVersions() {
    assertTrue(RuntimeUpdater.compareVersions("25.38.201", "25.34.17") > 0);
    assertTrue(RuntimeUpdater.compareVersions("25.34.17", "25.38.201") < 0);
    assertTrue(RuntimeUpdater.compareVersions("26.28.1", "25.38.201") > 0);
    assertEquals(0, RuntimeUpdater.compareVersions("25.34.17", "25.34.17.0"));
    assertTrue(RuntimeUpdater.compareVersions("25.34.17.1", "25.34.17") > 0);
    assertTrue(RuntimeUpdater.compareVersions(null, "25.34.17") < 0);
  }

  /**
   * The bundled manifest is complete: every platform has a URL, a sha256 and a size.
   */
  @Test
  public void testBundledManifest() {
    RuntimeManifest manifest = RuntimeUpdater.loadBundledManifest();
    assertNotNull(manifest);
    assertNotNull(manifest.getDistroVersion());
    assertNotNull(manifest.getJavaVersion());
    assertTrue(RuntimeUpdater.compareVersions(manifest.getDistroVersion(), manifest.getMinimumDistroVersion()) >= 0,
        "distroVersion must not be below minimumDistroVersion");

    for (String platform : List.of(RuntimeManifest.WINDOWS_X64, RuntimeManifest.LINUX_X64, RuntimeManifest.MACOS_X64, RuntimeManifest.MACOS_AARCH64)) {
      RuntimeManifest.Platform entry = manifest.getPlatform(platform);
      assertNotNull(entry, platform);
      assertTrue(entry.getUrl().startsWith("https://"), platform);
      assertTrue(entry.getSha256().matches("[0-9a-f]{64}"), platform);
      assertTrue(entry.getSize() > 0, platform);
      assertTrue(entry.getArchiveName().endsWith(platform.startsWith("windows") ? ".zip" : ".tar.gz"), platform);
    }
  }

  @Test
  public void testArchiveName() {
    RuntimeManifest.Platform platform = new RuntimeManifest.Platform();
    platform.setUrl("https://cdn.azul.com/zulu/bin/zulu25.34.17-ca-fx-jre25.0.3-win_x64.zip?x=1");
    assertEquals("zulu25.34.17-ca-fx-jre25.0.3-win_x64.zip", platform.getArchiveName());
  }

  /**
   * Running from the IDE / Maven: the JDK is not the bundled runtime, so it is never updated.
   */
  @Test
  public void testDevelopmentRuntimeIsNotManaged() {
    RuntimeManifest manifest = new RuntimeManifest();
    manifest.setDistroVersion("99.0.0");
    manifest.setMinimumDistroVersion("99.0.0");
    RuntimeInfo info = RuntimeUpdater.getRuntimeInfo(manifest);
    assertFalse(info.isManaged());
    assertNotNull(info.getUnmanagedReason());
    assertFalse(info.isUpdateAvailable());
    assertFalse(info.isUpdateRequired());
    assertFalse(RuntimeUpdater.stage(manifest));
  }
}
