package de.mephisto.vpin.server.vps;

import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.tagging.TaggingUtil;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The part of the table details that is filled from a VPS entry by the auto-fill.
 */
public class VpsTableDataUtil {

  private VpsTableDataUtil() {
  }

  /**
   * Removes the values of the given VPS entry from the table details. Values that differ from the VPS entry have been
   * changed by the user and are kept, as are all tags that are no feature of the table version.
   */
  public static void removeVpsData(@NonNull TableDetails details, @NonNull VpsTable vpsTable, @Nullable VpsTableVersion version,
                                   @Nullable String tableDescription) {
    if (details.getGameYear() != null && details.getGameYear().equals(vpsTable.getYear())) {
      details.setGameYear(null);
    }
    if (details.getNumberOfPlayers() != null && details.getNumberOfPlayers().equals(vpsTable.getPlayers())) {
      details.setNumberOfPlayers(0);
    }
    if (isSame(details.getUrl(), vpsTable.getIpdbUrl())) {
      details.setUrl("");
    }
    if (isSame(details.getIPDBNum(), getIpdbNumber(vpsTable))) {
      details.setIPDBNum("");
    }
    if (isSame(details.getGameTheme(), join(",", vpsTable.getTheme()))) {
      details.setGameTheme("");
    }
    if (isSame(details.getDesignedBy(), join(",", vpsTable.getDesigners()))) {
      details.setDesignedBy("");
    }
    if (isSame(details.getManufacturer(), vpsTable.getManufacturer())) {
      details.setManufacturer("");
    }
    if (isSame(details.getGameType(), vpsTable.getType())) {
      details.setGameType("");
    }

    if (version != null) {
      if (isSame(details.getGameVersion(), version.getVersion())) {
        details.setGameVersion("");
      }
      if (isSame(details.getAuthor(), join(", ", version.getAuthors()))) {
        details.setAuthor("");
      }
      // without a VPS comment, the details only have the description of the table file
      if (!StringUtils.isEmpty(version.getComment()) && isSame(details.getExtraDetails(), createExtraDetails(version, tableDescription))) {
        details.setExtraDetails(StringUtils.defaultString(tableDescription));
      }
      if (version.getFeatures() != null && !StringUtils.isEmpty(details.getTags())) {
        details.setTags(replaceFeatureTags(details.getTags(), version.getFeatures(), null));
      }
    }
  }

  /**
   * @param oldFeatures the VPS features to remove from the tags
   * @param newFeatures the VPS features to add to the tags
   * @return the tags with the new features, tags that are no VPS feature are kept
   */
  @NonNull
  public static String replaceFeatureTags(@Nullable String tags, @Nullable Collection<String> oldFeatures, @Nullable Collection<String> newFeatures) {
    List<String> result = new ArrayList<>(TaggingUtil.getTags(tags));
    if (oldFeatures != null) {
      result.removeIf(tag -> containsTag(oldFeatures, tag) && !containsTag(newFeatures, tag));
    }
    if (newFeatures != null) {
      for (String feature : newFeatures) {
        String tag = StringUtils.trimToNull(feature);
        if (tag != null && !containsTag(result, tag)) {
          result.add(tag);
        }
      }
    }
    return TaggingUtil.join(result);
  }

  @NonNull
  public static String createExtraDetails(@NonNull VpsTableVersion version, @Nullable String tableDescription) {
    StringBuilder details = new StringBuilder();
    if (!StringUtils.isEmpty(version.getComment())) {
      details.append("VPS Comment:\n");
      details.append(version.getComment());
    }
    if (!StringUtils.isEmpty(tableDescription)) {
      details.append("\n\n");
      details.append(tableDescription);
    }
    return details.toString();
  }

  @Nullable
  private static String getIpdbNumber(@NonNull VpsTable vpsTable) {
    String url = vpsTable.getIpdbUrl();
    return url != null && url.contains("id=") ? url.substring(url.indexOf("id=") + 3) : null;
  }

  private static boolean containsTag(@Nullable Collection<String> tags, @NonNull String tag) {
    return tags != null && tags.stream().anyMatch(t -> t != null && t.trim().equalsIgnoreCase(tag));
  }

  @Nullable
  private static String join(@NonNull String separator, @Nullable List<String> values) {
    return values != null ? String.join(separator, values) : null;
  }

  /**
   * Text areas and the frontend database may change the line breaks.
   */
  private static boolean isSame(@Nullable String value, @Nullable String vpsValue) {
    return !StringUtils.isBlank(value) && !StringUtils.isBlank(vpsValue)
        && value.replace("\r\n", "\n").trim().equals(vpsValue.replace("\r\n", "\n").trim());
  }
}
