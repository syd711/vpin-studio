package de.mephisto.vpin.server.frontend.standalone;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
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

  private File defaultFile(Game game, VPinScreen screen) {
    return strategy.getDefaultMediaFile(game, screen, strategy.getScreenMediaFiles(game, screen, null));
  }

  @Test
  void getDefaultMediaFile_scoreViewWinsOverTheLegacyTypes() throws IOException {
    media("(DMD) " + TABLE + ".mp4");
    File fullDmd = media("(FullDMD) " + TABLE + ".mp4");
    assertThat(defaultFile(game, VPinScreen.DMD)).isEqualTo(fullDmd);

    // VPX shows it although only the legacy media is named after the table
    File scoreView = media("(ScoreView) Any Name.png");
    assertThat(defaultFile(game, VPinScreen.DMD)).isEqualTo(scoreView);
  }

  @Test
  void flyerAndHelp_areListedButNotShownByVpx() throws IOException {
    File flyer = media("(Flyer) " + TABLE + ".png");
    assertThat(defaultFile(game, VPinScreen.GameInfo)).isEqualTo(flyer);
    assertThat(strategy.isMediaMissing(game, VPinScreen.GameInfo, null)).isTrue();

    File info = media("(GameInfo) " + TABLE + ".png");
    assertThat(defaultFile(game, VPinScreen.GameInfo)).isEqualTo(info);
    assertThat(strategy.isMediaMissing(game, VPinScreen.GameInfo, null)).isFalse();
    assertThat(defaultFile(game, VPinScreen.GameHelp)).isNull();
  }

  @Test
  void isMediaMissing_legacyDmdIsNotShown() throws IOException {
    media("(FullDMD) " + TABLE + ".mp4");
    assertThat(strategy.isMediaMissing(game, VPinScreen.DMD, null)).isTrue();
    media("(ScoreView) " + TABLE + ".mp4");
    assertThat(strategy.isMediaMissing(game, VPinScreen.DMD, null)).isFalse();

    assertThat(strategy.isMediaMissing(game, VPinScreen.BackGlass, null)).isTrue();
    media("(Backglass) " + TABLE + ".png");
    assertThat(strategy.isMediaMissing(game, VPinScreen.BackGlass, null)).isFalse();
  }

  @Test
  void getDefaultMediaFile_tableFileThenFolderThenAnyName() throws IOException {
    Game version = game(new File(tableFolder, "v1.2.vpx"), "Medieval Madness");
    File other = media("(Playfield) A.mp4");
    assertThat(defaultFile(version, VPinScreen.PlayField)).isEqualTo(other);

    File byFolder = media("(Playfield) " + TABLE + ".mp4");
    assertThat(defaultFile(version, VPinScreen.PlayField)).isEqualTo(byFolder);

    File byTable = media("(Playfield) v1.2.webp");
    assertThat(defaultFile(version, VPinScreen.PlayField)).isEqualTo(byTable);
  }

  @Test
  void getDefaultMediaFile_animatedWinsOverStill() throws IOException {
    File jpg = media("(Backglass) " + TABLE + ".jpg");
    File png = media("(Backglass) " + TABLE + ".png");
    assertThat(defaultFile(game, VPinScreen.BackGlass)).isEqualTo(jpg);

    // signature, then an empty acTL chunk
    Files.write(png.toPath(), new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 0, 'a', 'c', 'T', 'L', 0, 0, 0, 0});
    assertThat(defaultFile(game, VPinScreen.BackGlass)).isEqualTo(png);

    png.delete();
    File webm = media("(Backglass) " + TABLE + ".webm");
    assertThat(defaultFile(game, VPinScreen.BackGlass)).isEqualTo(webm);
  }

  @Test
  void getDefaultMediaFile_ignoresUnsupportedFiles() throws IOException {
    media("(Audio) " + TABLE + ".mp4");
    File ogg = media("(Audio) " + TABLE + ".ogg");

    assertThat(defaultFile(game, VPinScreen.Audio)).isEqualTo(ogg);
  }

  @Test
  void createReplacement_replacesTheCaptureOfVpx() throws IOException {
    Game version = game(new File(tableFolder, "v1.2.vpx"), "Medieval Madness");
    File capture = media("(Playfield) v1.2.f4v");
    File still = media("(Playfield) v1.2.jpg");
    File byFolder = media("(Playfield) " + TABLE + ".mp4");

    File out = strategy.createReplacement(version, VPinScreen.PlayField, "png");
    assertThat(out).isEqualTo(new File(mediasFolder, "(Playfield) v1.2.png"));
    out.createNewFile();

    List<File> obsolete = strategy.getObsoleteMedia(version, VPinScreen.PlayField, capture, out);
    assertThat(obsolete).containsExactlyInAnyOrder(capture, still).doesNotContain(byFolder);
    obsolete.forEach(File::delete);
    assertThat(defaultFile(version, VPinScreen.PlayField)).isEqualTo(out);
  }

  @Test
  void createReplacement_legacyDmdBecomesScoreView() throws IOException {
    File dmd = media("(DMD) " + TABLE + ".mp4");

    File out = strategy.createReplacement(game, VPinScreen.DMD, "mp4");
    assertThat(out).hasName("(ScoreView) " + TABLE + ".mp4");
    out.createNewFile();
    assertThat(strategy.getObsoleteMedia(game, VPinScreen.DMD, dmd, out)).containsExactly(dmd);
  }

  @Test
  void createReplacement_keepsMediaWithOtherNames() throws IOException {
    // it can belong to another table version in the same folder
    File other = media("(Backglass) v1.1.mp4");

    File out = strategy.createReplacement(game, VPinScreen.BackGlass, "png");
    assertThat(out).hasName("(Backglass) " + TABLE + ".png");
    out.createNewFile();
    assertThat(strategy.getObsoleteMedia(game, VPinScreen.BackGlass, other, out)).isEmpty();
    assertThat(defaultFile(game, VPinScreen.BackGlass)).isEqualTo(out);
  }

  @Test
  void createReplacement_sameFile_isNotObsolete() throws IOException {
    File current = media("(Backglass) " + TABLE + ".mp4");

    File out = strategy.createReplacement(game, VPinScreen.BackGlass, "mp4");
    assertThat(out).isEqualTo(current);
    assertThat(strategy.getObsoleteMedia(game, VPinScreen.BackGlass, current, out)).isEmpty();
  }

  @Test
  void isSharingMediaFile_onlyForMediaTheOtherTableUses() throws IOException {
    Game other = game(new File(tableFolder, "v1.1.vpx"), "Medieval Madness");
    File byFolder = media("(Playfield) " + TABLE + "01.mp4");
    assertThat(strategy.isSharingMediaFile(game, other, VPinScreen.PlayField, byFolder)).isTrue();

    Game version = game(new File(tableFolder, "v1.2.vpx"), "Medieval Madness");
    File byTable = media("(Playfield) v1.2.mp4");
    assertThat(strategy.isSharingMediaFile(version, other, VPinScreen.PlayField, byTable)).isFalse();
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

    assertThat(screens).contains(VPinScreen.PlayField, VPinScreen.BackGlass, VPinScreen.DMD, VPinScreen.Wheel, VPinScreen.Logo);
    assertThat(screens).doesNotContain(VPinScreen.Menu);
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

  @Test
  void createGeneratedMedia_winsAfterTheBackupOfTheVideo() throws IOException {
    File video = media("(Topper) " + TABLE + ".mp4");
    File still = media("(Topper) " + TABLE + ".jpg");

    File card = strategy.createGeneratedMedia(game, VPinScreen.Topper, "png");
    assertThat(card).hasName("(Topper) " + TABLE + ".png");
    card.createNewFile();

    List<File> hiding = strategy.getObsoleteMedia(game, VPinScreen.Topper, null, card);
    assertThat(hiding).containsExactlyInAnyOrder(video, still);
    for (File file : hiding) {
      assertThat(StandaloneMediaAccessStrategy.backupMedia(game, file)).exists();
    }
    assertThat(defaultFile(game, VPinScreen.Topper)).isEqualTo(card);
    assertThat(new File(mediasFolder, "(Topper) " + TABLE + "01.mp4")).exists();
    // the next generation has nothing to rename
    assertThat(strategy.getObsoleteMedia(game, VPinScreen.Topper, null, card)).isEmpty();
  }

  @Test
  void createGeneratedMedia_severalTablesInTheFolder_usesTheTableFileName() throws IOException {
    File byFolder = media("(Wheel) " + TABLE + ".apng");
    new File(tableFolder, "v1.vpx").createNewFile();
    new File(tableFolder, "v101.vpx").createNewFile();
    Game version = game(new File(tableFolder, "v1.vpx"), "Medieval Madness");

    File card = strategy.createGeneratedMedia(version, VPinScreen.Wheel, "png");
    assertThat(card).hasName("(Wheel) v1.png");
    card.createNewFile();
    // the wheel named after the folder is still used by the other table
    assertThat(strategy.getObsoleteMedia(version, VPinScreen.Wheel, null, card)).isEmpty();
    assertThat(byFolder).exists();
    assertThat(defaultFile(version, VPinScreen.Wheel)).isEqualTo(card);
    // "v101" is the name of the other table
    assertThat(StandaloneMediaAccessStrategy.backupMedia(version, card)).hasName("(Wheel) v102.png");
  }
}
