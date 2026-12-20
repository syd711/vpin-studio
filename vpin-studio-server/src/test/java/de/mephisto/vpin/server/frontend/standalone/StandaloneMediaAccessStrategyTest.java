package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class StandaloneMediaAccessStrategyTest {

  private static final String TABLE = "Medieval Madness (Williams 1997)";

  @TempDir
  File tablesFolder;

  private File tableFolder;
  private File mediasFolder;
  private Game game;
  private final StandaloneMediaAccessStrategy strategy = new StandaloneMediaAccessStrategy();

  @BeforeEach
  void setUp() {
    tableFolder = new File(tablesFolder, TABLE);
    mediasFolder = new File(tableFolder, "medias");
    game = game(new File(tableFolder, TABLE + ".vpx"), "Medieval Madness");
  }

  private Game game(File gameFile, String gameName) {
    GameEmulator emulator = mock(GameEmulator.class);
    when(emulator.getGamesFolder()).thenReturn(tablesFolder);
    Game game = mock(Game.class);
    when(game.getGameFile()).thenReturn(gameFile);
    when(game.getGameFolder()).thenReturn(gameFile.getParentFile());
    when(game.getGameName()).thenReturn(gameName);
    when(game.getEmulator()).thenReturn(emulator);
    return game;
  }

  private File media(String name) throws IOException {
    File file = new File(mediasFolder, name);
    file.getParentFile().mkdirs();
    file.createNewFile();
    return file;
  }

  @Test
  void getScreenMediaFiles_findsTheFilesOfTheScreen() throws IOException {
    File playfield = media("(Playfield) " + TABLE + ".mp4");
    File playfield2 = media("(Playfield) " + TABLE + "01.mp4");
    media("(Backglass) " + TABLE + ".mp4");
    media("(Playfield) Another Table.mp4");

    assertThat(strategy.getScreenMediaFiles(game, VPinScreen.PlayField, null))
        .containsExactlyInAnyOrder(playfield, playfield2);
  }

  @Test
  void getScreenMediaFiles_findsMediaCapturedByVpx() throws IOException {
    // the built-in frontend of VPX writes "(Type) <table file name>.f4v" / ".webp"
    Game captured = game(new File(tableFolder, "Medieval Madness v1.2.vpx"), "Medieval Madness");
    File video = media("(Playfield) Medieval Madness v1.2.f4v");
    File byFolder = media("(Playfield) " + TABLE + ".mp4");
    File still = media("(Backglass) Medieval Madness v1.2.webp");
    media("(Playfield) Medieval Madness v1.3.f4v");

    assertThat(strategy.getScreenMediaFiles(captured, VPinScreen.PlayField, null)).containsExactlyInAnyOrder(video, byFolder);
    assertThat(strategy.getScreenMediaFiles(captured, VPinScreen.BackGlass, null)).containsExactly(still);
  }

  @Test
  void renameTableMedia_onlyRenamesMediaNamedAfterTheTableFile() throws IOException {
    media("(Playfield) v1.2.f4v");
    File byFolder = media("(Backglass) " + TABLE + ".mp4");

    assertThat(StandaloneMediaAccessStrategy.renameTableMedia(tableFolder, "v1.2", "v1.3")).isEqualTo(1);
    assertThat(new File(mediasFolder, "(Playfield) v1.3.f4v")).exists();
    assertThat(StandaloneMediaAccessStrategy.renameTableMedia(tableFolder, TABLE, "v1.4")).isZero();
    assertThat(byFolder).exists();
  }

  @Test
  void getScreenMediaFiles_dmdIsTheScoreViewAndReadsTheLegacyTypes() throws IOException {
    File scoreView = media("(ScoreView) " + TABLE + ".mp4");
    File dmd = media("(DMD) " + TABLE + ".png");
    File fullDmd = media("(FullDMD) " + TABLE + ".mp4");

    assertThat(strategy.getScreenMediaFiles(game, VPinScreen.DMD, null)).containsExactlyInAnyOrder(scoreView, dmd, fullDmd);
    // no FullDMD screen, the files would be listed twice
    assertThat(strategy.getScreenMediaFiles(game, VPinScreen.Menu, null)).isEmpty();
  }

  @Test
  void createMedia_writesScoreViewForDmdAndFullDmd() throws IOException {
    // VPX 10.9 shows only "(ScoreView)" media on its score window
    assertThat(strategy.createMedia(game, VPinScreen.DMD, "mp4", false)).hasName("(ScoreView) " + TABLE + ".mp4");
    // e.g. the FullDMD media of a Popper backup or a recording of the full DMD of the screenres.txt
    assertThat(strategy.createMedia(game, VPinScreen.Menu, "mp4", false)).hasName("(ScoreView) " + TABLE + ".mp4");

    media("(ScoreView) " + TABLE + ".mp4");
    assertThat(strategy.createMedia(game, VPinScreen.Menu, "mp4", true)).hasName("(ScoreView) " + TABLE + "01.mp4");
  }

  @Test
  void getScreenMediaFiles_isCaseInsensitive() throws IOException {
    File wheel = media("(wheel) " + TABLE.toLowerCase() + ".PNG");

    assertThat(strategy.getScreenMediaFiles(game, VPinScreen.Wheel, null)).containsExactly(wheel);
  }

  @Test
  void getScreenMediaFiles_withoutMediasFolder_isEmpty() {
    assertThat(strategy.getScreenMediaFiles(game, VPinScreen.PlayField, null)).isEmpty();
    assertThat(mediasFolder).doesNotExist();
  }

  @Test
  void createMedia_usesTheTypeAndFolderName() {
    File out = strategy.createMedia(game, VPinScreen.BackGlass, "mp4", false);

    assertThat(out).isEqualTo(new File(mediasFolder, "(Backglass) " + TABLE + ".mp4"));
    assertThat(mediasFolder).isDirectory();
  }

  @Test
  void createMedia_append_numbersTheFile() throws IOException {
    media("(Playfield) " + TABLE + ".mp4");

    File out = strategy.createMedia(game, VPinScreen.PlayField, "mp4", true);

    assertThat(out).isEqualTo(new File(mediasFolder, "(Playfield) " + TABLE + "01.mp4"));
    // a numbered file is still found as media of the screen
    assertThat(StandaloneMediaAccessStrategy.mediaPattern(new String[]{"Playfield"}, TABLE).matcher(out.getName()).matches()).isTrue();
  }

  @Test
  void deleteMedia_onlyDeletesTheFilesOfTheScreen() throws IOException {
    File playfield = media("(Playfield) " + TABLE + ".mp4");
    File backglass = media("(Backglass) " + TABLE + ".mp4");

    assertThat(strategy.deleteMedia(game, VPinScreen.PlayField)).isTrue();

    assertThat(playfield).doesNotExist();
    assertThat(backglass).exists();
  }

  @Test
  void getMediaName_tableInTablesFolder_usesTheTableName() {
    Game rootGame = game(new File(tablesFolder, "Medieval Madness.vpx"), "Medieval Madness");

    assertThat(StandaloneMediaAccessStrategy.getMediaName(rootGame)).isEqualTo("Medieval Madness");
    assertThat(strategy.getGameMediaFolder(rootGame, VPinScreen.PlayField, null, false))
        .isEqualTo(new File(tablesFolder, "medias"));
  }

  @Test
  void supportedScreens_haveAMediaType() {
    List<VPinScreen> screens = StandaloneMediaAccessStrategy.getSupportedScreens();

    assertThat(screens).contains(VPinScreen.PlayField, VPinScreen.BackGlass, VPinScreen.DMD, VPinScreen.Wheel);
    assertThat(screens).doesNotContain(VPinScreen.Logo, VPinScreen.Menu);
  }

  @Test
  void isSharingMedia_tableVersionsInTheSameFolder() {
    // e.g. "v1.0.vpx" and "v1.1.vpx" of the same table folder: deleting one must keep the media of the other
    Game other = game(new File(tableFolder, TABLE + " v1.1.vpx"), "Medieval Madness v1.1");
    Game elsewhere = game(new File(new File(tablesFolder, "Attack from Mars (Bally 1995)"), "Attack from Mars.vpx"), "Medieval Madness");

    assertThat(strategy.isSharingMedia(game, other)).isTrue();
    assertThat(strategy.isSharingMedia(game, elsewhere)).isFalse();
  }

  @Test
  void renameMediaFileName_keepsTypeIndexAndExtension() {
    assertThat(StandaloneMediaAccessStrategy.renameMediaFileName("(Playfield) " + TABLE + ".mp4", TABLE, "MM Clone"))
        .isEqualTo("(Playfield) MM Clone.mp4");
    assertThat(StandaloneMediaAccessStrategy.renameMediaFileName("(wheel) " + TABLE.toLowerCase() + "01.PNG", TABLE, "MM Clone"))
        .isEqualTo("(wheel) MM Clone01.PNG");
  }

  @Test
  void renameMediaFileName_otherFiles_areNotRenamed() {
    assertThat(StandaloneMediaAccessStrategy.renameMediaFileName("(Playfield) Another Table.mp4", TABLE, "MM Clone")).isNull();
    assertThat(StandaloneMediaAccessStrategy.renameMediaFileName("(Playfield) " + TABLE + "2.mp4", TABLE, "MM Clone")).isNull();
    assertThat(StandaloneMediaAccessStrategy.renameMediaFileName("readme.txt", TABLE, "MM Clone")).isNull();
  }

  @Test
  void getScreenMediaFiles_tablesInTablesFolder_doNotMatchLongerNames() throws IOException {
    Game foo = game(new File(tablesFolder, "Foo.vpx"), "Foo");
    File fooMedia = new File(tablesFolder, "medias/(Playfield) Foo.mp4");
    File foo01 = new File(tablesFolder, "medias/(Playfield) Foo01.mp4");
    File foo2Media = new File(tablesFolder, "medias/(Playfield) Foo2.mp4");
    for (File f : List.of(fooMedia, foo01, foo2Media)) {
      f.getParentFile().mkdirs();
      f.createNewFile();
    }

    assertThat(strategy.getScreenMediaFiles(foo, VPinScreen.PlayField, null)).containsExactlyInAnyOrder(fooMedia, foo01);
  }
}
