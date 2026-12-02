package de.mephisto.vpin.server.backups;

import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.server.backups.adapters.vpa.BackupSourceAdapterFolder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class BackupSourceAdapterFolderTest {

  static {
    // the trash bin falls back to a plain delete, the test files must not end up in the recycle bin
    System.setProperty("java.awt.headless", "true");
  }

  @TempDir
  File folder;

  private BackupSourceAdapterFolder adapter() {
    BackupSource source = new BackupSource();
    source.setLocation(folder.getAbsolutePath());
    return new BackupSourceAdapterFolder(source);
  }

  @Test
  void unreadableBackupsAreStillListed() throws Exception {
    Files.writeString(new File(folder, "Broken Table.vpa").toPath(), "not a zip");

    Collection<BackupDescriptor> descriptors = adapter().getBackupDescriptors();

    assertThat(descriptors).hasSize(1);
    BackupDescriptor descriptor = descriptors.iterator().next();
    assertThat(descriptor.getFilename()).isEqualTo("Broken Table.vpa");
    assertThat(descriptor.getTableDetails().getGameDisplayName()).isEqualTo("Broken Table");
    assertThat(descriptor.getTableDetails().getGameFileName()).isNull();
    assertThat(descriptor.getPackageInfo()).isNull();
  }

  @Test
  void listingIsASnapshot() throws Exception {
    Files.writeString(new File(folder, "A.vpa").toPath(), "x");
    BackupSourceAdapterFolder adapter = adapter();

    Collection<BackupDescriptor> descriptors = adapter.getBackupDescriptors();
    adapter.invalidate();

    assertThat(descriptors).hasSize(1);
  }

  @Test
  void newFilesAppearAfterInvalidation() throws Exception {
    BackupSourceAdapterFolder adapter = adapter();
    assertThat(adapter.getBackupDescriptors()).isEmpty();

    Files.writeString(new File(folder, "A.vpa").toPath(), "x");
    assertThat(adapter.getBackupDescriptors()).isEmpty();

    adapter.invalidate();
    assertThat(adapter.getBackupDescriptors()).hasSize(1);
  }

  @Test
  void deleteRemovesFileAndCacheEntry() throws Exception {
    File file = new File(folder, "A.vpa");
    Files.writeString(file.toPath(), "x");
    BackupSourceAdapterFolder adapter = adapter();
    BackupDescriptor descriptor = adapter.getBackupDescriptors().iterator().next();

    assertThat(adapter.delete(descriptor)).isTrue();

    assertThat(file).doesNotExist();
    assertThat(adapter.getBackupDescriptors()).isEmpty();
  }

  @Test
  void filenamesOutsideOfTheFolderAreRejected() {
    BackupSourceAdapterFolder adapter = adapter();
    BackupDescriptor outside = new BackupDescriptor(null, new TableDetails(), null, Instant.now(), "..\\..\\other.vpa", null, 0);

    assertThat(adapter.delete(outside)).isFalse();
    assertThat(adapter.export(outside)).isNull();
    assertThatThrownBy(() -> adapter.getBackupInputStream(outside)).isInstanceOf(java.io.IOException.class);
  }
}
