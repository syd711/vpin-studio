package de.mephisto.vpin.server.doftester;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the real session script with a stub of the DOF COM object, no hardware is involved.
 */
@EnabledOnOs(OS.WINDOWS)
public class DOFTestSessionTest {
  private static final String POWERSHELL = System.getenv("WINDIR") + "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe";

  private static final String STUB = """
      using System; using System.IO;
      namespace DirectOutputCom { public class ComObject {
        static void Log(string s) { File.AppendAllText(Path.ChangeExtension(typeof(ComObject).Assembly.Location, "log"), s + "\\n"); }
        public void Init(string host, string table, string rom) {
          Console.WriteLine("driver output");
          if (rom == "broken") throw new Exception("no cabinet");
          Log("Init " + rom);
        }
        public void UpdateNamedTableElement(string name, int value) {
          Log(name + "=" + value);
          if (name == "S99" && value > 0) throw new Exception("output failed");
        }
        public void Finish() { Log("Finish"); }
      } }
      """;

  // the DLL stays locked until the process has exited, so no @TempDir
  private File dll;

  @BeforeEach
  public void setUp() throws Exception {
    Path folder = Files.createTempDirectory("dof-test-stub");
    dll = folder.resolve("stub.dll").toFile();
    Path source = Files.writeString(folder.resolve("stub.cs"), STUB);
    Process process = new ProcessBuilder(POWERSHELL, "-NoProfile", "-Command",
        "Add-Type -TypeDefinition (Get-Content '" + source + "' -Raw) -OutputAssembly '" + dll + "' -OutputType Library").inheritIO().start();
    assertThat(process.waitFor()).isZero();
  }

  @Test
  public void testSession() throws Exception {
    DOFTestSession session = DOFTestSession.start(POWERSHELL, dll, "afm");
    session.fire(new DOFTrigger(Map.of("S7", 255), false), 10);
    session.close();

    assertThat(session.isAlive()).isFalse();
    assertThat(readLog()).containsExactly("Init afm", "S7=255", "S7=0", "Finish");
  }

  @Test
  public void testOutputIsSwitchedOffOnError() throws Exception {
    DOFTestSession session = DOFTestSession.start(POWERSHELL, dll, "afm");
    assertThatThrownBy(() -> session.fire(new DOFTrigger(Map.of("S99", 255), false), 10))
        .isInstanceOf(IOException.class).hasMessageContaining("output failed");
    session.close();

    assertThat(readLog()).containsExactly("Init afm", "S99=255", "S99=0", "Finish");
  }

  @Test
  public void testOutputIsSwitchedOffWhenClosedDuringTest() throws Exception {
    DOFTestSession session = DOFTestSession.start(POWERSHELL, dll, "afm");
    Thread test = Thread.ofVirtual().start(() -> {
      try {
        session.fire(new DOFTrigger(Map.of("S7", 255), false), 1500);
      }
      catch (IOException e) {
        throw new IllegalStateException(e);
      }
    });
    Thread.sleep(500);
    session.close();
    test.join();

    assertThat(readLog()).containsExactly("Init afm", "S7=255", "S7=0", "Finish");
  }

  @Test
  public void testFailedStart() {
    assertThatThrownBy(() -> DOFTestSession.start(POWERSHELL, dll, "broken"))
        .isInstanceOf(IOException.class).hasMessageContaining("no cabinet");
  }

  private List<String> readLog() throws IOException {
    return Files.readAllLines(new File(dll.getParentFile(), "stub.log").toPath());
  }
}
