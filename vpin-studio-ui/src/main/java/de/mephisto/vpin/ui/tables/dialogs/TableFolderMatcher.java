package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.connectors.vps.matcher.TableMatcher;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Finds the existing table folders a new version of a table may belong to.
 */
class TableFolderMatcher {
  static final int MAX_MATCHES = 8;

  /**
   * A folder directly inside the tables folder of the emulator.
   *
   * @param vpsTableIds the VPS entries of the tables in the folder
   */
  record TableFolder(@NonNull String name, @NonNull Set<String> vpsTableIds) {
  }

  private TableFolderMatcher() {
  }

  /**
   * @return the names of the folders that contain a table of the VPS entry, followed by the ones with a similar name
   */
  @NonNull
  static List<String> findMatches(@NonNull List<TableFolder> folders, @Nullable VpsTable vpsTable, @Nullable String tableName) {
    TableMatcher matcher = new TableMatcher(null);
    List<String> sameTable = new ArrayList<>();
    List<String> similar = new ArrayList<>();
    for (TableFolder folder : folders) {
      if (vpsTable != null && folder.vpsTableIds().contains(vpsTable.getId())) {
        sameTable.add(folder.name());
      }
      else if (isSimilar(matcher, folder.name(), vpsTable, tableName)) {
        similar.add(folder.name());
      }
    }
    sameTable.sort(Comparator.naturalOrder());
    similar.sort(Comparator.naturalOrder());
    sameTable.addAll(similar);
    return sameTable.size() > MAX_MATCHES ? sameTable.subList(0, MAX_MATCHES) : sameTable;
  }

  private static boolean isSimilar(@NonNull TableMatcher matcher, @NonNull String folder, @Nullable VpsTable vpsTable, @Nullable String tableName) {
    if (vpsTable != null && matcher.isClose(vpsTable, folder)) {
      return true;
    }
    // the manufacturer and year may be missing in one of the names, which the matcher only tolerates for the first one
    return !StringUtils.isEmpty(tableName) && (matcher.isClose(folder, tableName) || matcher.isClose(tableName, folder));
  }

  /**
   * @return the name of the folder if it is located directly inside the tables folder, null otherwise
   */
  @Nullable
  static String getTableFolderName(@NonNull String gamesDirectory, @Nullable String folder) {
    String root = normalize(gamesDirectory) + "/";
    String path = normalize(StringUtils.defaultString(folder));
    if (!StringUtils.startsWithIgnoreCase(path, root)) {
      return null;
    }
    String name = path.substring(root.length());
    return name.isEmpty() || name.contains("/") ? null : name;
  }

  @NonNull
  private static String normalize(@NonNull String path) {
    return StringUtils.stripEnd(path.replace('\\', '/'), "/");
  }
}
