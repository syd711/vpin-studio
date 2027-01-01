package de.mephisto.vpin.server.vpmu;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class RomFileCopyTest {
  @TempDir
  Path tempDir;

  private Path rom(String name, long size) throws IOException {
    Path file = tempDir.resolve(name);
    try (RandomAccessFile out = new RandomAccessFile(file.toFile(), "rw")) {
      out.setLength(size);
    }
    return file;
  }

  @Test
  void linksBigRoms() throws IOException {
    assumeTrue(RomFileCopy.isSameDrive(tempDir.toFile(), tempDir.toFile()), "no file system with links");
    Path source = rom("godzilla_117h.zip", 60L * 1024 * 1024);
    Path folder = Files.createDirectories(tempDir.resolve("table"));
    Path target = Files.writeString(folder.resolve("godzilla_117h.zip"), "old");
    assertThat(RomFileCopy.isLinkable(source.toFile(), tempDir.resolve("a/b").toFile())).isTrue();
    RomFileCopy.copy(source.toFile(), target.toFile());
    assertThat(target).hasSize(60L * 1024 * 1024);
    assertThat(folder.toFile().list()).containsExactly("godzilla_117h.zip");

    // the same file with two names
    try (RandomAccessFile out = new RandomAccessFile(source.toFile(), "rw")) {
      out.write(7);
    }
    try (RandomAccessFile in = new RandomAccessFile(target.toFile(), "r")) {
      assertThat(in.read()).isEqualTo(7);
    }
    Files.delete(source);
    assertThat(target).exists();
  }

  @Test
  void copiesAllOthers() throws IOException {
    assertThat(RomFileCopy.isLinkable(rom("godzilla_117h.zip", 1000).toFile(), tempDir.toFile())).isFalse();
    assertThat(RomFileCopy.isLinkable(rom("mm_109c.zip", 60L * 1024 * 1024).toFile(), tempDir.toFile())).isFalse();
    Path source = Files.writeString(tempDir.resolve("jaws_102.zip"), "rom");
    Path target = tempDir.resolve("copy.zip");
    RomFileCopy.copy(source.toFile(), target.toFile());
    Files.writeString(source, "changed");
    assertThat(target).hasContent("rom");
  }
}
