package de.mephisto.vpin.server.doftester;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class DOFTesterIniParserTest {

  @TempDir
  Path folder;

  private DOFTesterIniParser parser;

  @BeforeEach
  public void setUp() throws IOException {
    Files.writeString(folder.resolve("directoutputconfig51.ini"), """
        [TableVariables]
        black100,playon=(W43=1)
        [Variables DOF]
        t = 60 I48
        [Config DOF]
        # "Rom","Knocker","Strobe","","Shaker","Exit"
        afm,S7 I60,S7 300/S39 500 10,0,W49|W50 @t@,ON
        black100,@playon@ Blink,0,0,(W8 = 0 and S14 = 1) 300,0
        dragon,E101,0,0,0,0
        named,$Knock 60,E5 Invert/S5,0,0,0
        static,ON,0,0,0,Blink
        abracadabra,E101,0,0,0,0
        """);
    Files.writeString(folder.resolve("directoutputconfig30.ini"), """
        [Config DOF]
        # "Rom","Matrix"
        afm,S7 Red AL0
        """);
    Files.writeString(folder.resolve("ledcontrol.ini"), "");
    parser = new DOFTesterIniParser(DOFTesterService.findIniFiles(folder.toFile()));
  }

  @Test
  public void testFindIniFiles() throws IOException {
    Files.writeString(folder.resolve("directoutputconfig51 - Copy.ini"), "");
    assertThat(DOFTesterService.findIniFiles(folder.toFile())).extracting(File::getName)
        .containsExactly("directoutputconfig30.ini", "directoutputconfig51.ini");
    assertThat(DOFTesterService.findIniFiles(new File("does-not-exist"))).isEmpty();
  }

  @Test
  public void testToysOfAllConfigFiles() {
    List<DOFTesterIniParser.Toy> toys = parser.getToys("afm_113b");
    assertThat(toys).extracting(DOFTesterIniParser.Toy::name).containsExactly("Matrix", "Knocker", "Strobe", "Shaker");
  }

  @Test
  public void testTriggerWithFewestSideEffects() {
    assertThat(getToy("afm", "Strobe").trigger().elements()).isEqualTo(Map.of("S39", 255));
    assertThat(getToy("afm", "Strobe").alsoTriggered()).isEmpty();
    assertThat(getToy("afm", "Knocker").alsoTriggered()).containsExactly("Matrix", "Strobe");
  }

  @Test
  public void testTriggerTypes() {
    assertThat(getToy("afm", "Shaker").trigger().elements()).isEqualTo(Map.of("W49", 255));
    assertThat(getToy("black100", "Shaker").trigger().elements()).isEqualTo(Map.of("S14", 1));
    assertThat(getToy("black100", "Knocker").trigger().elements()).isEqualTo(Map.of("W43", 1));
    assertThat(getToy("named", "Knocker").trigger().elements()).isEqualTo(Map.of("$KNOCK", 255));
    assertThat(getToy("named", "Strobe").trigger().elements()).isEqualTo(Map.of("S5", 255));
  }

  @Test
  public void testRgbToysUseThreeOutputs() throws IOException {
    File file = folder.resolve("rgb.ini").toFile();
    Files.writeString(file.toPath(), """
        [Variables DOF]
        strb = White AH30 SHPCircle3
        [Config DOF]
        # "Rom","RGB Fire Button","","","RGB Flippers","","","Knocker","Shaker"
        afm,L86 Red/S1,ON #FF0000,S7 I60 Blink,S5 Invert
        mm,0,0,0,(W8 = 0 and S14 = 1) @strb@,S7,S5
        """);
    DOFTesterIniParser rgbParser = new DOFTesterIniParser(List.of(file));

    assertThat(rgbParser.getToys("afm")).extracting(toy -> toy.name() + " " + toy.trigger())
        .containsExactly("RGB Fire Button L86", "Knocker S7", "Shaker S5");
    assertThat(rgbParser.getToys("mm")).extracting(toy -> toy.name() + " " + toy.trigger())
        .containsExactly("RGB Flippers S14", "Knocker S7", "Shaker S5");
  }

  @Test
  public void testRomLookup() {
    assertThat(parser.isMapped("AFM")).isTrue();
    assertThat(parser.isMapped("AFM_113b")).isTrue();
    assertThat(parser.isMapped("afmtest")).isTrue();
    // DOF finds nothing for these either
    assertThat(parser.isMapped("Dragonette")).isFalse();
    assertThat(parser.isMapped("Abra_Ca_Dabra")).isFalse();
    assertThat(parser.isMapped("")).isFalse();
    // only static effects
    assertThat(parser.isMapped("static")).isFalse();
  }

  @Test
  public void testScanEvents() {
    String script = """
        DOF 102, DOFPulse
        PlaySound SoundFXDOF("bumper", 101, DOFPulse, DOFContactors)
        'DOF 103, DOFPulse
        DOF dofEvent, DOFPulse
        """;
    assertThat(DOFTesterService.scanEvents(script)).containsExactly("E101", "E102");
  }

  private DOFTesterIniParser.Toy getToy(String rom, String name) {
    return parser.getToys(rom).stream().filter(toy -> toy.name().equals(name)).findFirst().orElseThrow();
  }
}
