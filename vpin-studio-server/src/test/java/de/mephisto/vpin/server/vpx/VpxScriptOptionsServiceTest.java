package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.TableScriptOption;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class VpxScriptOptionsServiceTest {

  @Mock
  private GameService gameService;
  @Mock
  private VPXService vpxService;
  @Mock
  private VpxSettingsService vpxSettingsService;

  @InjectMocks
  private VpxScriptOptionsService service;

  @TempDir
  Path tempDir;

  private static final String SCRIPT_TWO_OPTIONS =
      "Dim Ball\n" +
      "Ball.Option(\"PhysicsMultiplier\", 0.0, 3.0, 0.5, 1.0, 0, Array(\"Low\", \"Normal\", \"High\"))\n" +
      "Ball.Option(\"TableSounds\", 0.0, 1.0, 1.0, 1.0, 1)\n";

  // ---- parseOptions ----

  @Test
  void parseOptions_parsesCorrectCount() {
    List<TableScriptOption> opts = service.parseOptions(SCRIPT_TWO_OPTIONS);
    assertThat(opts).hasSize(2);
  }

  @Test
  void parseOptions_setsCorrectNumericValues() {
    List<TableScriptOption> opts = service.parseOptions(SCRIPT_TWO_OPTIONS);
    TableScriptOption opt = opts.stream()
        .filter(o -> o.getName().equals("PhysicsMultiplier"))
        .findFirst().orElseThrow();

    assertThat(opt.getMinValue()).isEqualTo(0.0);
    assertThat(opt.getMaxValue()).isEqualTo(3.0);
    assertThat(opt.getStep()).isEqualTo(0.5);
    assertThat(opt.getDefaultValue()).isEqualTo(1.0);
    assertThat(opt.getUnit()).isEqualTo(0);
  }

  @Test
  void parseOptions_populatesLiteralOptionsArray() {
    List<TableScriptOption> opts = service.parseOptions(SCRIPT_TWO_OPTIONS);
    TableScriptOption opt = opts.stream()
        .filter(o -> o.getName().equals("PhysicsMultiplier"))
        .findFirst().orElseThrow();

    assertThat(opt.getLiteralOptions()).containsExactly("Low", "Normal", "High");
  }

  @Test
  void parseOptions_optionWithNoArrayHasEmptyLiterals() {
    List<TableScriptOption> opts = service.parseOptions(SCRIPT_TWO_OPTIONS);
    TableScriptOption opt = opts.stream()
        .filter(o -> o.getName().equals("TableSounds"))
        .findFirst().orElseThrow();

    assertThat(opt.getLiteralOptions()).isEmpty();
    assertThat(opt.getUnit()).isEqualTo(1);
  }

  @Test
  void parseOptions_deduplicatesCaseInsensitive() {
    String script = "Ball.Option(\"MyOpt\", 0, 1, 1, 0, 0)\n" +
        "Ball.Option(\"myopt\", 0, 2, 1, 0, 0)\n";

    List<TableScriptOption> opts = service.parseOptions(script);

    assertThat(opts).hasSize(1);
  }

  @Test
  void parseOptions_returnsSortedByName() {
    String script =
        "Ball.Option(\"Zebra\", 0, 1, 1, 0, 0)\n" +
        "Ball.Option(\"Alpha\", 0, 1, 1, 0, 0)\n" +
        "Ball.Option(\"Middle\", 0, 1, 1, 0, 0)\n";

    List<TableScriptOption> opts = service.parseOptions(script);

    assertThat(opts).extracting(TableScriptOption::getName)
        .containsExactly("Alpha", "Middle", "Zebra");
  }

  @Test
  void parseOptions_returnsEmptyListForBlankScript() {
    assertThat(service.parseOptions("")).isEmpty();
    assertThat(service.parseOptions("   \n  ")).isEmpty();
  }

  @Test
  void parseOptions_defaultValuePopulatedAsCurrentValue() {
    String script = "Ball.Option(\"Volume\", 0.0, 1.0, 0.1, 0.7, 0)\n";

    List<TableScriptOption> opts = service.parseOptions(script);

    assertThat(opts).hasSize(1);
    assertThat(opts.get(0).getCurrentValue()).isEqualTo(0.7);
  }

  // ---- getOptions ----

  @Test
  void getOptions_returnsEmptyListForUnknownGame() {
    when(gameService.getGame(99)).thenReturn(null);

    assertThat(service.getOptions(99)).isEmpty();
  }

  @Test
  void getOptions_returnsEmptyListWhenGameFileDoesNotExist() {
    Game game = mock(Game.class);
    File nonExistent = new File(tempDir.toFile(), "missing.vpx");
    when(gameService.getGame(1)).thenReturn(game);
    when(game.getGameFile()).thenReturn(nonExistent);

    assertThat(service.getOptions(1)).isEmpty();
  }

  // ---- ini format of the VPX versions ----

  private static final String INI_SCRIPT = "Table1.Option(\"VR Room (New)\", 0, 3, 1, 0, 0, Array(\"Off\", \"A\", \"B\", \"C\"))\n" +
      "Table1.Option(\"Glass\", 0, 1, 1, 0, 0, Array(\"On\", \"Off\"))\n" +
      "Table1.Option(\"Rails\", 0, 1, 1, 0, 0, Array(\"Hide\", \"Show\"))\n" +
      "Table1.Option(\"Angle\", 0, 45, 0.25, 10, 2)\n";

  private Game optionsGame(String version) throws Exception {
    File table = new File(tempDir.toFile(), "Table/Test.vpx");
    table.getParentFile().mkdirs();
    java.nio.file.Files.writeString(table.toPath(), "x");
    de.mephisto.vpin.server.games.GameEmulator emulator = mock(de.mephisto.vpin.server.games.GameEmulator.class);
    lenient().when(emulator.isVpxEmulator()).thenReturn(true);
    lenient().when(emulator.getEmulatorVersion()).thenReturn(version);
    Game game = new Game();
    game.setEmulator(emulator);
    game.setGameFile(table);
    game.setGameFileName("Test.vpx");
    when(gameService.getGame(1)).thenReturn(game);
    when(vpxService.getScript(game)).thenReturn(INI_SCRIPT);
    return game;
  }

  private void save(String name, double value) {
    List<TableScriptOption> options = service.getOptions(1);
    options.stream().filter(o -> o.getName().equals(name)).findFirst().orElseThrow().setCurrentValue(value);
    assertThat(service.saveOptions(1, options)).isTrue();
  }

  private double value(String name) {
    return service.getOptions(1).stream().filter(o -> o.getName().equals(name)).findFirst().orElseThrow().getCurrentValue();
  }

  private java.util.Map<String, String> section(File ini) throws Exception {
    return de.mephisto.vpin.server.achievements.scoreserver.VpxIni.readValues(ini).get("tableoption");
  }

  @Test
  void vpx109_usesOptionIdsIntegersAndLogicalToggles() throws Exception {
    optionsGame("10.9.0.7468");
    save("VR Room (New)", 2);
    save("Glass", 1);
    save("Rails", 1);
    save("Angle", 12.5);

    java.util.Map<String, String> section = section(new File(tempDir.toFile(), "Table/Test.ini"));
    // "Glass" is Array("On", "Off"): the second value is "Off"
    assertThat(section).containsOnly(java.util.Map.entry("vr_room__new_", "2"), java.util.Map.entry("glass", "0"),
        java.util.Map.entry("rails", "1"), java.util.Map.entry("angle", "12.500000"));
    assertThat(value("VR Room (New)")).isEqualTo(2);
    assertThat(value("Glass")).isEqualTo(1);
    assertThat(value("Rails")).isEqualTo(1);
    assertThat(value("Angle")).isEqualTo(12.5);
  }

  @Test
  void vpx1081_togglesAreNotReversedBeforeBuild6221() throws Exception {
    optionsGame("10.8.1.5436");
    save("Glass", 1);
    assertThat(section(new File(tempDir.toFile(), "Table/Test.ini"))).containsEntry("glass", "1");
    assertThat(value("Glass")).isEqualTo(1);
  }

  @Test
  void vpx108_keepsTheOptionNames() throws Exception {
    optionsGame("10.8.0.2051");
    save("VR Room (New)", 2);
    assertThat(section(new File(tempDir.toFile(), "Table/Test.ini"))).containsEntry("vr room (new)", "2.000000");
    assertThat(value("VR Room (New)")).isEqualTo(2);
  }

  @Test
  void saveOptions_keepsTheFolderIniAndOtherValues() throws Exception {
    optionsGame("10.9.0.7468");
    File folderIni = new File(tempDir.toFile(), "Table/Table.ini");
    String text = "; comment\r\n[Player]\r\nBallTrail = 1\r\n\r\n[TableOption]\r\nRails = 1\r\nOther = 5\r\n";
    java.nio.file.Files.writeString(folderIni.toPath(), text);
    assertThat(value("Rails")).isEqualTo(1);

    save("Rails", 0);

    assertThat(java.nio.file.Files.readString(folderIni.toPath())).isEqualTo(text);
    assertThat(java.nio.file.Files.readString(new File(tempDir.toFile(), "Table/Test.ini").toPath())).isEqualTo(text.replace("Rails = 1\r\n", ""));
    assertThat(value("Rails")).isEqualTo(0);
  }

  @Test
  void saveOptions_unchangedOptionsWriteNothing_runningVpxRejectsChanges() throws Exception {
    optionsGame("10.9.0.7468");
    File ini = new File(tempDir.toFile(), "Table/Test.ini");
    assertThat(service.saveOptions(1, service.getOptions(1))).isTrue();
    assertThat(ini).doesNotExist();

    when(vpxSettingsService.isVpxRunning()).thenReturn(true);
    List<TableScriptOption> options = service.getOptions(1);
    options.getFirst().setCurrentValue(options.getFirst().getMaxValue());
    assertThat(service.saveOptions(1, options)).isFalse();
    assertThat(ini).doesNotExist();
  }

  // ---- saveOptions ----

  @Test
  void saveOptions_returnsFalseForUnknownGame() {
    when(gameService.getGame(99)).thenReturn(null);

    assertThat(service.saveOptions(99, List.of())).isFalse();
  }
}
