package de.mephisto.vpin.commons.fx.pausemenu.model;

import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class PauseMenuItemsFactoryTest {

  private static FrontendMediaItemRepresentation item(String mimeType, long size) {
    FrontendMediaItemRepresentation item = new FrontendMediaItemRepresentation();
    item.setMimeType(mimeType);
    item.setSize(size);
    return item;
  }

  @Test
  public void findsDownloadedTutorialBySize() {
    FrontendMediaItemRepresentation tutorial = item("video/mp4", 200);
    FrontendMediaRepresentation media = new FrontendMediaRepresentation();
    media.setMedia(Map.of("BackGlass", List.of(item("video/mp4", 100)), "Other2", List.of(item("image/png", 300)), "GameHelp", List.of(tutorial)));

    assertSame(tutorial, PauseMenuItemsFactory.findDownloadedVideo(media, 200));
    assertNull(PauseMenuItemsFactory.findDownloadedVideo(media, 300));
    assertNull(PauseMenuItemsFactory.findDownloadedVideo(media, -1));
  }

  @Test
  public void keepsUrlWithoutDownloadedVideos() {
    String url = "https://assets.vpin-mania.net/tutorials/kongedam/abc.mp4";
    assertEquals(url, PauseMenuItemsFactory.resolveVideoUrl(url, new FrontendMediaRepresentation()));
    assertEquals(url, PauseMenuItemsFactory.resolveVideoUrl(url, null));
  }
}
