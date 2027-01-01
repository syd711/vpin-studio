package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.games.descriptors.TableUpdateResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

public class GameCopyUpdateServiceTest {
  private static final long NOW = 1_700_000_000_000L;

  @TempDir
  File root;

  private final TableUpdateResult result = new TableUpdateResult();

  private File write(String name, String content, long modified) throws IOException {
    File file = new File(root, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    assertThat(file.setLastModified(modified)).isTrue();
    return file;
  }

  private GameCopyUpdateService.Updater updater() {
    return new GameCopyUpdateService.Updater(new File(root, "target"), result);
  }

  @Test
  void file_onlyIfTheSourceIsNewer() throws IOException {
    File target = write("target/table.vpx", "old", NOW);
    assertThat(updater().file(write("source/table.vpx", "new", NOW + 1000), target)).isFalse();
    assertThat(result.getKeptFiles()).isEmpty();

    assertThat(updater().file(write("source/table.vpx", "new", NOW + 10_000), target)).isTrue();
    assertThat(target).hasContent("new");
    assertThat(result.getUpdatedFiles()).containsExactly("table.vpx");
    //the date is kept, so it is not copied again
    assertThat(updater().file(new File(root, "source/table.vpx"), target)).isFalse();

    assertThat(updater().file(write("source/table.vpx", "older", NOW), target)).isFalse();
    assertThat(target).hasContent("new");
    assertThat(result.getKeptFiles()).containsExactly("table.vpx");
  }

  @Test
  void folder_addsMissingFilesAndKeepsTheOthers() throws IOException {
    write("source/pack/a.mp4", "a", NOW);
    write("source/pack/sub/b.mp4", "b", NOW);
    write("source/pack/displays.pup", "source", NOW);
    write("target/pack/own.txt", "own", NOW);

    updater().folder(new File(root, "source/pack"), new File(root, "target/pack"), "displays.pup");

    assertThat(new File(root, "target/pack").list()).containsExactlyInAnyOrder("a.mp4", "sub", "own.txt");
    assertThat(result.getUpdatedFiles()).hasSize(2);
  }

  @Test
  void spaceUsage_moveReleasesTheTablesInBetween() {
    MoveCopySpaceService.Usage copy = new MoveCopySpaceService.Usage();
    MoveCopySpaceService.Usage move = new MoveCopySpaceService.Usage();
    for (long size : new long[]{100, 300, 200}) {
      copy.add(size);
      move.add(size);
      move.release(size);
    }
    assertThat(copy.getPeak()).isEqualTo(600);
    assertThat(move.getPeak()).isEqualTo(300);
  }
}
