package de.mephisto.vpin.server.components.facades;

import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.server.components.Component;
import de.mephisto.vpin.server.components.ComponentRepository;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class DllVersionComponentTest {
  private static final String FREEZY = "Universal DmdDevice.dll for Visual PinMAME";

  @TempDir
  private Path folder;

  @Mock
  private VPinMameService vPinMameService;

  @Mock
  private ComponentRepository componentRepository;

  @InjectMocks
  private VPinMAMEComponent vpinmame;

  @InjectMocks
  private FreezyComponent freezy;

  @InjectMocks
  private FlexDMDComponent flexDMD;

  @BeforeEach
  void setUp() {
    lenient().when(vPinMameService.getMameFolder()).thenReturn(folder.toFile());
  }

  @ParameterizedTest
  @CsvSource({
      "3.7.0.1262.22e78fd, v3.7.0-1262-22e78fd",
      "3.6.0.1227.ecd032e, v3.6.0-1227-ecd032e",
      "3.5, v3.5-217-bd54096",
      "3.4, v3.4-336-cb9701e",
      "3.3b, 3.3b",
      "3.2,"})
  void vpinmame(String productVersion, String tag) throws IOException {
    writeDll(folder, "VPinMAME64.dll", "Visual PinMAME", productVersion);
    assertEquals(tag, vpinmame.getInstalledReleaseTag());
  }

  @ParameterizedTest
  @CsvSource({"3.0.0, v3.0.0", "2.2.0-BETA2, v2.2.0-BETA2"})
  void freezy(String productVersion, String tag) throws IOException {
    writeDll(folder, "DmdDevice64.dll", FREEZY, productVersion);
    assertEquals(tag, freezy.getInstalledReleaseTag());
  }

  @ParameterizedTest
  @CsvSource({"1.9.1.0, 1.9.1", "0.1.6.0,"})
  void flexDMD(String productVersion, String tag) throws IOException {
    writeDll(folder, "FlexDMD.dll", "FlexDMD", productVersion);
    assertEquals(tag, flexDMD.getInstalledReleaseTag());
    assertNull(flexDMD.getDifferingReleaseTag32Bit());
  }

  @Test
  void differing32BitVersion() throws IOException {
    writeDll(folder, "DmdDevice.dll", FREEZY, "2.3.1");
    assertEquals("v2.3.1", freezy.getInstalledReleaseTag());
    assertNull(freezy.getDifferingReleaseTag32Bit());

    writeDll(folder, "DmdDevice64.dll", FREEZY, "3.0.0");
    assertEquals("v3.0.0", freezy.getInstalledReleaseTag());
    assertEquals("v2.3.1", freezy.getDifferingReleaseTag32Bit());

    // the changed file is read again
    writeDll(folder, "DmdDevice.dll", FREEZY, "3.0.0");
    assertNull(freezy.getDifferingReleaseTag32Bit());
  }

  @Test
  void dllOfOtherVendor() throws IOException {
    writeDll(folder, "DmdDevice.dll", FREEZY, "2.3.1");
    writeDll(folder, "DmdDevice64.dll", "PIN2DMD", "3.0.0");
    assertNull(freezy.getInstalledReleaseTag());
    assertNull(freezy.getDifferingReleaseTag32Bit());
  }

  @Test
  void missingOrInvalidDll() throws IOException {
    assertNull(vpinmame.getInstalledReleaseTag());
    Files.writeString(folder.resolve("VPinMAME64.dll"), "no version");
    assertNull(vpinmame.getInstalledReleaseTag());

    when(vPinMameService.getMameFolder()).thenReturn(null);
    assertNull(vpinmame.getInstalledReleaseTag());
  }

  @Test
  void targetFolderOverride(@TempDir Path other) throws IOException {
    writeDll(folder, "FlexDMD.dll", "FlexDMD", "1.8.0.0");
    writeDll(other, "FlexDMD.dll", "FlexDMD", "1.9.1.0");
    Component component = new Component();
    component.setTargetFolder(other.toString());
    when(componentRepository.findByType(ComponentType.flexdmd)).thenReturn(Optional.of(component));
    assertEquals("1.9.1", flexDMD.getInstalledReleaseTag());
  }

  /**
   * The version resource follows an embedded DLL with another version.
   */
  private static void writeDll(Path folder, String name, String productName, String productVersion) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.writeBytes(string("ProductName", "Embedded"));
    out.writeBytes(string("ProductVersion", "9.9.9.0"));
    out.writeBytes(string("ProductName", productName));
    out.writeBytes(string("ProductVersion", productVersion));
    File file = folder.resolve(name).toFile();
    long lastModified = file.lastModified();
    Files.write(file.toPath(), out.toByteArray());
    if (lastModified > 0) {
      assertTrue(file.setLastModified(lastModified + 2000));
    }
  }

  private static byte[] string(String key, String value) {
    byte[] keyBytes = (key + "\0").getBytes(StandardCharsets.UTF_16LE);
    byte[] valueBytes = (value + "\0").getBytes(StandardCharsets.UTF_16LE);
    int valueStart = (6 + keyBytes.length + 3) / 4 * 4;
    ByteBuffer buffer = ByteBuffer.allocate((valueStart + valueBytes.length + 3) / 4 * 4).order(ByteOrder.LITTLE_ENDIAN);
    buffer.putShort((short) (valueStart + valueBytes.length)).putShort((short) (value.length() + 1)).putShort((short) 1);
    buffer.put(keyBytes).position(valueStart).put(valueBytes);
    return buffer.array();
  }
}
