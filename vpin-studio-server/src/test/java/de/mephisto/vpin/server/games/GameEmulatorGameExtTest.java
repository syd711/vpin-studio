package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GameEmulatorGameExtTest {

  private static GameEmulator emulator(String value) {
    GameEmulator emulator = new GameEmulator();
    emulator.setGameExt(value);
    return emulator;
  }

  @Test
  void rawValueIsKeptForSaving() {
    assertThat(emulator("vpx,bat").getGameExt()).isEqualTo("vpx,bat");
    assertThat(emulator(null).getGameExt()).isNull();
  }

  @Test
  void plainExtension() {
    assertThat(emulator("vpx").getGameExtensions()).containsExactly("vpx");
    assertThat(emulator("VPX").getPrimaryGameExt()).isEqualTo("VPX");
  }

  @Test
  void leadingDotAndWhitespaceAreRemoved() {
    assertThat(emulator(".vpx").getGameExtensions()).containsExactly("vpx");
    assertThat(emulator(" vpx ").getGameExtensions()).containsExactly("vpx");
    assertThat(emulator(" *.vpx").getGameExtensions()).containsExactly("vpx");
  }

  @Test
  void listsAreSplit() {
    // Popper "Games File Extension" with several entries, see issue #1132
    assertThat(emulator("vpx,bat").getGameExtensions()).containsExactly("vpx", "bat");
    assertThat(emulator(".vpx; .vpt").getGameExtensions()).containsExactly("vpx", "vpt");
    assertThat(emulator(".vpx,.bat").getGameExtensions()).containsExactly("vpx", "bat");
    assertThat(emulator("vpx,.bat").getGameExtensions()).containsExactly("vpx", "bat");
    assertThat(emulator(".vpx, bat").getGameExtensions()).containsExactly("vpx", "bat");
    assertThat(emulator("*.vpx,*.bat").getGameExtensions()).containsExactly("vpx", "bat");
    assertThat(emulator(".vpx,.bat").isGameFile("Launcher.bat")).isTrue();
    assertThat(emulator(", vpx").getGameExtensions()).containsExactly("vpx");
    assertThat(emulator("vpx,VPX").getGameExtensions()).containsExactly("vpx");
    assertThat(emulator("vpx,bat").getPrimaryGameExt()).isEqualTo("vpx");
  }

  @Test
  void emptyValues() {
    assertThat(emulator(null).getGameExtensions()).isEmpty();
    assertThat(emulator("").getPrimaryGameExt()).isEmpty();
    assertThat(emulator(" . ").getGameExtensions()).isEmpty();
  }

  @Test
  void isGameFileMatchesAnyExtension() {
    GameEmulator emulator = emulator("vpx,bat");
    assertThat(emulator.isGameFile("Twister.vpx")).isTrue();
    assertThat(emulator.isGameFile("Twister.VPX")).isTrue();
    assertThat(emulator.isGameFile("Launcher.bat")).isTrue();
    assertThat(emulator.isGameFile("Twister.directb2s")).isFalse();
    assertThat(emulator.isGameFile("Twister.vpx.bak")).isFalse();
    assertThat(emulator.isGameFile(null)).isFalse();
  }
}
