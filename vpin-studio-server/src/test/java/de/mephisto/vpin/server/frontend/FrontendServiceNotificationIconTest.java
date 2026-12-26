package de.mephisto.vpin.server.frontend;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FrontendServiceNotificationIconTest {
  private static final File APNG = new File("Table.apng");
  private static final File PNG = new File("Table01.PNG");
  private static final File PNG_2 = new File("Table02.png");

  @Test
  void usesDefaultWheel_whenPng() {
    assertThat(getIcon(PNG_2, APNG, PNG, PNG_2)).isEqualTo(PNG_2);
  }

  @Test
  void usesFirstPng_whenDefaultWheelIsNoPng() {
    assertThat(getIcon(APNG, APNG, PNG, PNG_2)).isEqualTo(PNG);
  }

  @Test
  void hasNoIcon_withoutPng() {
    assertThat(getIcon(APNG, APNG, new File("Table.webp"), new File("Table.jpg"))).isNull();
    assertThat(getIcon(null)).isNull();
  }

  private static File getIcon(File defaultWheel, File... wheels) {
    Game game = mock(Game.class);
    FrontendService service = mock(FrontendService.class);
    when(service.getWheelImage(game)).thenReturn(defaultWheel);
    when(service.getMediaFiles(game, VPinScreen.Wheel)).thenReturn(List.of(wheels));
    when(service.getNotificationIcon(any())).thenCallRealMethod();
    return service.getNotificationIcon(game);
  }
}
