package de.mephisto.vpin.server.vpxz;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.preferences.VPXZSettings;
import de.mephisto.vpin.restclient.vpxz.VPXZSourceType;
import de.mephisto.vpin.server.games.Game;
import net.lingala.zip4j.ZipFile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VPXZCreationJobTest {

  @TempDir
  File tempDir;

  private File targetFolder;
  private File tableFile;
  private File existingVpxz;
  private Game game;
  private VPXZFileService fileService;
  private VPXZSourceAdapterFolder adapter;

  @BeforeEach
  void setUp() throws Exception {
    targetFolder = new File(tempDir, "vpxz");
    assertTrue(targetFolder.mkdirs());
    tableFile = new File(tempDir, "Table.vpx");
    Files.writeString(tableFile.toPath(), "table content");
    existingVpxz = new File(targetFolder, "Table.vpxz");
    Files.writeString(existingVpxz.toPath(), "old");

    game = mock(Game.class);
    when(game.getGameFileName()).thenReturn("Table.vpx");
    when(game.getGameDisplayName()).thenReturn("Table");

    VPXZSource source = new VPXZSource();
    source.setType(VPXZSourceType.Folder.name());
    source.setLocation(targetFolder.getAbsolutePath());
    source.setEnabled(true);
    adapter = new VPXZSourceAdapterFolder(source);

    fileService = mock(VPXZFileService.class);
  }

  private VPXZCreationJob createJob(List<VPXZFileService.VpxzEntry> entries) {
    when(fileService.collectEntries(any(), any(), any(), eq(game))).thenReturn(entries);
    VPXZSettings settings = new VPXZSettings();
    settings.setOverwriteFile(true);
    return new VPXZCreationJob(fileService, adapter, game, new TableDetails(), settings, null, Locale.ENGLISH);
  }

  private File[] tmpFiles() {
    return targetFolder.listFiles((dir, name) -> name.endsWith(".tmp"));
  }

  @Test
  void success_replacesExistingFile() throws Exception {
    VPXZCreationJob job = createJob(List.of(new VPXZFileService.VpxzEntry(tableFile, "Table.vpx")));
    JobDescriptor descriptor = new JobDescriptor();

    job.execute(descriptor);

    assertNull(descriptor.getError());
    assertNotEquals("old", Files.readString(existingVpxz.toPath(), java.nio.charset.StandardCharsets.ISO_8859_1));
    try (ZipFile zip = new ZipFile(existingVpxz)) {
      assertNotNull(zip.getFileHeader("Table.vpx"));
    }
    assertEquals(0, tmpFiles().length);
    verify(fileService).writeMetadata(any(), eq(game), any(), any());
  }

  @Test
  void failedFile_keepsExistingFileAndReportsError() throws Exception {
    File missing = new File(tempDir, "missing.rom");
    VPXZCreationJob job = createJob(List.of(new VPXZFileService.VpxzEntry(tableFile, "Table.vpx"), new VPXZFileService.VpxzEntry(missing, "pinmame/roms/missing.rom")));
    JobDescriptor descriptor = new JobDescriptor();

    job.execute(descriptor);

    assertNotNull(descriptor.getError());
    assertEquals("old", Files.readString(existingVpxz.toPath()));
    assertEquals(0, tmpFiles().length);
    verify(fileService, never()).writeMetadata(any(), any(), any(), any());
  }

  @Test
  void cancelled_keepsExistingFile() throws Exception {
    VPXZCreationJob job = createJob(List.of(new VPXZFileService.VpxzEntry(tableFile, "Table.vpx")));
    JobDescriptor descriptor = new JobDescriptor();
    job.cancel(descriptor);

    job.execute(descriptor);

    assertEquals("old", Files.readString(existingVpxz.toPath()));
    assertEquals(0, tmpFiles().length);
  }

  @Test
  void missingFolder_reportsError() throws Exception {
    Files.delete(existingVpxz.toPath());
    Files.delete(targetFolder.toPath());
    VPXZCreationJob job = createJob(List.of(new VPXZFileService.VpxzEntry(tableFile, "Table.vpx")));
    JobDescriptor descriptor = new JobDescriptor();

    job.execute(descriptor);

    assertNotNull(descriptor.getError());
    assertFalse(targetFolder.exists());
  }

  @Test
  void success_updatesSourceCacheWithoutRescan() throws Exception {
    // load the cache: the existing "old" file is not a zip, it is listed without manifest
    assertEquals(1, adapter.getVPXZDescriptors().size());

    VPXZCreationJob job = createJob(List.of(new VPXZFileService.VpxzEntry(tableFile, "Table.vpx")));
    job.execute(new JobDescriptor());

    assertEquals(1, adapter.getVPXZDescriptors().size());
    assertTrue(adapter.getVPXZDescriptors().iterator().next().getSize() > 3);
  }
}
