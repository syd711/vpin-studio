package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.preferences.BackupSettings;
import de.mephisto.vpin.server.backups.adapters.vpa.TableBackupAdapterVpa;
import de.mephisto.vpin.server.backups.adapters.vpa.VpaService;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.invocation.InvocationOnMock;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Guards the rules that keep existing backups safe: a backup only replaces the previous backups of the same table,
 * and only after it has been written completely.
 */
public class TableBackupAdapterVpaTest {

  static {
    // the trash bin falls back to a plain delete, the test files must not end up in the recycle bin
    System.setProperty("java.awt.headless", "true");
  }

  @TempDir
  File folder;

  @TempDir
  File gameFolder;

  private VpaService vpaService;
  private BackupSourceAdapter sourceAdapter;
  private BackupSource source;
  private final List<BackupDescriptor> existing = new ArrayList<>();

  @BeforeEach
  void setUp() {
    VpaArchiveUtil.setLegacyPasswords(List.of("test"));
    vpaService = mock(VpaService.class);
    when(vpaService.openArchive(any())).thenAnswer(i -> VpaArchiveUtil.createZipFile(i.getArgument(0)));

    source = new BackupSource();
    source.setLocation(folder.getAbsolutePath());
    sourceAdapter = mock(BackupSourceAdapter.class);
    when(sourceAdapter.getBackupSource()).thenReturn(source);
    when(sourceAdapter.getBackupDescriptors()).thenAnswer(i -> new ArrayList<>(existing));
  }

  @AfterEach
  void tearDown() {
    VpaArchiveUtil.setLegacyPasswords(List.of());
  }

  @Test
  void createsBackupNamedAfterDisplayName() throws Exception {
    Game game = game("AC/DC (Premium)", "acdc_premium.vpx");
    zipsFile(game, "table");

    JobDescriptor job = run(game, settings(true));

    assertThat(job.getError()).isNull();
    assertThat(new File(folder, "AC-DC (Premium).vpa")).isFile();
    assertThat(folder.list()).containsExactly("AC-DC (Premium).vpa");
    // readable without an account, even if the login for backups of older versions is still set
    try (net.lingala.zip4j.ZipFile zip = new net.lingala.zip4j.ZipFile(new File(folder, "AC-DC (Premium).vpa"))) {
      assertThat(zip.isEncrypted()).isFalse();
      assertThat(VpaArchiveUtil.readStringFromZip(zip, "acdc_premium.vpx")).isEqualTo("table");
    }
  }

  @Test
  void overwriteReplacesOwnBackupsOnly() throws Exception {
    Game game = game("Medieval Madness", "mm_vpw.vpx");
    File own = existingBackup("Medieval Madness.vpa", "mm_vpw.vpx", "old");
    File ownLegacy = existingBackup("Medieval Madness (1).vpa", "mm_vpw.vpx", "older");
    File otherVersion = existingBackup("Medieval Madness (2).vpa", "mm_other.vpx", "other table");
    zipsFile(game, "new");

    JobDescriptor job = run(game, settings(true));

    assertThat(job.getError()).isNull();
    assertThat(own).isFile();
    assertThat(Files.readAllBytes(own.toPath())).isNotEqualTo("old".getBytes(StandardCharsets.UTF_8));
    assertThat(ownLegacy).doesNotExist();
    assertThat(otherVersion).hasContent("other table");
  }

  @Test
  void neverWritesOverTheBackupOfAnotherTable() throws Exception {
    Game game = game("Medieval Madness", "mm_vpw.vpx");
    File other = existingBackup("Medieval Madness.vpa", "mm_other.vpx", "other table");
    zipsFile(game, "new");

    JobDescriptor job = run(game, settings(true));

    assertThat(job.getError()).isNull();
    assertThat(other).hasContent("other table");
    assertThat(new File(folder, "Medieval Madness (1).vpa")).isFile();
  }

  @Test
  void withoutOverwriteTheOwnBackupIsKept() throws Exception {
    Game game = game("Medieval Madness", "mm_vpw.vpx");
    File own = existingBackup("Medieval Madness.vpa", "mm_vpw.vpx", "old");
    zipsFile(game, "new");

    JobDescriptor job = run(game, settings(false));

    assertThat(job.getError()).isNull();
    assertThat(own).hasContent("old");
    assertThat(new File(folder, "Medieval Madness (1).vpa")).isFile();
  }

  @Test
  void cancelKeepsPreviousBackup() throws Exception {
    Game game = game("Medieval Madness", "mm_vpw.vpx");
    File own = existingBackup("Medieval Madness.vpa", "mm_vpw.vpx", "old");
    JobDescriptor job = new JobDescriptor();
    doAnswer(i -> {
      job.setCancelled(true);
      consumer(i).accept(gameFile("new"), "mm_vpw.vpx");
      return null;
    }).when(vpaService).createBackup(any(), any(), any(), any(), any());

    adapter(game, settings(true)).createBackup(job);

    assertThat(own).hasContent("old");
    assertThat(folder.list()).containsExactly("Medieval Madness.vpa");
  }

  @Test
  void failingFileFailsTheBackupAndKeepsPreviousBackup() throws Exception {
    Game game = game("Medieval Madness", "mm_vpw.vpx");
    File own = existingBackup("Medieval Madness.vpa", "mm_vpw.vpx", "old");
    doAnswer(i -> {
      consumer(i).accept(new File(gameFolder, "missing.vpx"), "missing.vpx");
      return null;
    }).when(vpaService).createBackup(any(), any(), any(), any(), any());

    JobDescriptor job = run(game, settings(true));

    assertThat(job.getError()).contains("missing.vpx");
    assertThat(own).hasContent("old");
    assertThat(folder.list()).containsExactly("Medieval Madness.vpa");
  }

  @Test
  void missingFolderFailsTheBackup() throws Exception {
    source.setLocation(new File(folder, "unmounted").getAbsolutePath());
    Game game = game("Medieval Madness", "mm_vpw.vpx");

    JobDescriptor job = run(game, settings(true));

    assertThat(job.getError()).isNotNull();
    verify(vpaService, never()).createBackup(any(), any(), any(), any(), any());
  }

  //------------------------------------------------------------------------

  private JobDescriptor run(Game game, BackupSettings settings) {
    JobDescriptor job = new JobDescriptor();
    adapter(game, settings).createBackup(job);
    return job;
  }

  private TableBackupAdapterVpa adapter(Game game, BackupSettings settings) {
    return new TableBackupAdapterVpa(vpaService, sourceAdapter, game, new TableDetails(), settings, Locale.ENGLISH, manifest -> false);
  }

  private void zipsFile(Game game, String content) throws Exception {
    File file = gameFile(content);
    doAnswer(i -> {
      consumer(i).accept(file, game.getGameFileName());
      return null;
    }).when(vpaService).createBackup(any(), any(), any(), any(), any());
  }

  @SuppressWarnings("unchecked")
  private static BiConsumer<File, String> consumer(InvocationOnMock invocation) {
    return invocation.getArgument(2);
  }

  private File gameFile(String content) throws Exception {
    File file = new File(gameFolder, "table.vpx");
    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
    return file;
  }

  private File existingBackup(String filename, String gameFileName, String content) throws Exception {
    File file = new File(folder, filename);
    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
    TableDetails manifest = new TableDetails();
    manifest.setGameFileName(gameFileName);
    existing.add(new BackupDescriptor(source, manifest, null, Instant.now(), filename, file.getAbsolutePath(), file.length()));
    return file;
  }

  private static Game game(String displayName, String gameFileName) {
    Game game = mock(Game.class);
    when(game.getGameDisplayName()).thenReturn(displayName);
    when(game.getGameFileName()).thenReturn(gameFileName);
    return game;
  }

  private static BackupSettings settings(boolean overwrite) {
    BackupSettings settings = new BackupSettings();
    settings.setOverwriteBackup(overwrite);
    return settings;
  }
}
