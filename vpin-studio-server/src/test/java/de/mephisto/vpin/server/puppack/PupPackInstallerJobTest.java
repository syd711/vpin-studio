package de.mephisto.vpin.server.puppack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The copy of an installed PUP pack into the pupvideos folder next to a VPX 10.9 table.
 */
public class PupPackInstallerJobTest {

  @TempDir
  File root;

  @Test
  void copyToTableFolder_replacesTheOldCopy() throws IOException {
    File pack = new File(root, "PinUPSystem/PUPVideos/twister");
    pack.mkdirs();
    Files.writeString(new File(pack, "screens.pup").toPath(), "new");
    File target = new File(root, "Tables/Twister/pupvideos/twister");
    target.mkdirs();
    Files.writeString(new File(target, "old.mp4").toPath(), "old");

    PupPackInstallerJob.copyToTableFolder(pack, target);

    assertThat(new File(target, "screens.pup")).hasContent("new");
    assertThat(new File(target, "old.mp4")).doesNotExist();
    assertThat(new File(pack, "screens.pup")).exists();
  }

  @Test
  void copyToTableFolder_sameFolderIsKept() throws IOException {
    File pack = new File(root, "Tables/Twister/pupvideos/twister");
    pack.mkdirs();
    Files.writeString(new File(pack, "screens.pup").toPath(), "pack");

    PupPackInstallerJob.copyToTableFolder(pack, pack);

    assertThat(new File(pack, "screens.pup")).hasContent("pack");
  }
}
