package de.mephisto.vpin.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServerPortInitializerTest {

  @Test
  public void testParsePort() {
    assertEquals(8090, ServerPortInitializer.parsePort(" 8090 "));
    assertEquals(-1, ServerPortInitializer.parsePort(null));
    assertEquals(-1, ServerPortInitializer.parsePort("abc"));
  }

  @Test
  @EnabledOnOs(OS.WINDOWS)
  public void testScriptsGetThePort(@TempDir Path folder) throws IOException {
    Path launch = folder.resolve("emulator-launch.bat");
    Files.writeString(launch, "REM mine\r\ncurl -X POST --data-urlencode \"table=%~1\" http://localhost:8089/service/gameLaunch");

    ServerUpdatePreProcessing.updateFrontendScripts(folder.toFile(), 8090);

    assertEquals("REM mine\r\ncurl -X POST --data-urlencode \"table=%~1\" http://localhost:8090/service/gameLaunch", Files.readString(launch));
    assertTrue(Files.readString(folder.resolve("emulator-exit.bat")).endsWith(" http://localhost:8090/service/gameExit"));
    assertTrue(Files.readString(folder.resolve("frontend-launch.bat")).endsWith(" http://localhost:8090/service/frontendLaunch"));
  }
}
