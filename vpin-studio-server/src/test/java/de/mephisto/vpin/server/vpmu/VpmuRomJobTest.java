package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.vpmu.VpmuRomOptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/**
 * Runs a script instead of VPMU.
 */
@EnabledOnOs(OS.WINDOWS)
public class VpmuRomJobTest {

  @TempDir
  Path tempDir;

  private final VpmuService service = mock(VpmuService.class);
  private final VpmuRomOptions options = new VpmuRomOptions();
  private Path table;
  private Path romFolder;

  @BeforeEach
  void setUp() throws IOException {
    table = Files.createDirectories(tempDir.resolve("table"));
    romFolder = table.resolve("pinmame/roms");
  }

  private JobDescriptor run(String... script) throws IOException {
    Path exe = tempDir.resolve("vpmu.cmd");
    Files.writeString(exe, "@echo off\r\n" + String.join("\r\n", script) + "\r\n");
    when(service.getExecutable()).thenReturn(exe.toFile());
    JobDescriptor descriptor = new JobDescriptor(JobType.VPMU_ROM);
    new VpmuRomJob(service, 1, "gbust_117h", romFolder.toFile(), List.of(tempDir.resolve("image.iso").toFile()), options, null, Locale.ENGLISH).execute(descriptor);
    verify(service).jobStarted();
    verify(service).jobFinished();
    verify(service).deleteUploads(options);
    return descriptor;
  }

  private void assertNoStagingFolder() {
    assertThat(table.toFile().list((dir, name) -> name.startsWith("vpmu-rom-"))).isEmpty();
  }

  @Test
  void installsTheRom() throws IOException {
    Files.createDirectories(romFolder);
    Files.writeString(romFolder.resolve("gbust_117h.zip"), "old");
    JobDescriptor job = run("echo Set: gbust_117h", "echo new>%4\\gbust_117h.zip", "echo part>%4\\gbust_117h.tmp");

    assertThat(job.getError()).isNull();
    assertThat(job.getProgress()).isEqualTo(1);
    assertThat(romFolder.toFile().list()).containsExactly("gbust_117h.zip");
    assertThat(romFolder.resolve("gbust_117h.zip")).content().startsWith("new");
    verify(service).installed(1, List.of("gbust_117h"), false);
    assertNoStagingFolder();
  }

  @Test
  void reportsAnotherVersion() throws IOException {
    JobDescriptor job = run("echo new>%4\\gbust_117.zip");
    assertThat(job.getError()).contains("gbust_117\"").contains("gbust_117h");
    assertThat(romFolder.resolve("gbust_117.zip")).exists();
    // the folder is new
    verify(service).installed(1, List.of("gbust_117"), true);
  }

  @Test
  void keepsTheRomIfTheBuildFails() throws IOException {
    Files.createDirectories(romFolder);
    Files.writeString(romFolder.resolve("gbust_117h.zip"), "old");
    JobDescriptor job = run("echo Image: image.iso", "echo part>%4\\gbust_117h.zip", "echo Not built: unknown version 1>&2", "exit /b 1");
    assertThat(job.getError()).contains("unknown version").doesNotContain("Image:");
    assertThat(romFolder.resolve("gbust_117h.zip")).hasContent("old");
    verify(service, never()).installed(anyInt(), any(), anyBoolean());
    assertNoStagingFolder();
  }

  @Test
  void passesTheKeyOnlyToTheStandardInput() throws IOException {
    options.setKey("0123456789abcdef");
    options.setDownload(true);
    JobDescriptor job = run("set /p KEY=", "echo %KEY%>%4\\gbust_117h.zip");
    assertThat(job.getError()).isNull();
    assertThat(romFolder.resolve("gbust_117h.zip")).content().startsWith("0123456789abcdef");

    List<String> command = new VpmuRomJob(service, 1, "gbust_117h", romFolder.toFile(), List.of(tempDir.toFile()), options, tempDir.toFile(), Locale.ENGLISH)
        .createCommand(tempDir.toFile(), List.of(tempDir.toFile()));
    assertThat(command).contains("--download", "--key-file", "-", "--python", tempDir.resolve("python").toFile().getAbsolutePath()).doesNotContain("0123456789abcdef");
  }

  @Test
  void deletesTheUploadsOfCancelledWaitingJobs() {
    VpmuRomJob job = new VpmuRomJob(service, 1, "gbust_117h", romFolder.toFile(), List.of(), options, null, Locale.ENGLISH);
    JobDescriptor descriptor = new JobDescriptor(JobType.VPMU_ROM);
    job.cancel(descriptor);
    verify(service).deleteUploads(options);
    job.execute(descriptor);
    verify(service, never()).jobStarted();
  }

  private JobDescriptor run(String rom, Path software, String... script) throws IOException {
    Path exe = tempDir.resolve("vpmu.cmd");
    Files.writeString(exe, "@echo off\r\n" + String.join("\r\n", script) + "\r\n");
    when(service.getExecutable()).thenReturn(exe.toFile());
    JobDescriptor descriptor = new JobDescriptor(JobType.VPMU_ROM);
    new VpmuRomJob(service, 1, rom, romFolder.toFile(), List.of(software.toFile()), options, null, Locale.ENGLISH).execute(descriptor);
    return descriptor;
  }

  private Path zip(String name, String... entries) throws IOException {
    Path zip = tempDir.resolve(name);
    try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
      for (String entry : entries) {
        out.putNextEntry(new ZipEntry(entry));
        out.write("software".getBytes());
      }
    }
    return zip;
  }

  @Test
  void acceptsTheSetTheRomIsPlayedFrom() throws IOException {
    JobDescriptor job = run("bm66_114s", tempDir.resolve("image.iso"), "echo new>%4\\bm66_114h.zip");
    assertThat(job.getError()).isNull();
    assertThat(romFolder.resolve("bm66_114h.zip")).exists();
  }

  @Test
  void extractsFunFiles() throws IOException {
    JobDescriptor job = run("dune_261117", zip("BOF_DUNE.zip", "../update/dune.fun", "readme.txt"), "echo %2>%4\\dune_261117.zip", "type %2>>%4\\dune_261117.zip");
    assertThat(job.getError()).isNull();
    assertThat(romFolder.resolve("dune_261117.zip")).content().contains("software0\\dune.fun").endsWith("software");
    assertThat(romFolder.toFile().list()).containsExactly("dune_261117.zip");
    assertNoStagingFolder();
  }

  @Test
  void otherArchivesAreNotExtracted() throws IOException {
    Path other = zip("TBL.zip", "a.bin");
    run("tbl_115", other, "echo %2>%4\\tbl_115.zip");
    assertThat(romFolder.resolve("tbl_115.zip")).content().contains(other.toString());

    Path damaged = Files.writeString(tempDir.resolve("damaged.zip"), "no zip");
    run("tbl_115", damaged, "echo %2>%4\\tbl_115.zip");
    assertThat(romFolder.resolve("tbl_115.zip")).content().contains(damaged.toString());
  }

  @Test
  void reportsMissingKeys() throws IOException {
    options.setKeepUploadsOnKeyError(true);
    JobDescriptor job = run("winchester_261112", tempDir.resolve("winchester.fun"), "echo winchester.fun is encrypted. 1>&2",
        "echo Not built: No passphrase was given: the set is not built. 1>&2", "exit /b 1");
    assertThat(job.getError()).contains("No passphrase was given");
    assertThat(job.getUserData()).isEqualTo(VpmuRomOptions.KEY_ERROR);
    // the client uses them again
    verify(service, never()).deleteUploads(any());

    job = run("winchester_261112", tempDir.resolve("winchester.fun"), "echo Not built: unknown version 1>&2", "exit /b 1");
    assertThat(job.getUserData()).isNull();
    verify(service).deleteUploads(options);
  }

  @Test
  void deletesTheUploadsOfClientsThatDoNotKeepThem() throws IOException {
    JobDescriptor job = run("echo Not built: No key was given: the set is not built. 1>&2", "exit /b 1");
    assertThat(job.getUserData()).isEqualTo(VpmuRomOptions.KEY_ERROR);
  }

  @Test
  void detectsKeyErrors() {
    String wrong = "That passphrase does not open winchester.fun. Check it and type it again.";
    String next = "That looks like the game's key: VPMU uses it in the next step. This step needs the update's passphrase.";
    assertThat(VpmuRomJob.getError(List.of("Update: winchester.fun (1829 MB, encrypted)", wrong, next, "Not built: " + next), 1)).isEqualTo(wrong);
    assertThat(List.of(wrong, next, "No key was given: the set is not built.", "That key does not open the game. Check it and type it again.",
        "The key is 32 characters, or the same key as 64 hex digits (0-9, a-f).")).allMatch(VpmuRomJob::isKeyError);
    assertThat(List.of("unknown version", "its Godot pack's directory is encrypted", "exit code 1")).noneMatch(VpmuRomJob::isKeyError);
  }

  @Test
  void resolvesErrors() {
    assertThat(VpmuRomJob.getError(List.of(), 2)).contains("2");
    assertThat(VpmuRomJob.getError(List.of("a", "Not built: b", "c"), 1)).isEqualTo("b c");
    assertThat(VpmuRomJob.getError(List.of("a", "b", "c", "d"), 1)).isEqualTo("b c d");
  }
}
