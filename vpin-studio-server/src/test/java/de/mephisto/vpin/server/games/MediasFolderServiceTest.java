package de.mephisto.vpin.server.games;

import de.mephisto.vpin.commons.fx.ImageUtil;
import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class MediasFolderServiceTest {

  @TempDir
  File tempDir;

  private File popMedia;
  private File tableFolder;
  private File medias;

  @BeforeEach
  void setUp() {
    popMedia = new File(tempDir, "POPMedia/PlayField");
    popMedia.mkdirs();
    tableFolder = new File(tempDir, "Tables/Twister");
    medias = new File(tableFolder, "medias");
    tableFolder.mkdirs();
  }

  private File write(File file, String content) throws IOException {
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    return file;
  }

  private FrontendMedia media(File... files) {
    List<FrontendMediaItem> items = new ArrayList<>();
    for (File file : files) {
      items.add(FrontendMediaItem.forGame(1, VPinScreen.PlayField, file));
    }
    FrontendMedia media = new FrontendMedia();
    media.getMedia().put(VPinScreen.PlayField.name(), items);
    return media;
  }

  private String content(String name) throws IOException {
    return Files.readString(new File(medias, name).toPath());
  }

  private List<String> names() {
    File[] files = medias.listFiles((dir, name) -> !name.equals(MediasFolderService.MANIFEST));
    return files == null ? List.of() : java.util.Arrays.stream(files).map(File::getName).sorted().toList();
  }

  @Test
  void copiesAndNumbersTheMedia() throws IOException {
    File first = write(new File(popMedia, "Twister.mp4"), "one");
    File second = write(new File(popMedia, "Twister01.mp4"), "two");

    assertThat(MediasFolderService.updateCopies(media(second, first), tableFolder, "Twister")).isEqualTo(2);
    assertThat(content("(Playfield) Twister.mp4")).isEqualTo("one");
    assertThat(content("(Playfield) Twister01.mp4")).isEqualTo("two");
    assertThat(MediasFolderService.updateCopies(media(second, first), tableFolder, "Twister")).isZero();
  }

  @Test
  void generatedCardWinsOverTheVideo() throws IOException {
    File video = write(new File(popMedia, "Twister.mp4"), "video");
    MediasFolderService.updateCopies(media(video), tableFolder, "Twister");

    File card = new File(popMedia, "Twister.png");
    ImageUtil.writePNG(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), card, "Highscore Card");
    MediasFolderService.updateCopies(media(video, card), tableFolder, "Twister");
    assertThat(names()).containsExactly("(Playfield) Twister.png", "(Playfield) Twister01.mp4");

    // without the card, the video is shown again
    MediasFolderService.updateCopies(media(video), tableFolder, "Twister");
    assertThat(names()).containsExactly("(Playfield) Twister.mp4");

    File exported = new File(tempDir, "exported/medias");
    assertThat(GameMoveCopyService.exportMedias(media(video, card), exported, "Twister")).isTrue();
    assertThat(exported.list()).containsExactlyInAnyOrder("(Playfield) Twister.png", "(Playfield) Twister01.mp4");
  }

  @Test
  void updatesAndDeletesItsOwnCopies() throws IOException {
    File video = write(new File(popMedia, "Twister.mp4"), "one");
    MediasFolderService.updateCopies(media(video), tableFolder, "Twister");

    write(video, "changed");
    MediasFolderService.updateCopies(media(video), tableFolder, "Twister");
    assertThat(content("(Playfield) Twister.mp4")).isEqualTo("changed");

    File image = write(new File(popMedia, "Twister.png"), "image");
    MediasFolderService.updateCopies(media(image), tableFolder, "Twister");
    assertThat(names()).containsExactly("(Playfield) Twister.png");

    MediasFolderService.updateCopies(media(), tableFolder, "Twister");
    assertThat(medias.list()).isEmpty();
  }

  @Test
  void keepsFilesOfOthers() throws IOException {
    write(new File(medias, "(Playfield) Twister.mp4"), "shipped");
    File video = write(new File(popMedia, "Twister.mp4"), "one");

    MediasFolderService.updateCopies(media(video), tableFolder, "Twister");
    assertThat(content("(Playfield) Twister.mp4")).isEqualTo("shipped");
    assertThat(content("(Playfield) Twister01.mp4")).isEqualTo("one");

    MediasFolderService.updateCopies(media(), tableFolder, "Twister");
    assertThat(names()).containsExactly("(Playfield) Twister.mp4");
  }

  @Test
  void doesNotDuplicateImportedMedia() throws IOException {
    write(new File(medias, "(Playfield) Twister v1.2.f4v"), "captured");
    File imported = write(new File(popMedia, "Twister.f4v"), "captured");

    assertThat(MediasFolderService.updateCopies(media(imported), tableFolder, "Twister")).isZero();
    assertThat(names()).containsExactly("(Playfield) Twister v1.2.f4v");
  }

  @Test
  void keepsTheCopiesOfOtherTablesInTheFolder() throws IOException {
    File a = write(new File(popMedia, "v1.mp4"), "a");
    File b = write(new File(popMedia, "v2.mp4"), "b");
    MediasFolderService.updateCopies(media(a), tableFolder, "v1");
    MediasFolderService.updateCopies(media(b), tableFolder, "v2");

    assertThat(names()).containsExactly("(Playfield) v1.mp4", "(Playfield) v2.mp4");
  }

  @Test
  void createsNoFolderWithoutMedia() throws IOException {
    MediasFolderService.updateCopies(media(), tableFolder, "Twister");
    assertThat(medias).doesNotExist();
  }

  @Test
  void fullDmdMediaIsTheScoreView() throws IOException {
    File dmd = write(new File(tempDir, "POPMedia/DMD/Twister.mp4"), "dmd");
    File fullDmd = write(new File(tempDir, "POPMedia/Menu/Twister.mp4"), "fulldmd");
    FrontendMedia media = new FrontendMedia();
    media.getMedia().put(VPinScreen.DMD.name(), new ArrayList<>(List.of(FrontendMediaItem.forGame(1, VPinScreen.DMD, dmd))));
    media.getMedia().put(VPinScreen.Menu.name(), new ArrayList<>(List.of(FrontendMediaItem.forGame(1, VPinScreen.Menu, fullDmd))));

    assertThat(MediasFolderService.updateCopies(media, tableFolder, "Twister")).isEqualTo(2);
    assertThat(names()).containsExactly("(DMD) Twister.mp4", "(ScoreView) Twister.mp4");
    assertThat(content("(ScoreView) Twister.mp4")).isEqualTo("fulldmd");
  }

  @Test
  void fullDmdMediaCapturedByVpxIsNotCopiedAgain() throws IOException {
    // read for the DMD screen, but the same content as the FullDMD media
    write(new File(medias, "(ScoreView) Twister.mp4"), "fulldmd");
    File fullDmd = write(new File(tempDir, "POPMedia/Menu/Twister.mp4"), "fulldmd");
    FrontendMedia media = new FrontendMedia();
    media.getMedia().put(VPinScreen.Menu.name(), new ArrayList<>(List.of(FrontendMediaItem.forGame(1, VPinScreen.Menu, fullDmd))));

    assertThat(MediasFolderService.updateCopies(media, tableFolder, "Twister")).isZero();
    assertThat(names()).containsExactly("(ScoreView) Twister.mp4");
  }
}
