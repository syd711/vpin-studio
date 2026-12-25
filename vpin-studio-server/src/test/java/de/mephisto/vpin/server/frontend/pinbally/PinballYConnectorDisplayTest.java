package de.mephisto.vpin.server.frontend.pinbally;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PinballYConnectorDisplayTest {
  private static final String SETTINGS = "\uFEFF# PlayfieldWindow.Position = comment\r\n[no section]\r\nPlayfieldWindow.Position = 583,13,1666,758\r\n"
      + "PlayfieldWindow.FullScreen = 0\r\nPlayfieldWindow.Maximized = 1\r\nDMDWindow.Position = -5,565,577,765\r\nDMDWindow.Visible = 1\r\n"
      + "TopperWindow.Visible = 1\r\n";

  @TempDir
  private File folder;
  private File file;

  private final PinballYConnector connector = new PinballYConnector() {
    @Override
    public File getInstallationFolder() {
      return folder;
    }

    @Override
    List<Rectangle> getMonitorBounds() {
      return List.of(new Rectangle(0, 0, 1920, 1080), new Rectangle(1920, 0, 1920, 1080));
    }
  };

  @BeforeEach
  void setUp() throws IOException {
    file = new File(folder, "Settings.txt");
    Files.writeString(file.toPath(), SETTINGS);
  }

  private FrontendPlayerDisplay display(String window) {
    return connector.getFrontendPlayerDisplays().stream().filter(d -> window.equals(d.getTechnicalName())).findFirst().orElseThrow();
  }

  private void update(String window, int x, int y, int width, int height, boolean fullscreen) throws IOException {
    FrontendPlayerDisplay display = display(window);
    display.setX(x);
    display.setY(y);
    display.setWidth(width);
    display.setHeight(height);
    connector.updateFrontendPlayerDisplay(display, new MonitorInfo(), fullscreen);
  }

  @Test
  void displays_partlyOffscreenAndWithoutPosition() {
    // the topper has no position yet
    assertThat(connector.getFrontendPlayerDisplays()).extracting(FrontendPlayerDisplay::toString)
        .containsExactly("PlayField [583/13 - 1083x745]", "DMD [-5/565 - 582x200]");
  }

  @Test
  void update_onlyChangesTheWindow() throws IOException {
    update("PlayfieldWindow", 100, 50, 800, 600, false);
    assertThat(Files.readString(file.toPath())).isEqualTo(SETTINGS.replace("583,13,1666,758", "100,50,900,650").replace("Maximized = 1", "Maximized = 0"));
    assertThat(Files.readString(new File(folder, "Settings.txt.studio.bak").toPath())).isEqualTo(SETTINGS);
  }

  @Test
  void update_fullscreenOnTheOtherMonitor() throws IOException {
    update("DMDWindow", 1920, 0, 1920, 1080, true);
    assertThat(Files.readString(file.toPath())).contains("DMDWindow.Position = 1920,0,3840,1080\r\n").endsWith("DMDWindow.FullScreen = 1\r\n");
    assertThat(display("DMDWindow").getEditing().isFullscreen()).isTrue();
    assertThat(display("DMDWindow").toString()).isEqualTo("DMD [1920/0 - 1920x1080]");
  }
}
