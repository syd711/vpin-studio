package de.mephisto.vpin.server.highscores.cards;

import de.mephisto.vpin.restclient.cards.CardTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanWrapperImpl;

import java.beans.PropertyDescriptor;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

public class TemplateMergerTest {

  private final TemplateMerger merger = new TemplateMerger();

  // ---- helper ----

  /** A card with no parentId is a template (parentId==null means isTemplate()==true). */
  private CardTemplate template() {
    CardTemplate c = new CardTemplate();
    // parentId remains null => isTemplate() == true
    return c;
  }

  /** A card with a parentId set is NOT a template (isTemplate()==false). */
  private CardTemplate childCard() {
    CardTemplate c = new CardTemplate();
    c.setParentId(1L);
    return c;
  }

  // ---- _merge — card is a template ----

  @Test
  void merge_returnsCardUnchanged_whenCardIsTemplate() {
    CardTemplate parent = template();
    parent.setLockBackground(true);
    parent.setRenderBackground(true);

    CardTemplate card = template();
    card.setRenderBackground(false);

    CardTemplate result = merger._merge(card, parent);

    assertSame(card, result);
    assertFalse(result.isRenderBackground());
  }

  // ---- _merge — parent lock overrides child ----

  @Test
  void merge_overridesChildBackground_whenParentLockBackgroundTrue() {
    CardTemplate parent = childCard();
    parent.setLockBackground(true);
    parent.setRenderBackground(true);

    CardTemplate card = childCard();
    card.setRenderBackground(false);

    CardTemplate result = merger._merge(card, parent);

    assertSame(card, result);
    assertTrue(result.isRenderBackground());
    assertTrue(result.isLockBackground());
  }

  // ---- _merge — unlocked parent leaves child unchanged ----

  @Test
  void merge_doesNotOverrideChild_whenParentLockBackgroundFalse() {
    CardTemplate parent = childCard();
    parent.setLockBackground(false);
    parent.setRenderBackground(true);

    CardTemplate card = childCard();
    card.setRenderBackground(false);

    CardTemplate result = merger._merge(card, parent);

    assertSame(card, result);
    assertFalse(result.isRenderBackground());
    assertFalse(result.isLockBackground());
  }

  // ---- _merge — multiple lock groups ----

  @Test
  void merge_overridesFrame_whenParentLockFrameTrue() {
    CardTemplate parent = childCard();
    parent.setLockFrame(true);
    parent.setRenderFrame(true);
    parent.setBorderWidth(5);

    CardTemplate card = childCard();
    card.setRenderFrame(false);
    card.setBorderWidth(0);

    CardTemplate result = merger._merge(card, parent);

    assertTrue(result.isRenderFrame());
    assertEquals(5, result.getBorderWidth());
  }

  @Test
  void merge_doesNotOverrideFrame_whenParentLockFrameFalse() {
    CardTemplate parent = childCard();
    parent.setLockFrame(false);
    parent.setRenderFrame(true);

    CardTemplate card = childCard();
    card.setRenderFrame(false);

    CardTemplate result = merger._merge(card, parent);

    assertFalse(result.isRenderFrame());
  }

  // ---- every property of a template must be covered by a lock group ----

  /** Properties that describe the template itself and are never merged from the parent */
  private static final Set<String> NOT_MERGED = Set.of("id", "parentId", "name", "templateType", "version", "class");

  @Test
  void everyTemplatePropertyIsCoveredByALock() {
    Set<String> locked = TemplateMerger.getLockedProperties();
    Set<String> missing = new TreeSet<>();
    for (PropertyDescriptor pd : new BeanWrapperImpl(new CardTemplate()).getPropertyDescriptors()) {
      if (pd.getReadMethod() == null || pd.getWriteMethod() == null) {
        continue;
      }
      if (!NOT_MERGED.contains(pd.getName()) && !locked.contains(pd.getName())) {
        missing.add(pd.getName());
      }
    }
    assertTrue(missing.isEmpty(), "CardTemplate properties not covered by a lock group in TemplateMerger: " + missing);
  }

  @Test
  void merge_copiesAlignmentFrameAndNames_whenLocked() {
    CardTemplate parent = template();
    parent.setLockTitle(true);
    parent.setTitleAlignment(CardTemplate.LEFT | CardTemplate.TOP);
    parent.setLockFrame(true);
    parent.setFrame("myFrame");
    parent.setLockScores(true);
    parent.setRenderNames(true);

    CardTemplate card = childCard();
    CardTemplate result = merger._merge(card, parent);

    assertEquals(CardTemplate.LEFT | CardTemplate.TOP, result.getTitleAlignment());
    assertEquals("myFrame", result.getFrame());
    assertTrue(result.isRenderNames());
  }
}
