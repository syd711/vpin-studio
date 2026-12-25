package de.mephisto.vpin.server.frontend.popper;

import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

class PinUPConnectorDisplayTest {
  private static final String INI = "[INFO]\r\nScreenXPos=1\r\nScreenYPos=2\r\nScreenWidth=3\r\nScreenHeight=4\r\nScreenRotation=90\r\n"
      + "[INFO1]\r\nScreenXPos=10\r\nScreenYPos=20\r\nScreenWidth=30\r\nScreenHeight=40\r\n[POPPERCONFIG]\r\nThemeName=Cyan Dusk\r\n";

  @TempDir
  private File folder;
  private File ini;

  private final PinUPConnector connector = new PinUPConnector() {
    @Override
    public File getInstallationFolder() {
      return folder;
    }
  };

  @BeforeEach
  void setUp() throws IOException {
    ini = new File(folder, "PinUpPlayer.ini");
    Files.writeString(ini.toPath(), INI);
  }

  private FrontendPlayerDisplay topper() {
    FrontendPlayerDisplay display = connector.getFrontendPlayerDisplays().stream()
        .filter(d -> "INFO".equals(d.getTechnicalName())).findFirst().orElseThrow();
    display.setX(-100);
    display.setY(200);
    display.setWidth(300);
    display.setHeight(400);
    return display;
  }

  @Test
  void update_onlyChangesTheSectionOfTheScreen() throws IOException {
    connector.updateFrontendPlayerDisplay(topper(), new MonitorInfo(), false);

    assertThat(Files.readString(ini.toPath())).isEqualTo(INI.replace("ScreenXPos=1\r", "ScreenXPos=-100\r")
        .replace("ScreenYPos=2\r", "ScreenYPos=200\r").replace("ScreenWidth=3\r", "ScreenWidth=300\r").replace("ScreenHeight=4\r", "ScreenHeight=400\r"));
    assertThat(Files.readString(new File(folder, "PinUpPlayer.ini.studio.bak").toPath())).isEqualTo(INI);
  }
}
