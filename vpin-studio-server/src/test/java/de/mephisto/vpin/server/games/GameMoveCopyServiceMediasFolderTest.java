package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

public class GameMoveCopyServiceMediasFolderTest {

  @TempDir
  File tablesFolder;

  private File file(File folder, String name, String content) throws IOException {
    File file = new File(folder, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    return file;
  }

  @Test
  void copyMediasFolder_renamesTheMediaForTheNewFolderName() throws IOException {
    File source = new File(tablesFolder, "Medieval Madness/medias");
    File target = new File(tablesFolder, "Medieval Madness_1/medias");
    file(source, "(Playfield) Medieval Madness.mp4", "pf");
    file(source, "(Wheel) Medieval Madness01.png", "wheel");
    file(source, "notes.txt", "notes");
    file(source, "vsthumbs/(Wheel) Medieval Madness.png", "backup");

    int count = GameMoveCopyService.copyMediasFolder(source, target, "Medieval Madness", "Medieval Madness_1");

    assertThat(count).isEqualTo(3);
    assertThat(new File(target, "(Playfield) Medieval Madness_1.mp4")).hasContent("pf");
    assertThat(new File(target, "(Wheel) Medieval Madness_101.png")).hasContent("wheel");
    assertThat(new File(target, "notes.txt")).hasContent("notes");
    assertThat(new File(target, "(Playfield) Medieval Madness.mp4")).doesNotExist();
    assertThat(new File(target, "vsthumbs")).doesNotExist();
  }

  @Test
  void copyMediasFolder_keepsExistingFiles() throws IOException {
    File source = new File(tablesFolder, "Medieval Madness/medias");
    File target = new File(tablesFolder, "MM/medias");
    file(source, "(Playfield) Medieval Madness.mp4", "old");
    file(target, "(Playfield) MM.mp4", "cloned");

    assertThat(GameMoveCopyService.copyMediasFolder(source, target, "Medieval Madness", "MM")).isZero();
    assertThat(new File(target, "(Playfield) MM.mp4")).hasContent("cloned");
  }

  private void item(FrontendMedia media, VPinScreen screen, File file) {
    media.getMedia().computeIfAbsent(screen.name(), key -> new ArrayList<>()).add(FrontendMediaItem.forGame(1, screen, file));
  }

  @Test
  void mediaTypes_coverAllScreens() {
    assertThat(GameMoveCopyService.MEDIA_TYPES).containsOnlyKeys(VPinScreen.values());
  }

  @Test
  void exportMedias_copiesAllItemsOfAllScreens() throws IOException {
    File popper = new File(tablesFolder, "POPMedia");
    File target = new File(tablesFolder, "MM/medias");
    FrontendMedia media = new FrontendMedia();
    item(media, VPinScreen.PlayField, file(popper, "PlayField/mm01.mp4", "pf1"));
    item(media, VPinScreen.PlayField, file(popper, "PlayField/mm.MP4", "pf"));
    item(media, VPinScreen.DMD, file(popper, "DMD/mm.mp4", "dmd"));
    item(media, VPinScreen.Menu, file(popper, "Menu/mm.png", "fulldmd"));
    item(media, VPinScreen.Other2, file(popper, "GameSelect/mm.png", "other"));
    item(media, VPinScreen.Logo, file(popper, "Logo/mm.png", "logo"));

    assertThat(GameMoveCopyService.exportMedias(media, target, "MM")).isTrue();
    // VPX 10.9 shows only "(ScoreView)" media on its score window: the FullDMD media, the DMD media keeps its legacy type
    assertThat(target.list()).containsExactlyInAnyOrder("(Playfield) MM.mp4", "(Playfield) MM01.mp4", "(DMD) MM.mp4",
        "(ScoreView) MM.png", "(Other) MM.png", "(Logo) MM.png");
    assertThat(new File(target, "(Playfield) MM01.mp4")).hasContent("pf1");
    assertThat(new File(target, "(ScoreView) MM.png")).hasContent("fulldmd");

    //exporting the same media again adds nothing
    assertThat(GameMoveCopyService.exportMedias(media, target, "MM")).isTrue();
    assertThat(target.list()).hasSize(6);
  }

  @Test
  void exportMedias_dmdIsTheScoreViewWithoutFullDmdMedia() throws IOException {
    File target = new File(tablesFolder, "MM/medias");
    FrontendMedia media = new FrontendMedia();
    item(media, VPinScreen.DMD, file(new File(tablesFolder, "POPMedia"), "DMD/mm.mp4", "dmd"));

    assertThat(GameMoveCopyService.exportMedias(media, target, "MM")).isTrue();
    assertThat(target.list()).containsExactly("(ScoreView) MM.mp4");
  }

  @Test
  void exportMedias_keepsExistingFiles() throws IOException {
    File target = new File(tablesFolder, "MM/medias");
    file(target, "(Wheel) MM.png", "existing");
    FrontendMedia media = new FrontendMedia();
    item(media, VPinScreen.Wheel, file(new File(tablesFolder, "POPMedia"), "Wheel/mm.png", "popper"));

    assertThat(GameMoveCopyService.exportMedias(media, target, "MM")).isTrue();
    assertThat(new File(target, "(Wheel) MM.png")).hasContent("existing");
    assertThat(new File(target, "(Wheel) MM01.png")).hasContent("popper");
  }

  @Test
  void exportMedias_reportsFailedCopies() throws IOException {
    //a file in place of the medias folder
    File target = file(tablesFolder, "MM/medias", "no folder");
    FrontendMedia media = new FrontendMedia();
    item(media, VPinScreen.Wheel, file(new File(tablesFolder, "POPMedia"), "Wheel/mm.png", "popper"));

    assertThat(GameMoveCopyService.exportMedias(media, target, "MM")).isFalse();
  }

  @Test
  void copyRemainingTableFiles_keepsTheFilesOfOtherTablesInTheTargetFolder() throws IOException {
    File source = file(tablesFolder, "Source/MM v2.vpx", "table");
    file(source.getParentFile(), "Source.ini", "second");
    file(source.getParentFile(), "rules.txt", "new rules");
    file(source.getParentFile(), "medias/(Wheel) Source.png", "second");
    File target = file(tablesFolder, "MM/MM v2.vpx", "table");
    File folder = target.getParentFile();
    file(folder, "MM v1.vpx", "table");
    file(folder, "MM.ini", "first");
    file(folder, "rules.txt", "old rules");
    file(folder, "medias/(Wheel) MM.png", "first");

    GameMoveCopyService.copyRemainingTableFiles(source, target, false, java.util.List.of(), true);

    assertThat(new File(folder, "MM.ini")).hasContent("first");
    assertThat(new File(folder, "MM v2.ini")).hasContent("second");
    assertThat(new File(folder, "rules.txt")).hasContent("new rules");
    assertThat(new File(folder, "medias/(Wheel) MM.png")).hasContent("first");
    assertThat(new File(folder, "medias/(Wheel) MM v2.png")).hasContent("second");
  }

  @Test
  void copyRemainingTableFiles_namesTheFilesAfterTheFolderOfASingleTable() throws IOException {
    File source = file(tablesFolder, "Source/MM.vpx", "table");
    file(source.getParentFile(), "Source.ini", "new");
    File target = file(tablesFolder, "Target/MM.vpx", "table");
    file(target.getParentFile(), "Target.ini", "old");

    GameMoveCopyService.copyRemainingTableFiles(source, target, false, java.util.List.of(), true);

    assertThat(new File(target.getParentFile(), "Target.ini")).hasContent("new");
  }

  @Test
  void mediaName_isTheTableFileInAFolderWithSeveralTables() throws IOException {
    File table = file(tablesFolder, "MM/MM v1.vpx", "table");
    assertThat(MediasFolderService.getMediaName(table)).isEqualTo("MM");
    file(tablesFolder, "MM/MM v2.vpx", "table");
    assertThat(MediasFolderService.getMediaName(table)).isEqualTo("MM v1");
  }
}
