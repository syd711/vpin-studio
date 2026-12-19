package de.mephisto.vpin.server.converter;

import de.mephisto.vpin.restclient.util.OSUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class WebmToApngConverterTest {

  @TempDir
  File tempDir;

  @Test
  void isWebm_detectsTheEbmlHeader() throws Exception {
    File webm = new File(tempDir, "wheel.apng");
    Files.write(webm.toPath(), new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x01});
    assertTrue(WebmToApngConverter.isWebm(webm));

    File png = new File(tempDir, "wheel.png");
    Files.write(png.toPath(), new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D});
    assertFalse(WebmToApngConverter.isWebm(png));

    File tooShort = new File(tempDir, "short.webm");
    Files.write(tooShort.toPath(), new byte[]{0x1A, 0x45});
    assertFalse(WebmToApngConverter.isWebm(tooShort));
    assertFalse(WebmToApngConverter.isWebm(new File(tempDir, "missing.webm")));
  }

  @Test
  void getAlphaDecoder_usesLibvpxForVp8AndVp9Only() {
    assertEquals("libvpx", WebmToApngConverter.getAlphaDecoder("vp8"));
    assertEquals("libvpx-vp9", WebmToApngConverter.getAlphaDecoder("VP9"));
    assertNull(WebmToApngConverter.getAlphaDecoder("av1"));
  }

  @Test
  void getFilter_limitsTheFrameRateOnlyWhenItIsTooHigh() {
    String stream = "Video: vp9 (Profile 0), yuv420p(tv, progressive), 1080x1080, SAR 1:1 DAR 1:1, %s fps, 60 tbr, 1k tbn";
    assertTrue(WebmToApngConverter.getFilter(stream.formatted("60")).startsWith("fps=30,scale="));
    assertTrue(WebmToApngConverter.getFilter(stream.formatted("29.97")).startsWith("scale="));
    assertTrue(WebmToApngConverter.getFilter("Video: vp9, 200x200").startsWith("scale="));
  }

  @Test
  void convert_keepsTheTransparencyAndScalesDown() throws Exception {
    File ffmpeg = new File("../resources/ffmpeg.exe");
    assumeTrue(OSUtil.isWindows() && ffmpeg.exists(), "the bundled ffmpeg is required");

    File webm = new File(tempDir, "wheel.webm");
    Process process = new ProcessBuilder(ffmpeg.getAbsolutePath(), "-hide_banner", "-loglevel", "error", "-y",
        "-f", "lavfi", "-i", "color=c=red@0.0:s=800x600:d=1:r=60,format=rgba",
        "-c:v", "libvpx-vp9", "-pix_fmt", "yuva420p", "-auto-alt-ref", "0", webm.getAbsolutePath())
        .redirectErrorStream(true).start();
    process.getInputStream().readAllBytes();
    assertTrue(process.waitFor(1, TimeUnit.MINUTES));
    assertTrue(WebmToApngConverter.isWebm(webm));

    File apng = new File(tempDir, "wheel.apng");
    WebmToApngConverter.convert(webm, apng);

    byte[] bytes = Files.readAllBytes(apng.toPath());
    assertEquals('P', bytes[1]);
    // IHDR: width and height at offset 16 and 20, color type at 25 (6 = RGBA)
    assertEquals(512, readInt(bytes, 16));
    assertEquals(384, readInt(bytes, 20));
    assertEquals(6, bytes[25]);
    String content = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
    assertTrue(content.contains("acTL"), "the file is no animated PNG");
    // acTL data after the chunk type: frame count, then plays (0 = endless)
    int acTL = content.indexOf("acTL");
    assertEquals(30, readInt(bytes, acTL + 4), "the frame rate is not limited");
    assertEquals(0, readInt(bytes, acTL + 8));
  }

  @Test
  void convert_failsForFilesWithoutVideo() throws Exception {
    assumeTrue(OSUtil.isWindows() && new File("../resources/ffmpeg.exe").exists(), "the bundled ffmpeg is required");
    File broken = new File(tempDir, "broken.webm");
    Files.write(broken.toPath(), List.of("no video"));
    assertThrows(Exception.class, () -> WebmToApngConverter.convert(broken, new File(tempDir, "broken.apng")));
  }

  private static int readInt(byte[] bytes, int offset) {
    return ((bytes[offset] & 0xFF) << 24) | ((bytes[offset + 1] & 0xFF) << 16) | ((bytes[offset + 2] & 0xFF) << 8) | (bytes[offset + 3] & 0xFF);
  }
}
