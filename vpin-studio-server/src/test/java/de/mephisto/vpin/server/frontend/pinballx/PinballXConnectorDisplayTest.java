package de.mephisto.vpin.server.frontend.pinballx;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PinballXConnectorDisplayTest {
  private static final String INI = "[Display]\r\nwindowx=5\r\nwindowy=6\r\nwindowwidth=360\r\nwindowheight=640\r\nRotate=90\r\n"
      + "[BackGlass]\r\nEnabled=True\r\nMonitor=0\r\nx=1\r\ny=2\r\nwidth=300\r\nheight=200\r\n";

  @TempDir
  private File folder;
  private File ini;

  private final PinballXConnector connector = new PinballXConnector() {
    @Override
    public File getInstallationFolder() {
      return folder;
    }

    @Override
    List<Rectangle> getMonitorBounds(String section) {
      Rectangle primary = new Rectangle(0, 0, 3840, 2160);
      Rectangle second = new Rectangle(3840, 0, 1920, 1080);
      // the playfield uses the monitors sorted by their position
      return "Display".equals(section) ? List.of(primary, second) : List.of(second, primary);
    }
  };

  @BeforeEach
  void setUp() throws IOException {
    ini = new File(folder, "Config/PinballX.ini");
    Files.createDirectories(ini.getParentFile().toPath());
    // with BOM
    Files.write(ini.toPath(), INI.getBytes(StandardCharsets.UTF_16));
  }

  private static MonitorInfo monitor(int x, int width, int height) {
    MonitorInfo monitor = new MonitorInfo();
    monitor.setX(x);
    monitor.setWidth(width);
    monitor.setHeight(height);
    monitor.setScaling(1);
    return monitor;
  }

  private FrontendPlayerDisplay display(String section) {
    return connector.getFrontendPlayerDisplays().stream().filter(d -> section.equals(d.getTechnicalName())).findFirst().orElseThrow();
  }

  private void update(String section, int x, int y, int width, int height, MonitorInfo monitor, boolean fullscreen) throws IOException {
    FrontendPlayerDisplay display = display(section);
    display.setX(x);
    display.setY(y);
    display.setWidth(width);
    display.setHeight(height);
    connector.updateFrontendPlayerDisplay(display, monitor, fullscreen);
  }

  @Test
  void backglass_isMovedToTheOtherMonitor() throws IOException {
    assertThat(display("BackGlass").toString()).isEqualTo("BackGlass [3841/2 - 300x200]");
    update("BackGlass", 100, 50, 800, 600, monitor(0, 3840, 2160), false);

    byte[] bytes = Files.readAllBytes(ini.toPath());
    assertThat(bytes).startsWith(0xFE, 0xFF);
    assertThat(new String(bytes, StandardCharsets.UTF_16)).isEqualTo(INI.replace("Monitor=0", "Monitor=1").replace("\nx=1", "\nx=100")
        .replace("\ny=2", "\ny=50").replace("\nwidth=300", "\nwidth=800").replace("\nheight=200", "\nheight=600"));
    assertThat(display("BackGlass").toString()).isEqualTo("BackGlass [100/50 - 800x600]");
  }

  @Test
  void playfield_windowedAndFullscreen() throws IOException {
    // no "Windowed" key
    assertThat(display("Display").getEditing().isFullscreen()).isTrue();

    update("Display", 3850, 20, 800, 600, monitor(3840, 1920, 1080), false);
    assertThat(new String(Files.readAllBytes(ini.toPath()), StandardCharsets.UTF_16)).contains("\r\nMonitor=1\r\nWindowed=True\r\n");
    assertThat(display("Display").toString()).isEqualTo("PlayField [3850/20 - 800x600]");
    assertThat(display("Display").getEditing().isFullscreen()).isFalse();

    update("Display", 0, 0, 3840, 2160, monitor(0, 3840, 2160), true);
    assertThat(display("Display").toString()).isEqualTo("PlayField [0/0 - 3840x2160]");
    assertThat(display("Display").getEditing().isFullscreen()).isTrue();
  }
}
