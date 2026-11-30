package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GameEmulatorGameExtTest {

  private static String ext(String value) {
    GameEmulator emulator = new GameEmulator();
    emulator.setGameExt(value);
    return emulator.getGameExt();
  }

  @Test
  void plainExtensionIsKept() {
    assertThat(ext("vpx")).isEqualTo("vpx");
    assertThat(ext("VPX")).isEqualTo("VPX");
  }

  @Test
  void leadingDotAndWhitespaceAreRemoved() {
    assertThat(ext(".vpx")).isEqualTo("vpx");
    assertThat(ext(" vpx ")).isEqualTo("vpx");
    assertThat(ext(" *.vpx")).isEqualTo("vpx");
  }

  @Test
  void firstEntryOfListIsUsed() {
    assertThat(ext("vpx,vpt")).isEqualTo("vpx");
    assertThat(ext(".vpx; .vpt")).isEqualTo("vpx");
    assertThat(ext(", vpx")).isEqualTo("vpx");
  }

  @Test
  void emptyAndNullAreKept() {
    assertThat(ext(null)).isNull();
    assertThat(ext("")).isEmpty();
    assertThat(ext(" . ")).isEmpty();
  }
}
