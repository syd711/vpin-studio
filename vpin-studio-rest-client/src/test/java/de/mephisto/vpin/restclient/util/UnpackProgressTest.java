package de.mephisto.vpin.restclient.util;

import net.sf.sevenzipjbinding.IOutCreateArchive7z;
import net.sf.sevenzipjbinding.IOutCreateCallback;
import net.sf.sevenzipjbinding.IOutItem7z;
import net.sf.sevenzipjbinding.ISequentialInStream;
import net.sf.sevenzipjbinding.SevenZip;
import net.sf.sevenzipjbinding.impl.OutItemFactory;
import net.sf.sevenzipjbinding.impl.RandomAccessFileOutStream;
import net.sf.sevenzipjbinding.util.ByteArrayStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

public class UnpackProgressTest {

  @TempDir
  File folder;

  @Test
  void reportsWrittenBytesOfTheArchive() throws Exception {
    File archive = createArchive();
    List<Double> outer = new ArrayList<>();
    List<Double> inner = new ArrayList<>();

    try (UnpackProgress ignored = UnpackProgress.start(outer::add)) {
      assertTrue(PackageUtil.unpackTargetFile(archive, new File(folder, "small.out"), "small.bin"));
      assertEquals(0.25, outer.getLast(), 0.01);

      try (UnpackProgress ignored2 = UnpackProgress.start(inner::add)) {
        assertTrue(PackageUtil.unpackTargetFolder(archive, new File(folder, "out"), "big", Collections.emptyList(), null));
      }
    }

    assertEquals(0.75, inner.getLast(), 0.01);
    assertEquals(1, outer.getLast());
    assertTrue(outer.size() > 50);
    assertEquals(outer.stream().sorted().toList(), outer);

    // nothing is tracked anymore
    int events = outer.size();
    PackageUtil.unpackTargetFolder(archive, new File(folder, "out2"), null, Collections.emptyList(), null);
    assertEquals(events, outer.size());
  }

  @Test
  void uploadProgressSupportsFilesLargerThan2GB() throws Exception {
    List<Double> events = new ArrayList<>();
    ProcessInputStream in = new ProcessInputStream(new ByteArrayInputStream(new byte[0]) {
      @Override
      public synchronized long skip(long n) {
        return n;
      }
    }, 4_000_000_000L);
    in.addListener(events::add);
    in.skip(3_000_000_000L);
    in.skip(1_000_000_000L);
    assertEquals(List.of(0.75, 1d), events);
  }

  @Test
  void reportsFilesAndBytesOf7zArchives() throws Exception {
    // the default folder of the native library is locked while another process uses it
    if (!SevenZip.isInitializedSuccessfully()) {
      SevenZip.initSevenZipFromPlatformJAR(Files.createTempDirectory("sevenzip").toFile());
    }

    File archive = new File(folder, "test.7z");
    byte[] data = new byte[300_000];
    try (RandomAccessFile file = new RandomAccessFile(archive, "rw");
         IOutCreateArchive7z out = SevenZip.openOutArchive7z()) {
      out.createArchive(new RandomAccessFileOutStream(file), 3, new IOutCreateCallback<>() {
        @Override
        public IOutItem7z getItemInformation(int index, OutItemFactory<IOutItem7z> factory) {
          IOutItem7z item = factory.createOutItem();
          item.setPropertyPath("pack/file" + index);
          item.setDataSize((long) data.length);
          return item;
        }

        @Override
        public ISequentialInStream getStream(int index) {
          return new ByteArrayStream(data, false);
        }

        @Override
        public void setOperationResult(boolean success) {
        }

        @Override
        public void setTotal(long total) {
        }

        @Override
        public void setCompleted(long complete) {
        }
      });
    }

    List<Double> events = new ArrayList<>();
    List<String> files = new ArrayList<>();
    UnzipChangeListener cancelAfterTwoFiles = new UnzipChangeListener() {
      @Override
      public boolean unzipping(String name, int index, int total) {
        files.add(name + " " + index + "/" + total);
        return index < 2;
      }

      @Override
      public void onError(String error) {
        fail(error);
      }
    };
    File target = new File(folder, "unpacked");
    try (UnpackProgress ignored = UnpackProgress.start(events::add)) {
      assertTrue(PackageUtil.unpackTargetFolder(archive, target, "pack", Collections.emptyList(), cancelAfterTwoFiles));
    }
    assertEquals(List.of("file0 0/3", "file1 1/3", "file2 2/3"), files);
    assertEquals(2d / 3, events.getLast(), 0.01);
    assertEquals(data.length, new File(target, "file1").length());
    assertFalse(new File(target, "file2").exists());

    try (UnpackProgress ignored = UnpackProgress.start(events::add)) {
      assertTrue(PackageUtil.unpackTargetFolder(archive, target, "pack", Collections.emptyList(), null));
    }
    assertEquals(1, events.getLast());
  }

  private File createArchive() throws Exception {
    File archive = new File(folder, "test.zip");
    try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
      out.putNextEntry(new ZipEntry("small.bin"));
      out.write(new byte[250_000]);
      out.closeEntry();
      out.putNextEntry(new ZipEntry("big/big.bin"));
      out.write(new byte[750_000]);
      out.closeEntry();
    }
    return archive;
  }
}
