package de.mephisto.vpin.connectors.github;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

public class ArchiveHandlerTest {
  private static final String[] DIFF_LIST = {"vpmu", ".cfg"};

  @TempDir
  Path folder;

  private ArchiveHandler handler(Path archive, ReleaseArtifactActionLog log) {
    return new ArchiveHandler(archive.toFile(), log, List.of("/install.sh"), List.of(), List.of());
  }

  private Path tar(String... names) throws IOException {
    Path archive = folder.resolve("VPMU-linux-x64.tar.gz");
    try (TarArchiveOutputStream out = new TarArchiveOutputStream(new GZIPOutputStream(Files.newOutputStream(archive)))) {
      for (String name : names) {
        TarArchiveEntry entry = new TarArchiveEntry(name);
        byte[] data = name.getBytes(StandardCharsets.UTF_8);
        if (!entry.isDirectory()) {
          entry.setSize(data.length);
          entry.setMode(name.endsWith("/vpmu") ? 0100755 : 0100644);
        }
        out.putArchiveEntry(entry);
        if (!entry.isDirectory()) {
          out.write(data);
        }
        out.closeArchiveEntry();
      }
    }
    return archive;
  }

  @Test
  void extractsTarArchives() throws Exception {
    Path archive = tar("VPMU/", "VPMU/plugins/", "VPMU/plugins/vpmu/", "VPMU/plugins/vpmu/plugin.cfg", "VPMU/vpmu", "VPMU/install.sh");
    Path target = folder.resolve("target");

    handler(archive, new ReleaseArtifactActionLog(true, false)).simulate(target.toFile());
    assertFalse(Files.exists(target));

    handler(archive, new ReleaseArtifactActionLog(false, false)).unzip(target.toFile());
    assertEquals("VPMU/plugins/vpmu/plugin.cfg", Files.readString(target.resolve("plugins/vpmu/plugin.cfg")));
    assertEquals("VPMU/vpmu", Files.readString(target.resolve("vpmu")));
    assertTrue(Files.isExecutable(target.resolve("vpmu")));
    if (File.separatorChar == '/') {
      assertFalse(Files.isExecutable(target.resolve("plugins/vpmu/plugin.cfg")));
    }

    ReleaseArtifactActionLog log = new ReleaseArtifactActionLog(false, true);
    handler(archive, log).diff(target.toFile());
    assertFalse(log.hasDiffFor(DIFF_LIST));

    Files.writeString(target.resolve("vpmu"), "older");
    log = new ReleaseArtifactActionLog(false, true);
    handler(archive, log).diff(target.toFile());
    assertTrue(log.hasDiffFor(DIFF_LIST));
  }

  @Test
  void extractsZipArchives() throws Exception {
    Path archive = folder.resolve("release.zip");
    try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(archive))) {
      for (String name : List.of("root/install.sh", "root/plugins/plugin.cfg")) {
        out.putNextEntry(new ZipEntry(name));
        out.write(name.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
      }
    }
    Path target = folder.resolve("target");
    handler(archive, new ReleaseArtifactActionLog(false, false)).unzip(target.toFile());
    assertEquals("root/plugins/plugin.cfg", Files.readString(target.resolve("plugins/plugin.cfg")));
  }

  @Test
  void reportsNewOverwrittenAndKeptFiles() throws Exception {
    // the zip stream has no sizes and no entries for the folders
    Path archive = folder.resolve("release.zip");
    try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(archive))) {
      for (String name : List.of("sub/new.txt", "old.txt", "user.ini", "other/default.ini")) {
        out.putNextEntry(new ZipEntry(name));
        out.write("release".getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
      }
    }
    Path target = Files.createDirectory(folder.resolve("target"));
    Files.writeString(target.resolve("old.txt"), "old");
    Files.writeString(target.resolve("user.ini"), "user");

    List<String> expected = List.of(
        new DiffEntry(target.resolve("sub/new.txt").toFile().getAbsolutePath(), DiffState.NEW, -1, 7).toString(),
        new DiffEntry(target.resolve("old.txt").toFile().getAbsolutePath(), DiffState.OVERWRITTEN, 3, 7).toString(),
        new DiffEntry(target.resolve("user.ini").toFile().getAbsolutePath(), DiffState.KEPT, 4, -1).toString(),
        new DiffEntry(target.resolve("other/default.ini").toFile().getAbsolutePath(), DiffState.NEW, -1, 7).toString());

    ReleaseArtifactActionLog simulation = new ReleaseArtifactActionLog(true, false);
    new ArchiveHandler(archive.toFile(), simulation, List.of(), List.of(".ini"), List.of()).simulate(target.toFile());
    assertEquals(expected, simulation.getDiffEntries().stream().map(DiffEntry::toString).toList());
    assertEquals("old", Files.readString(target.resolve("old.txt")));

    ReleaseArtifactActionLog installation = new ReleaseArtifactActionLog(false, false);
    new ArchiveHandler(archive.toFile(), installation, List.of(), List.of(".ini"), List.of()).unzip(target.toFile());
    assertEquals(expected, installation.getDiffEntries().stream().map(DiffEntry::toString).toList());
    assertEquals("release", Files.readString(target.resolve("old.txt")));
    assertEquals("user", Files.readString(target.resolve("user.ini")));
    assertEquals("release", Files.readString(target.resolve("other/default.ini")));
  }

  @Test
  void rejectsPathsOutsideOfTheTarget() throws Exception {
    Path archive = tar("../evil.txt");
    assertThrows(UnsupportedOperationException.class,
        () -> handler(archive, new ReleaseArtifactActionLog(false, false)).unzip(folder.resolve("target").toFile()));
    assertFalse(Files.exists(folder.resolve("evil.txt")));
  }
}
