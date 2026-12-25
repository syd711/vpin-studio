package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

class GameMoveCopyServiceCompetitionFilesTest {

  @TempDir
  File folder;

  private File file(String name, String content) throws IOException {
    File file = new File(folder, name);
    file.getParentFile().mkdirs();
    Files.writeString(file.toPath(), content);
    return file;
  }

  @Test
  void copiedWheelHasNoBadge() throws IOException {
    file("A/medias/(Wheel) A.png", "badge");
    file("A/medias/vsthumbs/(Wheel) A.png", "original");

    GameMoveCopyService.copyMediasFolder(new File(folder, "A/medias"), new File(folder, "B/medias"), "A", "B");

    assertThat(new File(folder, "B/medias/(Wheel) B.png")).hasContent("original");
    assertThat(new File(folder, "B/medias/vsthumbs")).doesNotExist();
  }

  @Test
  void telemetryBackupsAreCopied() throws IOException {
    File source = file("A/T.vpx", "patched");
    file("A/T.vpx.bak", "original");
    file("A/T.vbs.wovp.bak", "script");

    GameMoveCopyService.copyTelemetryBackups(source, new File(folder, "B/T2.vpx"));

    assertThat(new File(folder, "B/T2.vpx.bak")).hasContent("original");
    assertThat(new File(folder, "B/T2.vbs.wovp.bak")).hasContent("script");
  }

  @Test
  void backupOfOverwrittenTableIsDeleted() throws IOException {
    File source = file("A/T.vpx", "table");
    File outdated = file("B/T.vpx.bak", "other table");

    GameMoveCopyService.copyTelemetryBackups(source, new File(folder, "B/T.vpx"));

    assertThat(outdated).doesNotExist();
  }
}
