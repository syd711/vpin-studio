package de.mephisto.vpin.server.frontend;

import de.mephisto.vpin.connectors.assets.AssetDownloadListener;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetsAdapter;
import de.mephisto.vpin.server.games.Game;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class CacheTableAssetsAdapter implements TableAssetsAdapter<Game> {

  private static final int CACHE_SIZE = 300;

  private final TableAssetsAdapter<Game> delegate;

  private final List<TableAssetCacheResult> cache = new ArrayList<>();

  public CacheTableAssetsAdapter(TableAssetsAdapter<Game> delegate) {
    this.delegate = delegate;
  }

  @Override
  public TableAssetSource getAssetSource() {
    return delegate.getAssetSource();
  }

  @Override
  public Optional<TableAsset> get(String emulatorName, String screenSegment, @Nullable Game game, String folder, String name) throws Exception {
    return delegate.get(emulatorName, screenSegment, game, folder, name);
  }

  private synchronized TableAssetCacheResult getCached(String screenSegment, String term) {
    for (TableAssetCacheResult s : this.cache) {
      if (s.term.equals(term) && s.screen.equals(screenSegment)) {
        return s;
      }
    }

    if (!StringUtils.isEmpty(term) && term.trim().contains(" ")) {
      term = term.split(" ")[0];
      for (TableAssetCacheResult s : this.cache) {
        if (s.term.equals(term) && s.screen.equals(screenSegment)) {
          return s;
        }
      }
    }

    return null;
  }

  @Override
  public List<TableAsset> search(String emulatorName, String screenSegment, @Nullable Game game, String term) throws Exception {

    TableAssetCacheResult cached = getCached(screenSegment, term);
    if (cached != null) {
      return cached.result;
    }

    cached = new TableAssetCacheResult();
    cached.term = term;
    cached.screen = screenSegment;
    cached.result = delegate.search(emulatorName, screenSegment, game, term);
    addCached(cached);
    return cached.result;
  }

  @Override
  public void writeAsset(@NonNull OutputStream out, @NonNull TableAsset tableAsset, long start, long end) throws Exception {
    delegate.writeAsset(out, tableAsset, start, end);
  }

  @Override
  public void writeAsset(@NonNull OutputStream out, @NonNull TableAsset tableAsset, long start, long length,
                         @Nullable AssetDownloadListener listener) throws Exception {
    // forward explicitly so that the delegate can report its own progress, e.g. from a Content-Length header
    delegate.writeAsset(out, tableAsset, start, length, listener);
  }

  @Override
  public boolean testConnection() {
    return delegate.testConnection();
  }

  @Override
  public void invalidateMediaCache() {
    delegate.invalidateMediaCache();
    synchronized (this) {
      this.cache.clear();
    }
  }

  /**
   * The cache is accessed by parallel searches, the lock is not held during the search itself.
   */
  private synchronized void addCached(TableAssetCacheResult cached) {
    cache.add(cached);
    if (cache.size() > CACHE_SIZE) {
      cache.removeFirst();
    }
  }


  private class TableAssetCacheResult {
    private String screen;
    private String term;
    private List<TableAsset> result;
  }
} 