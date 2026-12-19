package de.mephisto.vpin.server.vpinmame;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class ParentRomResolverTest {

  @TempDir
  Path tempDir;

  private File zip(String name, long size) throws Exception {
    File file = tempDir.resolve(name).toFile();
    try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
      raf.setLength(size);
    }
    return file;
  }

  @Test
  void cloneList_resolvesNonPrefixParents() throws Exception {
    File clone = zip("tz_94ch.zip", 300_000);
    File parent = zip("tz_92.zip", 3_000_000);

    assertThat(ParentRomResolver.findParentRom(clone, Map.of("tz_94ch", "tz_92"))).isEqualTo(parent);
  }

  @Test
  void cloneList_parentMissing() throws Exception {
    File clone = zip("tz_94ch.zip", 300_000);
    zip("tz_9.zip", 3_000_000);

    // the clone list is authoritative, no heuristic fallback
    assertThat(ParentRomResolver.findParentRom(clone, Map.of("tz_94ch", "tz_92"))).isNull();
  }

  @Test
  void cloneList_parentRomItself() throws Exception {
    File parent = zip("afm_113.zip", 300_000);
    zip("afm_11.zip", 3_000_000);

    assertThat(ParentRomResolver.findParentRom(parent, Map.of("afm_113b", "afm_113"))).isNull();
  }

  @Test
  void heuristic_smallCloneWithLargerPrefixParent() throws Exception {
    File clone = zip("AFM_113b.zip", 200_000);
    File parent = zip("afm_113.zip", 1_500_000);

    assertThat(ParentRomResolver.findParentRom(clone, Map.of())).isEqualTo(parent);
  }

  @Test
  void heuristic_completeSetsHaveNoParent() throws Exception {
    // a full set: big zip
    File full = zip("mm_109c.zip", 2_500_000);
    zip("mm_10.zip", 6_000_000);
    assertThat(ParentRomResolver.findParentRom(full, Map.of())).isNull();

    // similar sizes: two full sets that share a prefix
    File other = zip("ft_l5.zip", 500_000);
    zip("ft_l.zip", 700_000);
    assertThat(ParentRomResolver.findParentRom(other, Map.of())).isNull();
  }

  @Test
  void missingRom() {
    assertThat(ParentRomResolver.findParentRom(tempDir.resolve("nope.zip").toFile(), Map.of())).isNull();
  }
}
