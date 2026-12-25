package de.mephisto.vpin.server.highscores.cards;

import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.cards.CardTemplateVersionException;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.apache.commons.collections4.ListUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class CardTemplatesService {
  private final static Logger LOG = LoggerFactory.getLogger(CardTemplatesService.class);

  /**
   * The current version of CardTemplate. Increment by 1 when incompatible changes
   * in CardTemplate are introduced and add the migration to {@link #checkVersion(CardTemplate)}
   */
  public static final Integer CURRENT_VERSION = 2;

  @Autowired
  private TemplateMappingRepository templateMappingRepository;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private GameService gameService;

  @Autowired
  private TemplateMerger templateMerger;

  /**
   * Saves the template. A template without id is created, a template with an id must exist:
   * a save of a template that has been deleted in the meantime (e.g. a delayed save of the editor)
   * must not bring it back, so null is returned in that case.
   */
  @Nullable
  public synchronized CardTemplate save(CardTemplate cardTemplate) {
    if (cardTemplate.getId() != null) {
      Optional<TemplateMapping> mapping = templateMappingRepository.findById(cardTemplate.getId());
      if (mapping.isPresent()) {
        TemplateMapping m = mapping.get();
        m.setCardTemplate(cardTemplate);
        templateMappingRepository.saveAndFlush(m);
        return cardTemplate;
      }
      LOG.warn("Ignored save of card template {} \"{}\", it does not exist (anymore).", cardTemplate.getId(), cardTemplate.getName());
      return null;
    }

    if (cardTemplate.getVersion() == null) {
      cardTemplate.setVersion(CURRENT_VERSION);
    }
    TemplateMapping m = new TemplateMapping();
    m.setCardTemplate(cardTemplate);
    TemplateMapping updatedMapping = templateMappingRepository.saveAndFlush(m);
    cardTemplate.setId(updatedMapping.getId());
    return getTemplate(updatedMapping.getId());
  }

  /**
   * Creates a new template from an exported template file.
   * The imported template is always a template (an exported table design would become an invisible orphan otherwise).
   * It keeps the type of the file, the given type (of the designer tab the import was started from) is only used
   * when the file has none.
   *
   * @throws CardTemplateVersionException when the template has been created with a newer VPin Studio version
   */
  @Nullable
  public synchronized CardTemplate createFromJson(String templateName, String json, @Nullable CardTemplateType templateType) throws CardTemplateVersionException {
    TemplateMapping m = new TemplateMapping();
    CardTemplate template;
    try {
      template = CardTemplate.fromJson(CardTemplate.class, json);
    }
    catch (Exception e) {
      LOG.error("Cannot create form json", e);
      return null;
    }

    Integer version = template.getVersion();
    if (version != null && version > CURRENT_VERSION) {
      throw new CardTemplateVersionException("The card template has been created with a newer version (" + version
          + ") of VPin Studio, the current version supports version " + CURRENT_VERSION + ".");
    }

    try {
      template.setId(null);
      template.setParentId(null);
      template.setName(templateName);
      if (template.getTemplateType() == null) {
        template.setTemplateType(templateType != null ? templateType : CardTemplateType.HIGSCORE_CARD);
      }
      checkVersion(template);
      m.setCardTemplate(template);
      TemplateMapping updatedMapping = templateMappingRepository.saveAndFlush(m);
      return getTemplate(updatedMapping.getId());
    }
    catch (Exception e) {
      LOG.error("Cannot create form json", e);
      return null;
    }
  }

  /**
   * Migrates templates of older versions, templates of newer Studio versions are rejected before.
   */
  private void checkVersion(CardTemplate template) {
    // no incompatible changes so far, version 1 and 2 templates can be used as they are
    template.setVersion(CURRENT_VERSION);
  }

  /**
   * Deletes a template, deleting the Default template resets it (it is recreated on the next read).
   * <ul>
   * <li>A table design: its table falls back to the template the design was based on.</li>
   * <li>A template: its tables fall back to the Default template, the table designs based on it are kept and
   * based on the Default template from now on.</li>
   * </ul>
   */
  public synchronized boolean delete(long id) {
    Optional<TemplateMapping> byId = templateMappingRepository.findById(id);
    if (byId.isEmpty()) {
      return false;
    }

    CardTemplate deleted = byId.get().getTemplate();
    CardTemplateType templateType = deleted.getTemplateType() != null ? deleted.getTemplateType() : CardTemplateType.HIGSCORE_CARD;
    Long fallbackId = null;
    if (!deleted.isTemplate()) {
      CardTemplate parent = getTemplate(deleted.getParentId());
      if (parent != null && parent.isTemplate() && !parent.isDefault()) {
        fallbackId = parent.getId();
      }
    }

    for (Game game : gameService.getGames()) {
      Long templateId = game.getTemplateId(templateType);
      if (templateId != null && templateId == id) {
        try {
          game.setTemplateId(templateType, fallbackId);
          gameService.save(game);
        }
        catch (Exception e) {
          LOG.error("Failed to reset the card template of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
        }
      }
    }

    // keep the table designs of a deleted template, they are explicitly based on the Default template now.
    // On a reset of the Default template nothing is to do: designs pointing to the old id fall back to the new Default.
    if (deleted.isTemplate() && !deleted.isDefault()) {
      CardTemplate defaultTemplate = getDefaultTemplate(templateType);
      for (TemplateMapping mapping : templateMappingRepository.findAll()) {
        CardTemplate child = mapping.getTemplate();
        if (!child.isTemplate() && child.getParentId() == id) {
          // freeze the values of the deleted parent before switching the parent
          CardTemplate merged = mergeWithParent(child);
          merged.setParentId(defaultTemplate.getId());
          mapping.setCardTemplate(merged);
          templateMappingRepository.saveAndFlush(mapping);
        }
      }
    }

    templateMappingRepository.deleteById(id);
    return true;
  }

  public synchronized List<CardTemplate> getTemplates() {
    List<TemplateMapping> all = templateMappingRepository.findAll();
    LOG.info("Loaded {} card templates.", all.size());
    List<CardTemplate> results = all.stream().map(m -> mappingToTemplate(m)).collect(Collectors.toList());

    createDefaultIfAbsent(results, CardTemplateType.HIGSCORE_CARD);
    createDefaultIfAbsent(results, CardTemplateType.INSTRUCTIONS_CARD);
    createDefaultIfAbsent(results, CardTemplateType.WHEEL);

    return results;
  }


  private void createDefaultIfAbsent(List<CardTemplate> results, CardTemplateType templateType) {
    if (ListUtils.indexOf(results, template -> template.isDefault() && templateType.equals(template.getTemplateType())) < 0) {
      CardTemplate template = createDefaultTemplate(templateType);
      results.add(template);
    }
  }

  private CardTemplate createDefaultTemplate(CardTemplateType templateType) {
    CardTemplate template = new CardTemplate();
    template.setName(CardTemplate.DEFAULT);
    template.setVersion(CURRENT_VERSION);
    template.setTemplateType(templateType);
    switch (templateType) {
      case HIGSCORE_CARD:
        template.resetDefaultHighscoreCard();
        break;
      case INSTRUCTIONS_CARD:
        template.resetDefaultInstructionsCard();
        break;
      case WHEEL:
        template.resetDefaultWheel();
        break;
    }

    // save the template
    template = save(template);
    return template;
  }

  public CardTemplate getTemplateForGame(Game game, CardTemplateType templateType) {
    return getTemplateOrDefault(game.getTemplateId(templateType), templateType);
  }

  public CardTemplate getTemplateOrDefault(Long templateId, CardTemplateType templateType) {
    CardTemplate template = getTemplate(templateId);
    return template != null ? template : getDefaultTemplate(templateType);
  }

  public CardTemplate getTemplate(Long templateId) {
    if (templateId != null) {
      Optional<TemplateMapping> mapping = templateMappingRepository.findById(templateId);
      if (mapping.isPresent()) {
        return mappingToTemplate(mapping.get());
      }
    }
    return null;
  }

  private CardTemplate getDefaultTemplate(CardTemplateType templateType) {
    List<TemplateMapping> all = templateMappingRepository.findAll();
    CardTemplate cardTemplate = all.stream()
        .filter(m -> m.getTemplate().isTemplate() && m.getTemplate().isDefault() && templateType.equals(m.getTemplate().getTemplateType()))
        .map(m -> mappingToTemplate(m))
        .findFirst()
        .orElse(null);

    if (cardTemplate == null) {
      LOG.error("Failed to load default template, recreating it...");
      return createDefaultTemplate(templateType);
    }
    return cardTemplate;
  }

  public boolean assignTemplate(int gameId, long templateId, boolean switchToCustom, CardTemplateType templateType) throws Exception {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      LOG.error("Cannot assign template to game {} as the game does not exist", gameId);
      return false;
    }

    Optional<TemplateMapping> baseTemplateMapping = templateMappingRepository.findById(templateId);
    if (baseTemplateMapping.isEmpty()) {
      LOG.error("Cannot assign template {} as it does not exist", templateId);
      return false;
    }
    CardTemplate baseTemplate = baseTemplateMapping.get().getTemplate();

    Long oldTemplateId = game.getTemplateId(templateType);

    //create new card template
    if (switchToCustom) {
      //delete possible existing one
      TemplateMapping mapping = oldTemplateId != null ? templateMappingRepository.findById(oldTemplateId).orElse(null) : null;
      if (mapping != null) {
        CardTemplate template = mapping.getTemplate();
        if (!template.isTemplate()) {
          templateMappingRepository.deleteById(oldTemplateId);
        }
      }

      baseTemplate.setId(null);
      baseTemplate.setParentId(templateId);
      baseTemplate.setName(CardTemplate.CARD_TEMPLATE_PREFIX + game.getId());
      baseTemplate = save(baseTemplate);

      game.setTemplateId(templateType, baseTemplate.getId());
      gameService.save(game);
      return true;
    }
    else if (oldTemplateId != null && oldTemplateId != templateId || oldTemplateId == null && !baseTemplate.isDefault()) {
      game.setTemplateId(templateType, templateId);
      gameService.save(game);

      if (oldTemplateId != null) {
        Optional<TemplateMapping> oldTemplate = templateMappingRepository.findById(oldTemplateId);
        if (oldTemplate.isPresent()) {
          TemplateMapping oldTemplateMapping = oldTemplate.get();
          CardTemplate template = oldTemplateMapping.getTemplate();
          if (template.getName().contains(CardTemplate.CARD_TEMPLATE_PREFIX)) {
            templateMappingRepository.delete(oldTemplateMapping);
          }
        }
      }
      return true;
    }
    return false;
  }

  /**
   * Applies the templates and the card settings of a table to its copy. An own design is copied too, as it is deleted
   * with its table.
   */
  public synchronized void copyAssignments(@NonNull Game original, @NonNull Game target) {
    try {
      boolean changed = original.isCardDisabled() != target.isCardDisabled();
      target.setCardDisabled(original.isCardDisabled());

      for (CardTemplateType templateType : CardTemplateType.values()) {
        Long templateId = original.getTemplateId(templateType);
        CardTemplate template = templateId != null
            ? templateMappingRepository.findById(templateId).map(TemplateMapping::getTemplate).orElse(null) : null;
        if (template == null) {
          continue;
        }

        Long oldTemplateId = target.getTemplateId(templateType);
        if (!template.isTemplate()) {
          template.setId(null);
          template.setName(CardTemplate.CARD_TEMPLATE_PREFIX + target.getId());
          templateId = save(template).getId();
        }
        target.setTemplateId(templateType, templateId);
        changed = true;

        if (oldTemplateId != null && !oldTemplateId.equals(templateId)) {
          // the target has been overwritten
          templateMappingRepository.findById(oldTemplateId)
              .filter(mapping -> !mapping.getTemplate().isTemplate())
              .ifPresent(templateMappingRepository::delete);
        }
      }

      if (changed) {
        gameService.save(target);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to copy the card templates of \"{}\": {}", original.getGameDisplayName(), e.getMessage(), e);
    }
  }

  //-------------------------------------------------- Merge of templates

  private CardTemplate mappingToTemplate(TemplateMapping m) {
    CardTemplate template = m.getTemplate();
    if (!template.isTemplate()) {
      mergeWithParent(template);
    }
    return template;
  }

  private CardTemplate mergeWithParent(CardTemplate template) {
    CardTemplate parent = null;
    if (template.getParentId() != null) {
      parent = getTemplate(template.getParentId());
    }
    if (parent == null) {
      // no parent, merger with DEFAULT
      parent = getDefaultTemplate(template.getTemplateType());
    }

    return templateMerger._merge(template, parent);
  }
}

