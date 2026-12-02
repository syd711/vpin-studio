package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class GameServiceImportableTablesTest {

  @Test
  void isInVpxCompanionFolder() {
    assertThat(GameService.isInVpxCompanionFolder("Twister.vpx")).isFalse();
    assertThat(GameService.isInVpxCompanionFolder("Twister (Sega 1996)\\Twister.vpx")).isFalse();
    assertThat(GameService.isInVpxCompanionFolder("Collection/Twister (Sega 1996)/Twister.vpx")).isFalse();
    // a folder of the games folder may be named like a companion folder, it is no table folder
    assertThat(GameService.isInVpxCompanionFolder("music/Twister.vpx")).isFalse();

    assertThat(GameService.isInVpxCompanionFolder("Twister (Sega 1996)\\cache\\Twister.vpx")).isTrue();
    assertThat(GameService.isInVpxCompanionFolder("Twister (Sega 1996)/user/old/Twister.vpx")).isTrue();
    assertThat(GameService.isInVpxCompanionFolder("Twister (Sega 1996)/PinMAME/Twister.vpx")).isTrue();
  }
}
