package de.mephisto.vpin.server.highscores.cards;

import de.mephisto.vpin.restclient.cards.CardTemplate;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class TemplateMerger {

  private static Map<String, List<String>> lock2properties = new HashMap<>();

  static {
    lock2properties.put("lockBackground", Arrays.asList("renderBackground", "backgroundX", "backgroundY", "zoom", "useDmdPositions", "fullScreen", "transparentPercentage", "alphaBlack", "alphaWhite", "blur", "grayScale", "useDefaultBackground", "background", "useColoredBackground", "backgroundColor"));
    lock2properties.put("lockFrame", Arrays.asList("renderFrame", "borderWidth", "borderRadius", "borderColor", "marginTop", "marginRight", "marginBottom", "marginLeft", "frame"));
    lock2properties.put("lockTableName", Arrays.asList("renderTableName", "tableUseVpsName", "tableRenderManufacturer", "tableRenderYear", "tableFontName", "tableFontSize", "tableFontStyle", "tableUseDefaultColor", "tableColor", "tableX", "tableY", "tableWidth", "tableHeight", "tableAlignment"));
    lock2properties.put("lockTitle", Arrays.asList("renderTitle", "title", "titleFontName", "titleFontSize", "titleFontStyle", "titleUseDefaultColor", "titleColor", "titleX", "titleY", "titleWidth", "titleHeight", "titleAlignment"));
    lock2properties.put("lockWheelIcon", Arrays.asList("renderWheelIcon", "wheelX", "wheelY", "wheelSize"));
    lock2properties.put("lockManufacturerLogo", Arrays.asList("renderManufacturerLogo", "manufacturerLogoKeepAspectRatio", "manufacturerLogoUseYear", "manufacturerLogoX", "manufacturerLogoY", "manufacturerLogoWidth", "manufacturerLogoHeight", "manufacturerLogoAlignment"));
    lock2properties.put("lockOtherMedia", Arrays.asList("renderOtherMedia", "otherMediaKeepAspectRatio", "otherMediaScreen", "otherMediaX", "otherMediaY", "otherMediaWidth", "otherMediaHeight", "otherMediaAlignment"));
    lock2properties.put("lockCanvas", Arrays.asList("renderCanvas", "canvasX", "canvasY", "canvasWidth", "canvasHeight", "canvasBackground", "canvasAlphaPercentage", "canvasBorderRadius"));
    lock2properties.put("lockScores", Arrays.asList("renderScores", "scoresX", "scoresY", "scoresWidth", "scoresHeight", "rowMargin", "rawScore", "maxScores", "fontColor", "friendsFontColor", "scoreFontName", "scoreFontSize", "scoreFontStyle", "renderFriends", "renderNames", "renderPositions", "renderScoreDates", "scoresAlignment"));
    lock2properties.put("lockOverlay", Arrays.asList("overlayMode", "overlayScreen"));
  }


  /**
   * All properties that are controlled by a lock, used by the tests to make sure that every property is covered
   */
  public static Set<String> getLockedProperties() {
    Set<String> result = new HashSet<>(lock2properties.keySet());
    lock2properties.values().forEach(result::addAll);
    return result;
  }

  public CardTemplate _merge(@NonNull CardTemplate card, @NonNull CardTemplate parent) {
    if (card.isTemplate()) {
      return card;
    }
    mergeProperties(parent, card);
    return card;
  }

  private void mergeProperties(@NonNull CardTemplate parent, @NonNull CardTemplate card) {
    for (Map.Entry<String, List<String>> entries : lock2properties.entrySet()) {
      String lockProperty = entries.getKey();
      List<String> fields = entries.getValue();

      BeanWrapper parentWrapper = new BeanWrapperImpl(parent);
      BeanWrapper cardWrapper = new BeanWrapperImpl(card);

      boolean locked = (boolean) parentWrapper.getPropertyValue(lockProperty);
      // any case, copy the lock property from template into the CardTemplate
      cardWrapper.setPropertyValue(lockProperty, locked);
      // override all other properties when parent is master (locked=true)
      if (locked) {
        for (String field : fields) {
          cardWrapper.setPropertyValue(field, parentWrapper.getPropertyValue(field));
        }
      }
    }
  }
}
