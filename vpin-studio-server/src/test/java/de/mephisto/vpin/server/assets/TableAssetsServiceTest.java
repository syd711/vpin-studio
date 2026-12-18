package de.mephisto.vpin.server.assets;

import de.mephisto.vpin.connectors.assets.AssetDownloadListener;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.vps.VpsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TableAssetsServiceTest {

  @Mock
  private FrontendService frontendService;

  @Mock
  private VpsService vpsService;

  @Mock
  private TableAssetAdapterFactory tableAssetAdapterFactory;

  @InjectMocks
  private TableAssetsService tableAssetsService;

  // ---- download progress ----

  @Test
  @SuppressWarnings("unchecked")
  void download_reportsProgressWhileRunning(@TempDir File tempDir) throws Exception {
    TableAssetsAdapter<Game> adapter = mock(TableAssetsAdapter.class);
    TableAssetSource source = mock(TableAssetSource.class);
    when(source.getId()).thenReturn("my-source");
    when(adapter.getAssetSource()).thenReturn(source);
    when(frontendService.getTableAssetAdapter()).thenReturn(adapter);

    double[] progressDuringDownload = new double[2];
    doAnswer(invocation -> {
      AssetDownloadListener listener = invocation.getArgument(4);
      progressDuringDownload[0] = tableAssetsService.getDownloadProgress("download-1");
      listener.onProgress(50, 200);
      progressDuringDownload[1] = tableAssetsService.getDownloadProgress("download-1");
      ((OutputStream) invocation.getArgument(0)).write(new byte[200]);
      return null;
    }).when(adapter).writeAsset(any(OutputStream.class), any(TableAsset.class), eq(-1L), eq(-1L), any(AssetDownloadListener.class));

    TableAsset asset = new TableAsset();
    asset.setSourceId("my-source");
    asset.setName("asset.mp4");
    File target = new File(tempDir, "asset.mp4");

    tableAssetsService.download(asset, target, "download-1");

    assertEquals(-1, progressDuringDownload[0], "size unknown before the adapter reports it");
    assertEquals(0.25, progressDuringDownload[1], 0.0001);
    assertEquals(-1, tableAssetsService.getDownloadProgress("download-1"), "finished downloads are no longer tracked");
    assertEquals(200, target.length());
  }

  @Test
  @SuppressWarnings("unchecked")
  void download_failure_deletesIncompleteFileAndRethrows(@TempDir File tempDir) throws Exception {
    TableAssetsAdapter<Game> adapter = mock(TableAssetsAdapter.class);
    TableAssetSource source = mock(TableAssetSource.class);
    when(source.getId()).thenReturn("my-source");
    when(adapter.getAssetSource()).thenReturn(source);
    when(frontendService.getTableAssetAdapter()).thenReturn(adapter);
    doAnswer(invocation -> {
      ((OutputStream) invocation.getArgument(0)).write(new byte[100]);
      throw new java.io.IOException("connection reset");
    }).when(adapter).writeAsset(any(OutputStream.class), any(TableAsset.class), eq(-1L), eq(-1L), any(AssetDownloadListener.class));

    TableAsset asset = new TableAsset();
    asset.setSourceId("my-source");
    asset.setName("asset.mp4");
    File target = new File(tempDir, "asset.mp4");

    java.io.IOException e = assertThrows(java.io.IOException.class, () -> tableAssetsService.download(asset, target, "download-2"));
    assertEquals("connection reset", e.getMessage());
    assertFalse(target.exists(), "the incomplete file must be removed");
    assertEquals(-1, tableAssetsService.getDownloadProgress("download-2"));
  }

  @Test
  void download_unknownSource_throws(@TempDir File tempDir) {
    when(frontendService.getTableAssetAdapter()).thenReturn(null);
    TableAsset asset = new TableAsset();
    asset.setSourceId("unknown");

    assertThrows(IllegalStateException.class, () -> tableAssetsService.download(asset, new File(tempDir, "x.png")));
  }

  @Test
  void getDownloadProgress_unknownId() {
    assertEquals(-1, tableAssetsService.getDownloadProgress("unknown"));
  }

  // ---- testConnection ----

  @Test
  void testConnection_returnsFalse_whenNoAdaptersRegistered() {
    when(frontendService.getTableAssetAdapter()).thenReturn(null);

    boolean result = tableAssetsService.testConnection("unknown-source");

    assertFalse(result);
  }

  @Test
  @SuppressWarnings("unchecked")
  void testConnection_delegatesToMatchingAdapter() {
    TableAssetsAdapter<Game> adapter = mock(TableAssetsAdapter.class);
    TableAssetSource source = mock(TableAssetSource.class);
    when(source.getId()).thenReturn("my-source");
    when(adapter.getAssetSource()).thenReturn(source);
    when(adapter.testConnection()).thenReturn(true);
    when(frontendService.getTableAssetAdapter()).thenReturn(adapter);

    boolean result = tableAssetsService.testConnection("my-source");

    assertTrue(result);
    verify(adapter).testConnection();
  }

  @Test
  @SuppressWarnings("unchecked")
  void testConnection_returnsFalse_whenAdapterIdDoesNotMatch() {
    TableAssetsAdapter<Game> adapter = mock(TableAssetsAdapter.class);
    TableAssetSource source = mock(TableAssetSource.class);
    when(source.getId()).thenReturn("other-source");
    when(adapter.getAssetSource()).thenReturn(source);
    when(frontendService.getTableAssetAdapter()).thenReturn(adapter);

    boolean result = tableAssetsService.testConnection("my-source");

    assertFalse(result);
    verify(adapter, never()).testConnection();
  }

  // ---- invalidateMediaCache ----

  @Test
  void invalidateMediaCache_returnsTrue_whenNoAdapters() {
    when(frontendService.getTableAssetAdapter()).thenReturn(null);

    boolean result = tableAssetsService.invalidateMediaCache("any-source");

    assertTrue(result);
  }

  @Test
  @SuppressWarnings("unchecked")
  void invalidateMediaCache_callsInvalidateOnMatchingAdapter() {
    TableAssetsAdapter<Game> adapter = mock(TableAssetsAdapter.class);
    TableAssetSource source = mock(TableAssetSource.class);
    when(source.getId()).thenReturn("src1");
    when(adapter.getAssetSource()).thenReturn(source);
    when(frontendService.getTableAssetAdapter()).thenReturn(adapter);

    boolean result = tableAssetsService.invalidateMediaCache("src1");

    assertTrue(result);
    verify(adapter).invalidateMediaCache();
  }

  // ---- invalidateMediaSources ----

  @Test
  @SuppressWarnings("unchecked")
  void invalidateMediaSources_rebuildsAdapterList() {
    TableAssetSource source1 = mock(TableAssetSource.class);
    TableAssetsAdapter<Game> adapter1 = mock(TableAssetsAdapter.class);
    when(tableAssetAdapterFactory.createAdapter(vpsService, source1)).thenReturn(adapter1);

    tableAssetsService.invalidateMediaSources(List.of(source1));

    verify(tableAssetAdapterFactory).createAdapter(vpsService, source1);
  }

  @Test
  @SuppressWarnings("unchecked")
  void invalidateMediaSources_clearsOldAdapters() {
    // Prime with one adapter first
    TableAssetSource old = mock(TableAssetSource.class);
    TableAssetsAdapter<Game> oldAdapter = mock(TableAssetsAdapter.class);
    when(tableAssetAdapterFactory.createAdapter(vpsService, old)).thenReturn(oldAdapter);
    tableAssetsService.invalidateMediaSources(List.of(old));

    // Now replace with an empty list
    tableAssetsService.invalidateMediaSources(List.of());

    // The old adapter should no longer be used for testConnection
    when(frontendService.getTableAssetAdapter()).thenReturn(null);
    assertFalse(tableAssetsService.testConnection("any"));
  }

  // ---- get ----

  @Test
  void get_returnsEmpty_whenNoAdapters() throws Exception {
    when(frontendService.getTableAssetAdapter()).thenReturn(null);

    Optional<?> result = tableAssetsService.get(null,
        de.mephisto.vpin.restclient.frontend.EmulatorType.VisualPinball,
        "playfield", null, "folder", "file.png");

    assertTrue(result.isEmpty());
  }

  // ---- download ----

  @Test
  void download_replacesExistingFile(@TempDir Path folder) throws Exception {
    File target = folder.resolve("table.mp3").toFile();
    Files.writeString(target.toPath(), "old");
    TableAsset asset = registerAdapter((out) -> out.write("new".getBytes()));

    tableAssetsService.download(asset, target);

    assertEquals("new", Files.readString(target.toPath()));
  }

  @Test
  void download_keepsExistingFile_whenDownloadFails(@TempDir Path folder) throws Exception {
    File target = folder.resolve("table.mp3").toFile();
    Files.writeString(target.toPath(), "old");
    TableAsset asset = registerAdapter((out) -> {
      out.write("ne".getBytes());
      throw new IOException("connection lost");
    });

    assertThrows(IOException.class, () -> tableAssetsService.download(asset, target));

    assertEquals("old", Files.readString(target.toPath()));
  }

  private interface AssetWriter {
    void write(OutputStream out) throws IOException;
  }

  @SuppressWarnings("unchecked")
  private TableAsset registerAdapter(AssetWriter writer) throws Exception {
    TableAssetSource source = new TableAssetSource();
    source.setId("src");
    TableAssetsAdapter<Game> adapter = mock(TableAssetsAdapter.class);
    when(adapter.getAssetSource()).thenReturn(source);
    when(frontendService.getTableAssetAdapter()).thenReturn(adapter);
    doAnswer(invocation -> {
      writer.write(invocation.getArgument(0));
      return null;
    }).when(adapter).writeAsset(any(), any(), anyLong(), anyLong(), any());

    TableAsset asset = new TableAsset();
    asset.setSourceId("src");
    asset.setName("table.mp3");
    return asset;
  }
}
