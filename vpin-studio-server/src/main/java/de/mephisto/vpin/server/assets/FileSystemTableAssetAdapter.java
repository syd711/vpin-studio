package de.mephisto.vpin.server.assets;

import de.mephisto.vpin.connectors.assets.AssetLookupStrategy;
import de.mephisto.vpin.connectors.assets.TableAsset;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.util.MimeTypeUtil;
import de.mephisto.vpin.server.games.Game;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.stream.Collectors;

/**
 * And asset search service based on the local filesystem
 */
public class FileSystemTableAssetAdapter extends DefaultTableAssetAdapter {
  private final static Logger LOG = LoggerFactory.getLogger(FileSystemTableAssetAdapter.class);


  public FileSystemTableAssetAdapter(@NonNull TableAssetSource source) {
    super(source);
  }

  @Override
  public TableAssetSource getAssetSource() {
    return source;
  }

  @Override
  public List<TableAsset> search(String emulatorName, String screenSegment, @Nullable Game game, String term) throws Exception {
    if (!source.isEnabled()) {
      return Collections.emptyList();
    }

    if (source.getLookupStrategy().equals(AssetLookupStrategy.screens) && !source.supportsScreen(screenSegment)) {
      return Collections.emptyList();
    }

    List<File> result = new ArrayList<>();
    File folder = new File(source.getLocation());
    if (folder.exists() && folder.isDirectory()) {
      de.mephisto.vpin.restclient.util.FileUtils.findFileRecursive(folder, Arrays.asList("png", "apng", "mov", "mp4", "mp3", "ogg", "mkv"), term, result);
    }

    result = result.stream().filter(f -> !f.getName().contains("@2x")).collect(Collectors.toList());

    if (source.getLookupStrategy().equals(AssetLookupStrategy.autoDetect)) {
      result = result.stream().filter(f -> matches(screenSegment, f.getAbsolutePath())).collect(Collectors.toList());
    }

    return result.stream().map(f -> {
      return toTableAsset(source, EmulatorType.valueOf(emulatorName), screenSegment, f);
    }).collect(Collectors.toList());
  }

  @Override
  public Optional<TableAsset> get(String emulatorName, String screenSegment, @Nullable Game game, String folder, String name) throws Exception {
    File f = new File(folder, name);
    // a missing file is a 404, e.g. for the "@2x" variant that JavaFX requests first on HiDPI screens: answering
    // 200 with an empty body makes JavaFX fail with "No loader for image data" instead of loading the plain file
    if (!f.isFile()) {
      return Optional.empty();
    }
    return Optional.of(toTableAsset(source, EmulatorType.valueOf(emulatorName), screenSegment, f));
  }

  @Override
  public void writeAsset(@NonNull OutputStream outputStream, @NonNull TableAsset tableAsset, long start, long length) throws Exception {
    String decoded = URLDecoder.decode(tableAsset.getUrl(), StandardCharsets.UTF_8);
    String fileName = decoded.substring("/".length());
    File source = new File(fileName);
    if (source.exists()) {
      // exception are thrown and are caught buy caller 
      try (InputStream fis = Files.newInputStream(source.toPath())) {
        if (start < 0) {
          IOUtils.copyLarge(fis, outputStream);
        }
        else {
          IOUtils.copyLarge(fis, outputStream, start, length);
        }
        LOG.info("write {} from {}", source.getAbsolutePath(), this.source);
      }
    }
    else {
      LOG.error("Failed to resolve media source file {} from source {}", source.getAbsolutePath(), getAssetSource());
    }
  }

  @Override
  public boolean testConnection() {
    return true;
  }

@NonNull
  private static TableAsset toTableAsset(@NonNull TableAssetSource tableAssetSource, @NonNull EmulatorType emulator, @NonNull String screenSegment, @NonNull File f) {
    String filename = f.getName();

    TableAsset asset = new TableAsset();
    asset.setEmulator(null);
    asset.setScreen(screenSegment);

    asset.setMimeType(MimeTypeUtil.determineMimeType(FilenameUtils.getExtension(filename).toLowerCase()));

    String url = "/" + URLEncoder.encode(f.getAbsolutePath().replaceAll("\\\\", "/"), StandardCharsets.UTF_8);
    asset.setUrl(url);
    asset.setSourceId(tableAssetSource.getId());
    asset.setName(filename);
    asset.setAuthor(tableAssetSource.getName());
    asset.setLength(f.length());

    return asset;
  }

  @Override
  public boolean equals(Object o) {
    if (o == null || getClass() != o.getClass()) return false;
    FileSystemTableAssetAdapter that = (FileSystemTableAssetAdapter) o;
    return Objects.equals(source, that.source);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(source);
  }

  @Override
  public String toString() {
    return "FileSystemTableAssetAdapter{" +
        "mediaSource=" + source +
        '}';
  }
}
