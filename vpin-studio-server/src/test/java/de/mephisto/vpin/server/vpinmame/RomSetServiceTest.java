package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.restclient.vpinmame.RomRepairResult;
import de.mephisto.vpin.restclient.vpinmame.RomRepairResult.Status;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.vpinmame.RomSetService.RomCheck;
import de.mephisto.vpin.server.vpinmame.RomSets.RomFile;
import de.mephisto.vpin.server.vpinmame.RomSets.RomSet;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

@ExtendWith(MockitoExtension.class)
public class RomSetServiceTest {

  @TempDir
  File tempDir;

  @Mock
  private FolderLookupService folderLookupService;
  @Mock
  private EmulatorService emulatorService;
  @Mock
  private VPinMameService vPinMameService;
  @InjectMocks
  private RomSetService service;

  private File shared;
  private File target;

  @BeforeEach
  void setUp() {
    shared = new File(tempDir, "VPinMAME/roms");
    target = new File(tempDir, "Table/pinmame/roms");
    shared.mkdirs();
    target.mkdirs();
    lenient().when(vPinMameService.getRomsFolder()).thenReturn(shared);
  }

  private Game game(String rom) {
    Game game = mock(Game.class);
    lenient().when(game.getRom()).thenReturn(rom);
    lenient().when(folderLookupService.getRomFolder(game)).thenReturn(target);
    lenient().when(folderLookupService.getRomFile(game)).thenReturn(new File(target, rom + ".zip"));
    return game;
  }

  /** the files of the first set that are not in the second one */
  private static List<RomFile> filesOf(String rom, String without) {
    RomSet parent = RomSets.get(without);
    return RomSets.get(rom).files().stream().filter(f -> parent == null || !parent.files().contains(f)).toList();
  }

  /**
   * A zip with empty files and the given checksums in its directory, only these are read.
   */
  private static File zip(File folder, String name, List<RomFile> files) throws IOException {
    File file = new File(folder, name + ".zip");
    int size = files.stream().mapToInt(f -> 46 + f.name().length()).sum();
    ByteBuffer buffer = ByteBuffer.allocate(size + files.size() * 200 + 22).order(ByteOrder.LITTLE_ENDIAN);
    for (RomFile f : files) {
      buffer.putInt(0x04034b50).putShort((short) 10).putShort((short) 0).putShort((short) 0).putInt(0).putInt((int) f.crc()).putInt(0).putInt(0)
          .putShort((short) f.name().length()).putShort((short) 0).put(f.name().getBytes());
    }
    int directory = buffer.position();
    int offset = 0;
    for (RomFile f : files) {
      buffer.putInt(0x02014b50).putShort((short) 10).putShort((short) 10).putShort((short) 0).putShort((short) 0).putInt(0).putInt((int) f.crc())
          .putInt(0).putInt(0).putShort((short) f.name().length()).putShort((short) 0).putShort((short) 0).putShort((short) 0).putShort((short) 0)
          .putInt(0).putInt(offset).put(f.name().getBytes());
      offset += 30 + f.name().length();
    }
    int end = buffer.position();
    buffer.putInt(0x06054b50).putShort((short) 0).putShort((short) 0).putShort((short) files.size()).putShort((short) files.size())
        .putInt(end - directory).putInt(directory).putShort((short) 0);
    try (OutputStream out = Files.newOutputStream(file.toPath())) {
      out.write(buffer.array(), 0, buffer.position());
    }
    return file;
  }

  @Test
  void romSets_haveTheFilesAndTheChain() {
    assertThat(RomSets.getParents()).containsEntry("afm_113b", "afm_113").hasSizeGreaterThan(2000);
    assertThat(RomSets.get("AFM_113b").files()).contains(new RomFile("afm_113b.bin", 0x34fd2d7dL));
    assertThat(RomSets.getChain("torch")).extracting(RomSet::name).containsExactly("torch", "gts1s", "gts1");
    assertThat(RomSets.getChain("unknown_rom")).isEmpty();
  }

  @Test
  void splitCloneWithoutItsParent() throws IOException {
    File clone = zip(target, "afm_113b", filesOf("afm_113b", "afm_113"));
    RomCheck check = service.check(clone, null);
    assertThat(check.missingParents()).containsExactly("afm_113");
    assertThat(check.missingFiles()).containsExactly("afm_s2.l1", "afm_s3.l1", "afm_s4.l1");

    zip(target, "AFM_113", RomSets.get("afm_113").files());
    assertThat(service.check(clone, null)).isNull();
  }

  @Test
  void completeZip_needsNoParent() throws IOException {
    assertThat(service.check(zip(target, "afm_113b", RomSets.get("afm_113b").files()), null)).isNull();
  }

  @Test
  void incompleteParent_reportsTheFiles() throws IOException {
    File clone = zip(target, "afm_113b", filesOf("afm_113b", "afm_113"));
    zip(target, "afm_113", RomSets.get("afm_113").files().stream().filter(f -> !f.name().equals("afm_s3.l1")).toList());
    RomCheck check = service.check(clone, null);
    assertThat(check.missingParents()).isEmpty();
    assertThat(check.missingFiles()).containsExactly("afm_s3.l1");
  }

  @Test
  void patchedFile_isNotMissing() throws IOException {
    List<RomFile> files = RomSets.get("afm_113").files().stream().map(f -> f.name().endsWith(".bin") || f.name().endsWith(".rom") ? new RomFile(f.name(), 1) : f).toList();
    assertThat(service.check(zip(target, "afm_113", files), null)).isNull();
  }

  @Test
  void filesTheInstalledPinMameDoesNotKnow_areIgnored() throws IOException {
    File clone = zip(target, "afm_113b", filesOf("afm_113b", "afm_113"));
    Set<Long> installed = filesOf("afm_113b", "afm_113").stream().map(RomFile::crc).collect(Collectors.toSet());
    assertThat(service.check(clone, installed)).isNull();
  }

  @Test
  void unknownAndDamagedRoms() throws IOException {
    File unknown = new File(target, "my_rom.zip");
    Files.writeString(unknown.toPath(), "x");
    assertThat(service.check(unknown, null)).isNull();
    File damaged = new File(target, "afm_113.zip");
    Files.writeString(damaged.toPath(), "x");
    assertThat(service.check(damaged, null).damaged()).isTrue();
  }

  @Test
  void repair_copiesTheParent() throws IOException {
    zip(target, "afm_113b", filesOf("afm_113b", "afm_113"));
    File parent = zip(shared, "afm_113", RomSets.get("afm_113").files());
    RomRepairResult result = service.repair(game("afm_113b"), List.of());
    assertThat(result.getStatus()).isEqualTo(Status.REPAIRED);
    assertThat(result.getSources()).containsExactly(parent.getAbsolutePath());
    assertThat(new File(target, "afm_113.zip")).hasSameBinaryContentAs(parent);
    assertThat(target.list()).containsExactlyInAnyOrder("afm_113b.zip", "afm_113.zip");
    assertThat(service.repair(game("afm_113b"), List.of()).getStatus()).isEqualTo(Status.COMPLETE);
  }

  @Test
  void repair_missingRom_usesTheCompleteSetWithAnotherName() throws IOException {
    zip(shared, "other", RomSets.get("tz_92").files());
    File full = zip(shared, "sc_18", RomSets.get("sc_18n11").files());
    RomRepairResult result = service.repair(game("sc_18n11"), List.of());
    assertThat(result.getStatus()).isEqualTo(Status.REPAIRED);
    assertThat(new File(target, "sc_18n11.zip")).hasSameBinaryContentAs(full);
  }

  @Test
  void repair_neverReplacesAZipWithOwnFiles() throws IOException {
    zip(shared, "sc_18", RomSets.get("sc_18n11").files());
    List<RomFile> split = filesOf("sc_18n11", RomSets.get("sc_18n11").parent());
    File own = zip(target, "sc_18n11", Stream.concat(split.stream(), Stream.of(new RomFile("patch.bin", 42))).toList());
    byte[] before = Files.readAllBytes(own.toPath());
    RomRepairResult result = service.repair(game("sc_18n11"), List.of());
    assertThat(result.getStatus()).isEqualTo(Status.NOT_FOUND);
    assertThat(result.getMissingFiles()).isNotEmpty();
    assertThat(own).hasBinaryContent(before);

    // all of its files are part of the complete set
    zip(target, "sc_18n11", split);
    assertThat(service.repair(game("sc_18n11"), List.of()).getStatus()).isEqualTo(Status.REPAIRED);
    assertThat(service.check(own, null)).isNull();
  }

  @Test
  void repair_nothingFound_changesNothing() throws IOException {
    assertThat(service.repair(game("afm_113b"), List.of()).getStatus()).isEqualTo(Status.NOT_FOUND);
    assertThat(service.repair(game("my_rom"), List.of()).getStatus()).isEqualTo(Status.UNKNOWN_ROM);
    assertThat(target.list()).isEmpty();
  }

  @Test
  void readLibrary_findsTheCompiledChecksums() throws IOException {
    File library = new File(tempDir, "pinmame64.dll");
    try (RandomAccessFile raf = new RandomAccessFile(library, "rw")) {
      raf.write(new byte[]{0, 'c', ':', 'x', 0});
      for (int i = 1; i <= 1000; i++) {
        raf.write(("c:" + Integer.toHexString(i) + "#s:00#\0").getBytes());
      }
    }
    assertThat(RomSetService.readLibrary(library)).hasSize(1000).contains(1L, 1000L);
    Files.writeString(library.toPath(), "c:34fd2d7d#");
    assertThat(RomSetService.readLibrary(library)).isNull();
  }
}
