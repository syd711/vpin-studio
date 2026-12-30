package de.mephisto.vpin.server.altcolor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class SerumConverterServiceTest {

  @TempDir
  Path dir;

  private int downloads;
  private byte[] archive = "damaged".getBytes();
  private SerumConverterService service;
  private File target;

  @BeforeEach
  void setup() {
    service = new SerumConverterService() {
      @Override
      File getFolder() {
        return dir.resolve("libserum").toFile();
      }

      @Override
      byte[] download(String url) {
        downloads++;
        return archive;
      }
    };
    assumeTrue(service.isSupported());
    target = dir.resolve("serum/rom/rom.cROMc").toFile();
  }

  @Test
  void serumV1AndDamagedFilesAreRefusedWithoutDownload() throws Exception {
    File v1 = Files.write(dir.resolve("v1.cRZ"), CRZFileTest.cRZ(13)).toFile();
    assertThatThrownBy(() -> service.convert(v1, target)).isInstanceOf(IOException.class).hasMessageContaining("v1.cRZ");
    File damaged = Files.write(dir.resolve("damaged.cRZ"), new byte[10]).toFile();
    assertThatThrownBy(() -> service.convert(damaged, target)).isInstanceOf(IOException.class).hasMessageContaining("damaged.cRZ");
    assertThat(downloads).isZero();
    assertThat(target).doesNotExist();
  }

  @Test
  void damagedDownloadIsNotUsed() throws Exception {
    File crz = Files.write(dir.resolve("rom.cRZ"), CRZFileTest.cRZ(16)).toFile();
    for (int i = 1; i <= 2; i++) {
      assertThatThrownBy(() -> service.convert(crz, target)).isInstanceOf(IOException.class);
      assertThat(downloads).isEqualTo(i);
    }
    assertThat(dir.resolve("libserum")).doesNotExist();
    assertThat(target).doesNotExist();
  }

  /**
   * Downloads libserum and converts a real file, colorizations must not be part of the repository:
   * {@code -Dserum.crz=<file>}
   */
  @Test
  @EnabledIfSystemProperty(named = "serum.crz", matches = ".+")
  void realFileIsConverted() throws Exception {
    // the installation folder of a table may have any name
    Path folder = Files.createDirectories(dir.resolve("Tisch für Größe 日本"));
    File crz = Files.copy(Path.of(System.getProperty("serum.crz")), folder.resolve("rom.cRZ")).toFile();
    target = folder.resolve("rom.cROMc").toFile();
    SerumConverterService real = new SerumConverterService() {
      @Override
      File getFolder() {
        return dir.resolve("libserum").toFile();
      }
    };

    real.convert(crz, target);

    assertThat(CROMcFile.readSerumVersion(target)).isEqualTo(CROMcFile.SERUM_V2);
    assertThat(folder.toFile().list()).containsExactlyInAnyOrder("rom.cRZ", "rom.cROMc");
    assertThat(dir.resolve("libserum/staging")).doesNotExist();
    String copy = System.getProperty("serum.out");
    if (copy != null) {
      Files.copy(target.toPath(), Path.of(copy));
    }

    // a file libserum can not load
    Files.write(crz.toPath(), CRZFileTest.cRZ(16));
    byte[] previous = Files.readAllBytes(target.toPath());
    assertThatThrownBy(() -> real.convert(crz, target)).isInstanceOf(IOException.class).hasMessageContaining("rom.cRZ");
    assertThat(target).hasBinaryContent(previous);
  }
}
