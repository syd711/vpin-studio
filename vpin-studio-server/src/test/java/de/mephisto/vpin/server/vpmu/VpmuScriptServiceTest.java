package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.vpmu.VpmuScriptUpdate;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class VpmuScriptServiceTest {
  private static final Charset ANSI = Charset.forName("windows-1252");
  private static final String NEW_START = "Set Controller = CreateObject(\"VPMU.Controller\") : Controller.GameName = cGameName";
  private static final String HEAD = "Option Explicit ' für alle\r\nConst cGameName = \"jaws_102h\"\r\nOn Error Resume Next\r\n"
      + "ExecuteGlobal GetTextFile(\"controller.vbs\")\r\nOn Error Goto 0\r\n";
  private static final String OLD = HEAD + "\tLoadVPMALT \"\", \"spike2.vbs\", 3.61 ' VPMU\r\nSub Table1_Init\r\nEnd Sub\r\n";

  @TempDir
  Path tempDir;

  private final VpmuScriptService service = new VpmuScriptService();
  private final Game game = mock(Game.class);
  private Path script;

  @BeforeEach
  void setUp() throws Exception {
    script = tempDir.resolve("Jaws.vbs");
    Path vpx = Files.writeString(tempDir.resolve("Jaws.vpx"), "table");
    when(game.getId()).thenReturn(1);
    when(game.getRom()).thenReturn("jaws_102h");
    when(game.isVpxGame()).thenReturn(true);
    when(game.getGameFile()).thenReturn(vpx.toFile());
    when(game.getVBSFile()).thenReturn(script.toFile());
    when(game.getEffectiveVBSFile()).thenReturn(script.toFile());
  }

  @Test
  void convertsTheOldStart() {
    assertThat(VpmuScriptService.convert(OLD)).isEqualTo(HEAD + "\t" + NEW_START
        + " ' VPin Studio: was LoadVPMALT \"\", \"spike2.vbs\", 3.61 ' VPMU\r\nSub Table1_Init\r\nEnd Sub\r\n");
    assertThat(VpmuScriptService.convert(HEAD.replace("\r", "") + "Call LoadVPMALT(\"\", \"CGC.VBS\", 3.61)")).contains("\n" + NEW_START);
  }

  @Test
  void otherScriptsAreNotChanged() {
    // the name of the game, the functions of the controller.vbs or a simple call is missing
    assertThat(VpmuScriptService.convert(OLD.replace("Const cGameName", "'Const cGameName"))).isNull();
    assertThat(VpmuScriptService.convert(OLD.replace("controller.vbs", "other.vbs"))).isNull();
    assertThat(VpmuScriptService.convert(OLD.replace("\tLoadVPMALT", "If a Then LoadVPMALT"))).isNull();
    assertThat(VpmuScriptService.convert(OLD + "LoadVPMALT \"\", \"cgc.vbs\", 3.61\r\n")).isNull();
    assertThat(VpmuScriptService.convert(OLD.replace("spike2.vbs", "WPC.VBS"))).isNull();
  }

  @Test
  void findsTheOldStart() {
    assertThat(VpmuScriptService.findOldScript(OLD)).isEqualTo("spike2.vbs");
    assertThat(VpmuScriptService.findOldScript(OLD.replace("\tLoadVPMALT", "If a Then LoadVPMALT"))).isEqualTo("spike2.vbs");
    assertThat(VpmuScriptService.findOldScript(OLD.replace("\tLoadVPMALT", "\t'LoadVPMALT"))).isNull();
    assertThat(VpmuScriptService.findOldScript(OLD.replace("spike2.vbs", "S11.VBS"))).isNull();
    assertThat(VpmuScriptService.findOldScript(VpmuScriptService.convert(OLD))).isNull();
  }

  @Test
  void updatesTheScriptFile() throws Exception {
    Files.write(script, OLD.getBytes(ANSI));
    assertThat(service.getOldScript(game)).isEqualTo("spike2.vbs");

    VpmuScriptUpdate update = service.updateScript(game);
    assertThat(update.scriptFile()).isEqualTo(script.toFile().getAbsolutePath());
    // the encoding is kept
    assertThat(Files.readAllBytes(script)).isEqualTo(VpmuScriptService.convert(OLD).getBytes(ANSI));
    assertThat(Path.of(update.backupFile())).hasBinaryContent(OLD.getBytes(ANSI));
    assertThat(game.getGameFile()).hasContent("table");
    assertThat(service.getOldScript(game)).isNull();

    byte[] updated = Files.readAllBytes(script);
    assertThatThrownBy(() -> service.updateScript(game)).isInstanceOf(IllegalArgumentException.class);
    assertThat(script).hasBinaryContent(updated);
    assertThat(tempDir.toFile().list()).hasSize(3);
  }

  @Test
  void otherRoms() throws Exception {
    Files.write(script, OLD.getBytes(ANSI));
    when(game.getRom()).thenReturn("mm_109c");
    assertThat(service.getOldScript(game)).isNull();
  }
}
