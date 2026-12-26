package de.mephisto.vpin.server.mania;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The VPS table ids whose highscores could not be submitted, because VPin Mania was not available.
 * They are stored in a file, since a cabinet is often switched off before it is online again.
 */
class PendingScoreSubmissions {
  private final static Logger LOG = LoggerFactory.getLogger(PendingScoreSubmissions.class);

  private final File file;
  private final Set<String> vpsTableIds = new LinkedHashSet<>();

  PendingScoreSubmissions(@NonNull File file) {
    this.file = file;
    if (file.exists()) {
      try {
        FileUtils.readLines(file, StandardCharsets.UTF_8).stream().filter(StringUtils::isNotBlank).map(String::trim).forEach(vpsTableIds::add);
      }
      catch (Exception e) {
        LOG.error("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage(), e);
      }
    }
  }

  synchronized List<String> getAll() {
    return new ArrayList<>(vpsTableIds);
  }

  synchronized void add(@NonNull String vpsTableId) {
    if (vpsTableIds.add(vpsTableId)) {
      save();
    }
  }

  synchronized void remove(@NonNull String vpsTableId) {
    if (vpsTableIds.remove(vpsTableId)) {
      save();
    }
  }

  synchronized void clear() {
    if (!vpsTableIds.isEmpty()) {
      vpsTableIds.clear();
      save();
    }
  }

  private void save() {
    try {
      if (vpsTableIds.isEmpty()) {
        FileUtils.deleteQuietly(file);
      }
      else {
        FileUtils.writeLines(file, StandardCharsets.UTF_8.name(), vpsTableIds);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to write {}: {}", file.getAbsolutePath(), e.getMessage(), e);
    }
  }
}
