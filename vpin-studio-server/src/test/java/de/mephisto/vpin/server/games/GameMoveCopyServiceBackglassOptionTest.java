package de.mephisto.vpin.server.games;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GameMoveCopyServiceBackglassOptionTest {
  private final GameService gameService = mock(GameService.class);
  private final GameMoveCopyService service = new GameMoveCopyService();
  private final Game original = new Game();
  private final Game target = new Game();

  @BeforeEach
  void setUp() {
    ReflectionTestUtils.setField(service, "gameService", gameService);
    when(gameService.getGame(2)).thenReturn(target);
  }

  @Test
  void optionIsCarriedOver() throws Exception {
    original.setBackglassRandomized(true);
    service.copyBackglassRandomized(original, 2);
    assertThat(target.isBackglassRandomized()).isTrue();
    verify(gameService).save(target);
  }

  @Test
  void optionOfOverwrittenTableIsReplaced() throws Exception {
    target.setBackglassRandomized(true);
    service.copyBackglassRandomized(original, 2);
    assertThat(target.isBackglassRandomized()).isFalse();
    verify(gameService).save(target);
  }

  @Test
  void nothingIsSavedWithoutChange() throws Exception {
    service.copyBackglassRandomized(original, 2);
    verify(gameService, never()).save(any());
  }

  @Test
  void failureDoesNotAbortTheMove() throws Exception {
    original.setBackglassRandomized(true);
    when(gameService.save(target)).thenThrow(new IllegalStateException("db locked"));
    assertThatCode(() -> service.copyBackglassRandomized(original, 2)).doesNotThrowAnyException();
  }
}
