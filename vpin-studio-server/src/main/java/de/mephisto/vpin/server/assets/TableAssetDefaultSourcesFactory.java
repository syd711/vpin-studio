package de.mephisto.vpin.server.assets;

import de.mephisto.vpin.connectors.assets.AssetLookupStrategy;
import de.mephisto.vpin.connectors.assets.TableAssetSource;
import de.mephisto.vpin.connectors.assets.TableAssetSourceType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class TableAssetDefaultSourcesFactory {

  public static List<TableAssetSource> createDefaults(@NonNull List<TableAssetSource> sources) {
    List<TableAssetSource> updatesList = new ArrayList<>(sources);
    Optional<TableAssetSource> sourceEntry = sources.stream().filter(s -> s.getType().equals(TableAssetSourceType.TutorialVideos)).findFirst();
    if (sourceEntry.isEmpty()) {
      updatesList.add(createTutorialVideosAssetSource());
    }

    sourceEntry = sources.stream().filter(s -> s.getType().equals(TableAssetSourceType.SuperHacRepo)).findFirst();
    if (sourceEntry.isEmpty()) {
      updatesList.add(createSuperHacAssetSource());
    }

    sourceEntry = sources.stream().filter(s -> s.getType().equals(TableAssetSourceType.ManiaLogos)).findFirst();
    if (sourceEntry.isEmpty()) {
      updatesList.add(createManiaLogosAssetSource());
    }

    sourceEntry = sources.stream().filter(s -> s.getType().equals(TableAssetSourceType.VPinPlayMedia)).findFirst();
    if (sourceEntry.isEmpty()) {
      updatesList.add(createVPinPlayAssetSource());
    }
    return updatesList;
  }

  private static TableAssetSource createTutorialVideosAssetSource() {
    TableAssetSource source = new TableAssetSource();
    source.setId(VideoTutorialsTableAssetAdapter.SOURCE_ID);
    source.setLookupStrategy(AssetLookupStrategy.screens);
    source.setType(TableAssetSourceType.TutorialVideos);
    source.setName("Kongedam Tutorials");
    source.setProvided(true);
    source.setEnabled(true);
    source.setLocation("vpin-mania.net");
    source.setSupportedScreens(Arrays.asList(VPinScreen.GameInfo.name(), VPinScreen.GameHelp.name()));
    return source;
  }

  /**
   * https://github.com/superhac/vpinmediadb/tree/main
   * @return
   */
  private static TableAssetSource createSuperHacAssetSource() {
    TableAssetSource source = new TableAssetSource();
    source.setId(SuperHacTableAssetAdapter.SOURCE_ID);
    source.setLookupStrategy(AssetLookupStrategy.screens);
    source.setType(TableAssetSourceType.SuperHacRepo);
    source.setName("Superhac VPinMediaDB");
    source.setProvided(true);
    source.setEnabled(true);
    source.setLocation("https://github.com/superhac/vpinmediadb");
    source.setSupportedScreens(Arrays.asList(VPinScreen.GameInfo.name(), VPinScreen.GameHelp.name(), VPinScreen.BackGlass.name(), VPinScreen.DMD.name(), VPinScreen.PlayField.name(), VPinScreen.Wheel.name()));
    return source;
  }

  /**
   * https://github.com/superhac/vpinmediadb/tree/main
   * @return
   */
  private static TableAssetSource createManiaLogosAssetSource() {
    TableAssetSource source = new TableAssetSource();
    source.setId(ManiaLogosAssetAdapter.SOURCE_ID);
    source.setLookupStrategy(AssetLookupStrategy.screens);
    source.setType(TableAssetSourceType.ManiaLogos);
    source.setName("Table Logos");
    source.setProvided(true);
    source.setEnabled(true);
    source.setLocation("vpin-mania.net");
    source.setSupportedScreens(Arrays.asList(VPinScreen.Logo.name(), VPinScreen.Wheel.name()));
    return source;
  }

  /**
   * https://media.vpinplay.com/api-spec, disabled until the user has entered an API key.
   */
  private static TableAssetSource createVPinPlayAssetSource() {
    TableAssetSource source = new TableAssetSource();
    source.setId(VPinPlayTableAssetAdapter.SOURCE_ID);
    source.setLookupStrategy(AssetLookupStrategy.screens);
    source.setType(TableAssetSourceType.VPinPlayMedia);
    source.setName("VPinPlay Media");
    source.setProvided(true);
    source.setEnabled(false);
    source.setLocation(VPinPlayTableAssetAdapter.BASE_URL);
    source.setSupportedScreens(VPinPlayTableAssetAdapter.MEDIA_TYPES.keySet().stream().map(VPinScreen::name).toList());
    return source;
  }
}
