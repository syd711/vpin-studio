package de.mephisto.vpin.ui.cards.panels;

import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.ui.util.binding.BeanBinder;

public class CardTemplateBinder extends BeanBinder<CardTemplate> {

  private int width;
  private int height;

  public CardTemplateBinder() {
    super();
  }

  public int getWidth() {
    return width;
  }

  public void setWidth(int width) {
    this.width = width;
  }

  public int getHeight() {
    return height;
  }

  public void setHeight(int height) {
    this.height = height;
  }

  /**
   * While paused (i.e. while the controls are filled from a template), the controls must not write back into the
   * template: the controls convert the values (e.g. pixel positions are rounded and clamped) and these silent
   * changes would be saved with the next edit.
   */
  @Override
  public void setProperty(String property, Object value) {
    if (isPaused()) {
      return;
    }
    super.setProperty(property, value);
  }

  /**
   * Whether the resolution of the card has been loaded, positions can only be converted with a resolution
   */
  public boolean hasResolution() {
    return width > 0 && height > 0;
  }

  public CardTemplateType getTemplateType() {
    return bean != null ? bean.getTemplateType() : null;
  }
}
