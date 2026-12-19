package de.mephisto.vpin.server.assets;

import de.mephisto.vpin.commons.utils.CommonImageUtil;
import de.mephisto.vpin.connectors.assets.AssetDownloadListener;
import de.mephisto.vpin.connectors.assets.AssetLookupStrategy;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.converter.WebmToApngConverter;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.vps.VpsService;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

@Service
public class TableAssetsService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private VpsService vpsService;

  @Autowired
  private TableAssetAdapterFactory tableAssetAdapterFactory;

  private final List<TableAssetsAdapter<Game>> tableAssetsAdapters = new ArrayList<>();

  private final ExecutorService executorService = Executors.newCachedThreadPool();

  public List<TableAsset> search(@Nullable TableAssetSource source,
                                 @NonNull EmulatorType emulatorType,
                                 @NonNull String screenSegment,
                                 @Nullable Game game,
                                 @NonNull String term) throws Exception {
    List<TableAsset> result = new ArrayList<>();
    List<Callable<List<TableAsset>>> tasks = new ArrayList<>();

    List<TableAssetsAdapter<Game>> applicableAdapters = getAllAdapters().stream()
        .filter(a -> a.getAssetSource().isEnabled())
        .filter(a -> a.getAssetSource().getLookupStrategy().equals(AssetLookupStrategy.autoDetect) || a.getAssetSource().supportsScreen(screenSegment))
        .collect(Collectors.toList());

    if (source != null) {
      Optional<TableAssetsAdapter<Game>> matchingSource = applicableAdapters.stream()
          .filter(a -> a.getAssetSource().isEnabled())
          .filter(a -> a.getAssetSource().getId().equals(source.getId()))
          .findFirst();
      applicableAdapters.clear();
      if (matchingSource.isPresent()) {
        applicableAdapters.add(matchingSource.get());
      }
    }

    applicableAdapters.forEach(adapter -> {
      tasks.add(() -> {
        try {
          return adapter.search(emulatorType.name(), screenSegment, game, term);
        }
        catch (Exception e) {
          LOG.error("Asset search using {} failed: {}", adapter, e.getMessage(), e);
        }
        return Collections.emptyList();
      });
    });

    List<Future<List<TableAsset>>> searches = executorService.invokeAll(tasks);
    for (Future<List<TableAsset>> search : searches) {
      List<TableAsset> tableAssets = search.get(15, TimeUnit.SECONDS);
      result.addAll(tableAssets);
    }
    return result.stream().filter(Objects::nonNull).collect(Collectors.toList());
  }

  public Optional<TableAsset> get(@Nullable TableAssetSource source,
                                  @NonNull EmulatorType emulatorType,
                                  @NonNull String screenSegment,
                                  @Nullable Game game,
                                  @NonNull String folder,
                                  @NonNull String name) throws Exception {
    Optional<TableAssetsAdapter<Game>> adapter = getAllAdapters().stream().filter(a -> source == null || a.getAssetSource().getId().equalsIgnoreCase(source.getId())).findFirst();
    if (adapter.isPresent()) {
      TableAssetsAdapter<Game> tableAssetsAdapter = adapter.get();
      return tableAssetsAdapter.get(emulatorType.name(), screenSegment, game, folder, name);
    }
    return Optional.empty();
  }

  /**
   * Progress of the running downloads, by the download id the client passed, see {@link #getDownloadProgress(String)}.
   */
  private final Map<String, DownloadProgress> downloadProgress = new ConcurrentHashMap<>();

  public File download(@NonNull TableAsset asset, @NonNull File target) throws Exception {
    return download(asset, target, null);
  }

  /**
   * Downloads the asset into the target file. The asset is downloaded into a temporary file first,
   * so an existing target file is only replaced once the download was successful.
   *
   * @param downloadId optional id chosen by the client to poll the progress of this download with {@link #getDownloadProgress(String)}
   * @return the downloaded file, which differs from the target when a WebP image has been converted to PNG or a WebM
   * video for the wheel or logo screen to APNG
   * @throws Exception when the asset source is unknown or the download failed
   */
  public File download(@NonNull TableAsset asset, @NonNull File target, @Nullable String downloadId) throws Exception {
    String assetSourceId = asset.getSourceId();
    TableAssetsAdapter<Game> adapter = getAllAdapters().stream()
        .filter(a -> a.getAssetSource().getId().equalsIgnoreCase(assetSourceId))
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("Unknown asset source \"" + assetSourceId + "\""));

    AssetDownloadListener listener = null;
    if (downloadId != null) {
      DownloadProgress progress = new DownloadProgress();
      downloadProgress.put(downloadId, progress);
      listener = progress::update;
    }
    File tempFile = new File(FileUtils.getTempDirectory(), "vpin-studio-asset-" + UUID.randomUUID() + ".tmp");
    File apngFile = null;
    try {
      try (FileOutputStream fileOutputStream = new FileOutputStream(tempFile)) {
        adapter.writeAsset(fileOutputStream, asset, -1, -1, listener);
      }
      // converted before the existing target is replaced, so it is kept when the conversion fails
      if (isApngScreen(asset) && WebmToApngConverter.isWebm(tempFile)) {
        apngFile = new File(FileUtils.getTempDirectory(), "vpin-studio-asset-" + UUID.randomUUID() + ".apng");
        WebmToApngConverter.convert(tempFile, apngFile);
        FileUtils.deleteQuietly(tempFile);
        tempFile = apngFile;
        if (!"apng".equalsIgnoreCase(FilenameUtils.getExtension(target.getName()))) {
          target = new File(target.getParentFile(), FilenameUtils.getBaseName(target.getName()) + ".apng");
        }
      }
      if (target.exists()) {
        LOG.info("Asset \"{}\" already exists and will be replaced.", target.getName());
        if (!target.delete()) {
          throw new IOException("Failed to replace the existing asset " + target.getName() + ", it may be in use.");
        }
      }
      FileUtils.moveFile(tempFile, target);
    }
    catch (Exception e) {
      LOG.error("Failed to download {}: {}", asset.getName(), e.getMessage(), e);
      throw e;
    }
    finally {
      FileUtils.deleteQuietly(tempFile);
      if (apngFile != null) {
        FileUtils.deleteQuietly(apngFile);
      }
      if (downloadId != null) {
        downloadProgress.remove(downloadId);
      }
    }
    LOG.info("Downloaded file {}", target.getAbsolutePath());
    return CommonImageUtil.convertWebPToPngIfNeeded(target);
  }

  /**
   * The frontends only support images for the wheel and logo, so WebM videos for these screens are converted to APNG.
   */
  public static boolean isApngScreen(@NonNull TableAsset asset) {
    VPinScreen screen = asset.getScreen() != null ? VPinScreen.valueOfSegment(asset.getScreen()) : null;
    return VPinScreen.Wheel.equals(screen) || VPinScreen.Logo.equals(screen);
  }

  /**
   * @return the progress of the running download between 0 and 1, or -1 when its size is unknown
   * or no download with this id is running (not yet started or already finished)
   */
  public double getDownloadProgress(@NonNull String downloadId) {
    DownloadProgress progress = downloadProgress.get(downloadId);
    return progress != null ? progress.getProgress() : -1;
  }

  public void download(@NonNull OutputStream out, @NonNull TableAsset tableAsset, long start, long length) throws Exception {
    String assetSourceId = tableAsset.getSourceId();
    Optional<TableAssetsAdapter<Game>> adapter = getAllAdapters().stream().filter(a -> a.getAssetSource().getId().equalsIgnoreCase(assetSourceId)).findFirst();
    if (adapter.isPresent()) {
      adapter.get().writeAsset(out, tableAsset, start, length);
    }
  }

  public boolean testConnection(@NonNull String assetSourceId) {
    Optional<TableAssetsAdapter<Game>> adapter = getAllAdapters().stream().filter(a -> a.getAssetSource().getId().equalsIgnoreCase(assetSourceId)).findFirst();
    return adapter.map(TableAssetsAdapter::testConnection).orElse(false);
  }

  public boolean testConnection(@NonNull TableAssetSource source) {
    return tableAssetAdapterFactory.createAdapter(vpsService, source).testConnection();
  }

  public boolean invalidateMediaCache(@NonNull String assetSourceId) {
    Optional<TableAssetsAdapter<Game>> adapter = getAllAdapters().stream().filter(a -> a.getAssetSource().getId().equalsIgnoreCase(assetSourceId)).findFirst();
    if (adapter.isPresent()) {
      adapter.get().invalidateMediaCache();
      LOG.info("Invalidated media cache.");
    }
    tableAssetsAdapters.forEach(TableAssetsAdapter::invalidateMediaCache);
    return true;
  }

  public void invalidateMediaSources(List<TableAssetSource> tableAssetSources) {
    tableAssetsAdapters.clear();
    tableAssetSources.forEach(source -> {
      tableAssetsAdapters.add(tableAssetAdapterFactory.createAdapter(vpsService, source));
    });
  }

  private List<TableAssetsAdapter<Game>> getAllAdapters() {
    List<TableAssetsAdapter<Game>> result = new ArrayList<>();
    TableAssetsAdapter<Game> adapter = frontendService.getTableAssetAdapter();
    if (adapter != null) {
      result.add(adapter);
    }
    result.addAll(tableAssetsAdapters);
    return result;
  }

  private static class DownloadProgress {
    private volatile long bytesWritten;
    private volatile long totalBytes = -1;

    void update(long bytesWritten, long totalBytes) {
      this.totalBytes = totalBytes;
      this.bytesWritten = bytesWritten;
    }

    double getProgress() {
      long total = totalBytes;
      return total > 0 ? Math.min(1d, (double) bytesWritten / total) : -1;
    }
  }
}
