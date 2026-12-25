package de.mephisto.vpin.server.highscores.cards;

import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.cards.CardTemplateVersionException;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class CardTemplatesServiceTest {

  @Mock
  private TemplateMappingRepository templateMappingRepository;
  @Mock
  private PreferencesService preferencesService;
  @Mock
  private GameService gameService;
  @Mock
  private TemplateMerger templateMerger;

  @InjectMocks
  private CardTemplatesService service;

  // ---- getTemplate ----

  @Test
  void getTemplate_nullId_returnsNull() {
    assertThat(service.getTemplate(null)).isNull();
  }

  @Test
  void getTemplate_nonExistentId_returnsNull() {
    when(templateMappingRepository.findById(99L)).thenReturn(Optional.empty());

    assertThat(service.getTemplate(99L)).isNull();
  }

  // ---- delete ----

  @Test
  void delete_nonExistentId_returnsFalse() {
    when(templateMappingRepository.findById(99L)).thenReturn(Optional.empty());

    assertThat(service.delete(99L)).isFalse();
  }

  private static TemplateMapping mapping(long id, String name, Long parentId) {
    CardTemplate template = new CardTemplate();
    template.setId(id);
    template.setName(name);
    template.setParentId(parentId);
    TemplateMapping mapping = new TemplateMapping();
    mapping.setCardTemplate(template);
    return mapping;
  }

  @Test
  void delete_existingId_deletesAndReturnsTrue() {
    when(templateMappingRepository.findById(1L)).thenReturn(Optional.of(mapping(1L, CardTemplate.DEFAULT, null)));

    boolean result = service.delete(1L);

    assertThat(result).isTrue();
    verify(templateMappingRepository).deleteById(1L);
  }

  @Test
  void delete_tableDesign_tableFallsBackToParentTemplate() throws Exception {
    when(templateMappingRepository.findById(5L)).thenReturn(Optional.of(mapping(5L, CardTemplate.CARD_TEMPLATE_PREFIX + "1", 2L)));
    when(templateMappingRepository.findById(2L)).thenReturn(Optional.of(mapping(2L, "Neon", null)));
    Game game = new Game();
    game.setTemplateId(CardTemplateType.HIGSCORE_CARD, 5L);
    when(gameService.getGames()).thenReturn(List.of(game));

    assertThat(service.delete(5L)).isTrue();

    assertThat(game.getTemplateId(CardTemplateType.HIGSCORE_CARD)).isEqualTo(2L);
    verify(gameService).save(game);
    verify(templateMappingRepository).deleteById(5L);
  }

  @Test
  void delete_template_tablesFallBackToDefaultAndDesignsAreRebased() throws Exception {
    TemplateMapping defaultMapping = mapping(1L, CardTemplate.DEFAULT, null);
    TemplateMapping neon = mapping(2L, "Neon", null);
    TemplateMapping design = mapping(5L, CardTemplate.CARD_TEMPLATE_PREFIX + "1", 2L);
    when(templateMappingRepository.findById(2L)).thenReturn(Optional.of(neon));
    when(templateMappingRepository.findAll()).thenReturn(List.of(defaultMapping, neon, design));
    when(templateMerger._merge(any(), any())).thenAnswer(inv -> inv.getArgument(0));
    Game game = new Game();
    game.setTemplateId(CardTemplateType.HIGSCORE_CARD, 2L);
    when(gameService.getGames()).thenReturn(List.of(game));

    assertThat(service.delete(2L)).isTrue();

    assertThat(game.getTemplateId(CardTemplateType.HIGSCORE_CARD)).isNull();
    assertThat(design.getTemplate().getParentId()).isEqualTo(1L);
    verify(templateMappingRepository).deleteById(2L);
  }

  // ---- save ----

  @Test
  void save_deletedTemplate_isNotRecreated() {
    when(templateMappingRepository.findById(7L)).thenReturn(Optional.empty());
    CardTemplate template = new CardTemplate();
    template.setId(7L);

    assertThat(service.save(template)).isNull();
    verify(templateMappingRepository, never()).saveAndFlush(any());
  }

  // ---- createFromJson ----

  private void mockSave() {
    TemplateMapping[] saved = {null};
    when(templateMappingRepository.saveAndFlush(any())).thenAnswer(inv -> {
      TemplateMapping m = inv.getArgument(0);
      m.setId(9L);
      saved[0] = m;
      return m;
    });
    when(templateMappingRepository.findById(9L)).thenAnswer(inv -> Optional.of(saved[0]));
  }

  @Test
  void createFromJson_tableDesign_isImportedAsTemplateKeepingTheTypeOfTheFile() throws Exception {
    CardTemplate exported = new CardTemplate();
    exported.setId(5L);
    exported.setParentId(2L);
    exported.setTemplateType(CardTemplateType.HIGSCORE_CARD);
    mockSave();

    CardTemplate imported = service.createFromJson("Imported", exported.toJson(), CardTemplateType.WHEEL);

    assertThat(imported).isNotNull();
    assertThat(imported.isTemplate()).isTrue();
    assertThat(imported.getName()).isEqualTo("Imported");
    assertThat(imported.getTemplateType()).isEqualTo(CardTemplateType.HIGSCORE_CARD);
    assertThat(imported.getVersion()).isEqualTo(CardTemplatesService.CURRENT_VERSION);
  }

  @Test
  void createFromJson_newerVersion_isRejected() {
    CardTemplate exported = new CardTemplate();
    exported.setVersion(CardTemplatesService.CURRENT_VERSION + 1);

    assertThatThrownBy(() -> service.createFromJson("Imported", exported.toJson(), CardTemplateType.HIGSCORE_CARD))
        .isInstanceOf(CardTemplateVersionException.class);
    verify(templateMappingRepository, never()).saveAndFlush(any());
  }

  // ---- assignTemplate ----

  @Test
  void assignTemplate_gameNotFound_returnsFalse() throws Exception {
    when(gameService.getGame(1)).thenReturn(null);

    assertThat(service.assignTemplate(1, 10L, false, CardTemplateType.HIGSCORE_CARD)).isFalse();
  }

  @Test
  void assignTemplate_templateNotFound_returnsFalse() throws Exception {
    Game game = mock(Game.class);
    when(gameService.getGame(1)).thenReturn(game);
    when(templateMappingRepository.findById(10L)).thenReturn(Optional.empty());

    assertThat(service.assignTemplate(1, 10L, false, CardTemplateType.HIGSCORE_CARD)).isFalse();
  }

  // ---- copyAssignments ----

  @Test
  void copyAssignments_copiesTheOwnDesignAndSharesTheTemplate() throws Exception {
    CardTemplate design = new CardTemplate();
    design.setId(5L);
    design.setParentId(1L);
    design.setName(CardTemplate.CARD_TEMPLATE_PREFIX + "10");
    design.setTemplateType(CardTemplateType.HIGSCORE_CARD);
    TemplateMapping designMapping = new TemplateMapping();
    designMapping.setCardTemplate(design);
    CardTemplate parent = new CardTemplate();
    parent.setId(1L);
    parent.setName("Parent");
    parent.setTemplateType(CardTemplateType.HIGSCORE_CARD);
    TemplateMapping parentMapping = new TemplateMapping();
    parentMapping.setCardTemplate(parent);
    CardTemplate wheel = new CardTemplate();
    wheel.setId(7L);
    wheel.setName("My Wheel");
    wheel.setTemplateType(CardTemplateType.WHEEL);
    TemplateMapping wheelMapping = new TemplateMapping();
    wheelMapping.setCardTemplate(wheel);
    TemplateMapping[] saved = new TemplateMapping[1];
    when(templateMappingRepository.findById(any())).thenAnswer(i -> switch (((Long) i.getArgument(0)).intValue()) {
      case 1 -> Optional.of(parentMapping);
      case 5 -> Optional.of(designMapping);
      case 7 -> Optional.of(wheelMapping);
      case 20 -> Optional.ofNullable(saved[0]);
      default -> Optional.empty();
    });
    when(templateMappingRepository.saveAndFlush(any())).thenAnswer(i -> {
      saved[0] = i.getArgument(0);
      saved[0].setId(20L);
      return saved[0];
    });
    Game original = new Game();
    original.setId(10);
    original.setCardDisabled(true);
    original.setHighscoreCardTemplateId(5L);
    original.setWheelTemplateId(7L);
    Game target = new Game();
    target.setId(11);

    service.copyAssignments(original, target);

    assertThat(target.getHighscoreCardTemplateId()).isEqualTo(20L);
    assertThat(saved[0].getTemplate().getName()).isEqualTo(CardTemplate.CARD_TEMPLATE_PREFIX + "11");
    assertThat(saved[0].getTemplate().getParentId()).isEqualTo(1L);
    assertThat(target.getWheelTemplateId()).isEqualTo(7L);
    assertThat(target.isCardDisabled()).isTrue();
    verify(gameService).save(target);
  }
}
