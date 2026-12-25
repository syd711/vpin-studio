package de.mephisto.vpin.server.discord;

import de.mephisto.vpin.connectors.discord.BotCommand;
import de.mephisto.vpin.connectors.discord.BotCommandResponse;
import de.mephisto.vpin.connectors.discord.DiscordCommandResolver;
import de.mephisto.vpin.server.competitions.Competition;
import de.mephisto.vpin.server.competitions.CompetitionService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.highscores.HighscoreMetadata;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.Score;
import de.mephisto.vpin.server.players.PlayerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.mephisto.vpin.server.competitions.RankedPlayer;
import de.mephisto.vpin.server.games.Game;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class DiscordBotResponseServiceTest {

  @Mock
  private CompetitionService competitionService;
  @Mock
  private HighscoreService highscoreService;
  @Mock
  private GameService gameService;
  @Mock
  private PlayerService playerService;
  @Mock
  private DiscordService discordService;

  @InjectMocks
  private DiscordBotResponseService service;

  private BotCommand commandFor(String raw) {
    DiscordCommandResolver resolver = mock(DiscordCommandResolver.class);
    return new BotCommand(1L, "/" + raw, resolver);
  }

  // ---- onBotCommand — CMD_COMMANDS ----

  @Test
  void onBotCommand_returnsCommandSummary_forCommandsCmd() {
    BotCommand cmd = commandFor(BotCommand.CMD_COMMANDS);

    BotCommandResponse response = service.onBotCommand(cmd);

    assertNotNull(response);
    assertNotNull(response.toDiscordMarkup());
    assertTrue(response.toDiscordMarkup().contains("commands"));
  }

  // ---- onBotCommand — CMD_HELP ----

  @Test
  void onBotCommand_returnsCommandSummary_forHelpCmd() {
    BotCommand cmd = commandFor(BotCommand.CMD_HELP);

    BotCommandResponse response = service.onBotCommand(cmd);

    assertNotNull(response);
    assertNotNull(response.toDiscordMarkup());
  }

  // ---- onBotCommand — CMD_COMPETITIONS (empty) ----

  @Test
  void onBotCommand_returnsNoCompetitions_whenNoneActive() {
    when(competitionService.getActiveCompetitions()).thenReturn(Collections.emptyList());
    BotCommand cmd = commandFor(BotCommand.CMD_COMPETITIONS);

    BotCommandResponse response = service.onBotCommand(cmd);

    assertNotNull(response);
    assertTrue(response.toDiscordMarkup().contains("No active competitions"));
  }

  // ---- onBotCommand — CMD_HS without parameter ----

  @Test
  void onBotCommand_returnsMissingParam_forHsCmdWithNoParameter() {
    BotCommand cmd = commandFor(BotCommand.CMD_HS);

    BotCommandResponse response = service.onBotCommand(cmd);

    assertNotNull(response);
    assertTrue(response.toDiscordMarkup().contains("Missing search parameter"));
  }

  // ---- onBotCommand — CMD_FIND without parameter ----

  @Test
  void onBotCommand_returnsMissingParam_forFindCmdWithNoParameter() {
    BotCommand cmd = commandFor(BotCommand.CMD_FIND);

    BotCommandResponse response = service.onBotCommand(cmd);

    assertNotNull(response);
    assertTrue(response.toDiscordMarkup().contains("Missing search parameter"));
  }

  // ---- onBotCommand — unknown command ----

  @Test
  void onBotCommand_returnsUnknownCommand_forUnrecognisedCmd() {
    BotCommand cmd = commandFor("unknowncmd");

    BotCommandResponse response = service.onBotCommand(cmd);

    assertNotNull(response);
    assertTrue(response.toDiscordMarkup().contains("Unknown bot command"));
  }

  // ---- table matching ----

  private Game game(int id, String name) {
    Game game = mock(Game.class);
    lenient().when(game.getId()).thenReturn(id);
    lenient().when(game.getGameDisplayName()).thenReturn(name);
    return game;
  }

  @Test
  void onBotCommand_hsMatchesUppercaseSearchTerm() {
    Game game = game(5, "Medieval Madness");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(game));

    BotCommandResponse response = service.onBotCommand(commandFor("hs Medieval MADNESS"));

    String markup = response.toDiscordMarkup();
    assertTrue(markup.contains("Medieval Madness"), markup);
    assertFalse(markup.contains("No matching table"), markup);
  }

  @Test
  void onBotCommand_hsPrefersIdMatchOverNameMatch() {
    Game byName = game(1, "Table 12");
    Game byId = game(12, "Attack from Mars");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(byName, byId));

    BotCommandResponse response = service.onBotCommand(commandFor("hs 12"));

    assertTrue(response.toDiscordMarkup().contains("Attack from Mars"));
  }

  private Game game(int id, String name, String emulatorName) {
    Game game = game(id, name);
    GameEmulator emulator = mock(GameEmulator.class);
    lenient().when(emulator.getName()).thenReturn(emulatorName);
    lenient().when(game.getEmulator()).thenReturn(emulator);
    lenient().when(game.isVpxGame()).thenReturn(true);
    return game;
  }

  @Test
  void onBotCommand_hsUsesInstallationWithScores_andDoesNotSaveThem() {
    Game vpx108 = game(1, "Medieval Madness", "VPX 10.8");
    Game vpx109 = game(2, "Medieval Madness", "VPX 10.9");
    when(gameService.getKnownGames(-1)).thenReturn(List.of(vpx108, vpx109));
    HighscoreMetadata metadata = new HighscoreMetadata();
    metadata.setRaw("1) ??? 1.000.000");
    when(highscoreService.readHighscore(vpx108)).thenReturn(new HighscoreMetadata());
    when(highscoreService.readHighscore(vpx109)).thenReturn(metadata);
    when(highscoreService.parseScores(any(), any(), eq(vpx109), anyLong())).thenReturn(List.of(new Score(Instant.now(), 2, "MFA", null, null, 1000000, 1)));

    String markup = service.onBotCommand(commandFor("hs medieval")).toDiscordMarkup();

    assertTrue(markup.contains("Medieval Madness (VPX 10.9)"), markup);
    assertTrue(markup.contains("MFA"), markup);
    assertFalse(markup.contains("???"), markup);
    verify(highscoreService, never()).scanScore(any(Game.class), any());
  }

  @Test
  void onBotCommand_findShowsEmulatorOfTablesWithSameName() {
    List<Game> games = List.of(game(1, "Medieval Madness", "VPX 10.8"), game(2, "Medieval Madness", "VPX 10.9"));
    when(gameService.getKnownGames(-1)).thenReturn(games);

    String markup = service.onBotCommand(commandFor("find medieval")).toDiscordMarkup();

    assertTrue(markup.contains("Medieval Madness (VPX 10.8) [ID 1]"), markup);
    assertTrue(markup.contains("Medieval Madness (VPX 10.9) [ID 2]"), markup);
  }

  @Test
  void onBotCommand_findMatchesCaseInsensitive() {
    List<Game> games = List.of(game(1, "Medieval Madness"), game(2, "Twilight Zone"));
    when(gameService.getKnownGames(-1)).thenReturn(games);

    String markup = service.onBotCommand(commandFor("find MEDIEVAL")).toDiscordMarkup();

    assertTrue(markup.contains("Medieval Madness [ID 1]"));
    assertFalse(markup.contains("Twilight Zone"));
  }

  @Test
  void onBotCommand_playerWithoutInitials_returnsMissingParameter() {
    String markup = service.onBotCommand(commandFor(BotCommand.CMD_PLAYER)).toDiscordMarkup();

    assertTrue(markup.contains("Missing initials"));
    verifyNoInteractions(playerService);
  }

  @Test
  void onBotCommand_ranksAreLimited() {
    List<RankedPlayer> ranks = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      RankedPlayer player = mock(RankedPlayer.class);
      lenient().when(player.getInitials()).thenReturn("P" + i);
      ranks.add(player);
    }
    when(highscoreService.getPlayersByRanks()).thenReturn(ranks);

    String markup = service.onBotCommand(commandFor(BotCommand.CMD_RANKS)).toDiscordMarkup();

    assertTrue(markup.contains("#25 "));
    assertFalse(markup.contains("#26 "));
  }
}
