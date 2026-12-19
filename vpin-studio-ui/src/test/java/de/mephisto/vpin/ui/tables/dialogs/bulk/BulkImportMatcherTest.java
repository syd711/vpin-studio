package de.mephisto.vpin.ui.tables.dialogs.bulk;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class BulkImportMatcherTest {

  private static GameRepresentation game(int id, String name, String file) {
    GameRepresentation g = new GameRepresentation();
    g.setId(id);
    g.setGameDisplayName(name);
    g.setGameFileName(file);
    return g;
  }

  private final GameRepresentation addams = game(1, "The Addams Family (Bally 1992)", "Addams Family.vpx");
  private final GameRepresentation tz = game(2, "Twilight Zone (Bally 1993)", "Twilight Zone.vpx");

  @Test
  public void matchesByFilename() {
    BulkImportMatcher matcher = new BulkImportMatcher(Arrays.asList(addams, tz));
    List<BulkImportMatcher.Match> result = matcher.suggest(new File("C:/in/Addams_Family_Instructions_v2.png"), new File("C:/in"), BulkImportMatcher.MatchMode.FILENAME, 3);
    assertFalse(result.isEmpty());
    assertEquals(1, result.get(0).game.getId());
    assertTrue(result.get(0).score > 0.6);
  }

  @Test
  public void matchesByFolder() {
    BulkImportMatcher matcher = new BulkImportMatcher(Arrays.asList(addams, tz));
    List<BulkImportMatcher.Match> result = matcher.suggest(new File("C:/in/Twilight Zone/help.png"), new File("C:/in"), BulkImportMatcher.MatchMode.FOLDER, 3);
    assertEquals(2, result.get(0).game.getId());
    assertEquals("folder", result.get(0).source);
  }

  @Test
  public void filenameModeIgnoresFolder() {
    BulkImportMatcher matcher = new BulkImportMatcher(Arrays.asList(addams, tz));
    assertTrue(matcher.suggest(new File("C:/in/Twilight Zone/help.png"), new File("C:/in"), BulkImportMatcher.MatchMode.FILENAME, 3).isEmpty());
  }

  @Test
  public void matchesByVpsTableId() {
    tz.setExtTableId("fVjpuc-H");
    BulkImportMatcher matcher = new BulkImportMatcher(Arrays.asList(addams, tz));
    List<BulkImportMatcher.Match> byFile = matcher.suggest(new File("C:/in/fVjpuc-H.png"), new File("C:/in"), BulkImportMatcher.MatchMode.FILENAME, 3);
    assertEquals(2, byFile.get(0).game.getId());
    assertEquals("vps", byFile.get(0).source);
    assertEquals(1.0, byFile.get(0).score);

    List<BulkImportMatcher.Match> byFolder = matcher.suggest(new File("C:/in/fVjpuc-H/wheel.png"), new File("C:/in"), BulkImportMatcher.MatchMode.FOLDER, 3);
    assertEquals(2, byFolder.get(0).game.getId());
    assertEquals("vps", byFolder.get(0).source);
  }

  /**
   * Help card names from issue #1117, written together without separators.
   */
  @Test
  public void matchesNamesWrittenTogether() {
    List<GameRepresentation> games = Arrays.asList(
        game(10, "Dark (1986)", "Dark (1986).vpx"),
        game(11, "Batman The Dark Knight (Stern 2008)", "Batman The Dark Knight.vpx"),
        game(12, "Attack and Revenge from Mars", "Attack and Revenge from Mars.vpx"),
        game(13, "Attack from Mars (Bally 1995)", "Attack from Mars.vpx"),
        game(14, "Ace of Speed (Original 2019)", "Ace of Speed.vpx"),
        game(15, "Dr. Dude (Bally 1990)", "Dr Dude.vpx"),
        game(16, "F-14 Tomcat (Williams 1987)", "F14 Tomcat.vpx"),
        game(17, "Fish Tales (Williams 1992)", "Fish Tales.vpx"),
        game(18, "Funhouse (Williams 1990)", "Funhouse.vpx"),
        game(19, "Red & Ted's Road Show (Williams 1994)", "Road Show.vpx"),
        game(20, "Whirlwind (Williams 1990)", "Whirlwind (Williams 1990) VPW 1.1.vpx"),
        game(21, "Batman (Data East 1991)", "Batman.vpx"),
        game(22, "Batman 66 (Stern 2016)", "Batman 66.vpx"),
        game(23, "Flintstones (Williams 1994), The", "Flintstones.vpx"),
        game(24, "The A-Team", "A-Team.vpx"));
    BulkImportMatcher matcher = new BulkImportMatcher(games);

    assertBestMatch(matcher, "darkknight_help.png", 11);
    assertBestMatch(matcher, "attackfrommars_help.png", 13);
    assertBestMatch(matcher, "aceofspeed_help.png", 14);
    assertBestMatch(matcher, "drdude_help.png", 15);
    // "tomcat" is missing, so this is the best suggestion but below the default threshold
    assertEquals(16, matcher.suggest(new File("C:/in/f14_help.png"), new File("C:/in"), BulkImportMatcher.MatchMode.FILENAME, 3).get(0).game.getId());
    assertBestMatch(matcher, "fishtales_help.png", 17);
    assertBestMatch(matcher, "funhouse_help.png", 18);
    assertBestMatch(matcher, "fun_house_help.png", 18);
    assertBestMatch(matcher, "roadshow_help.png", 19);
    assertBestMatch(matcher, "whirlwind_help.png", 20);
    assertBestMatch(matcher, "batman66_help.png", 22);
    assertBestMatch(matcher, "flintstones_help.png", 23);
    assertBestMatch(matcher, "ateam_help.png", 24);
  }

  @Test
  public void partialNameIsNoCertainMatch() {
    BulkImportMatcher matcher = new BulkImportMatcher(List.of(game(10, "Dark (1986)", "Dark (1986).vpx")));
    List<BulkImportMatcher.Match> result = matcher.suggest(new File("C:/in/darkknight_help.png"), new File("C:/in"), BulkImportMatcher.MatchMode.FILENAME, 3);
    assertTrue(result.get(0).score < 0.8, "score " + result.get(0).score);
  }

  private static void assertBestMatch(BulkImportMatcher matcher, String fileName, int expectedId) {
    List<BulkImportMatcher.Match> result = matcher.suggest(new File("C:/in/" + fileName), new File("C:/in"), BulkImportMatcher.MatchMode.FILENAME, 3);
    assertFalse(result.isEmpty(), fileName + " has no match");
    assertEquals(expectedId, result.get(0).game.getId(), fileName + " matched " + result.get(0).game.getGameDisplayName());
    assertTrue(result.get(0).score >= 0.6, fileName + " score " + result.get(0).score);
  }

  @Test
  public void detectsScreen() {
    assertEquals(VPinScreen.BackGlass, BulkImportMatcher.detectScreen("Addams_Backglass"));
    assertEquals(VPinScreen.GameHelp, BulkImportMatcher.detectScreen("AddamsFamilyInstructions"));
    assertNull(BulkImportMatcher.detectScreen("Addams Family"));
    assertEquals(VPinScreen.DMD, BulkImportMatcher.detectScreen(new File("C:/in/DMD/addams.png"), new File("C:/in")));
    assertEquals(VPinScreen.Audio, BulkImportMatcher.detectScreen(new File("C:/in/addams.mp3"), new File("C:/in")));
    assertEquals(VPinScreen.BackGlass, BulkImportMatcher.detectScreen(new File("C:/in/BackGlass/Abra Ca Dabra (Gottlieb 1975).png"), new File("C:/in")));
    assertEquals(VPinScreen.PlayField, BulkImportMatcher.detectScreen(new File("C:/in/PlayField/Attack from Mars 2.0.2.mp4"), new File("C:/in")));
    assertEquals(VPinScreen.BackGlass, BulkImportMatcher.detectScreen("Back Glass"));
    assertEquals(VPinScreen.AudioLaunch, BulkImportMatcher.detectScreen("AudioLaunch"));
    assertEquals(VPinScreen.Menu, BulkImportMatcher.detectScreen("FullDMD"));
    assertEquals(VPinScreen.Other2, BulkImportMatcher.detectScreen("GameSelect"));
    assertTrue(BulkImportMatcher.tokenize("BackGlass").isEmpty());
  }

  @Test
  public void ignoresAuthorAndBracketParts() {
    GameRepresentation massEffect = game(3, "Mass Effect (Original 2026) Deadmanworking 1.0.5", "Mass Effect (Original 2026) Deadmanworking 1.0.5.vpx");
    GameRepresentation thunderbirds = game(4, "Thunderbirds original 2022 v1.0.2", "Thunderbirds original 2022 v1.0.2.vpx");
    GameRepresentation wpt = game(5, "World Poker Tour (Stern 2006) RobbyKingPin 2.4", "World Poker Tour (Stern 2006) RobbyKingPin 2.4.vpx");
    BulkImportMatcher matcher = new BulkImportMatcher(Arrays.asList(massEffect, thunderbirds, wpt));
    File root = new File("C:/in");

    List<BulkImportMatcher.Match> result = matcher.suggest(new File("C:/in/Audio/Mass Effect (Original 2026).mp3"), root, BulkImportMatcher.MatchMode.FILENAME_AND_FOLDER, 3);
    assertEquals(3, result.get(0).game.getId());
    assertEquals(1, result.get(0).score, 0.001);

    // copy number appended by the frontend
    result = matcher.suggest(new File("C:/in/Wheel/Mass Effect (Original 2026)02.png"), root, BulkImportMatcher.MatchMode.FILENAME_AND_FOLDER, 3);
    assertEquals(3, result.get(0).game.getId());
    assertEquals(1, result.get(0).score, 0.001);

    // the same author alone is no match
    result = matcher.suggest(new File("C:/in/Wheel/24 (Stern 2009) RobbyKingPin 2.3.1.png"), root, BulkImportMatcher.MatchMode.FILENAME_AND_FOLDER, 3);
    assertTrue(result.stream().noneMatch(m -> m.game.getId() == 5));
  }

  private static File tableFolder(Path root, String folder, String infoName, String json) throws Exception {
    Path medias = Files.createDirectories(root.resolve(folder).resolve("medias"));
    Files.writeString(root.resolve(folder).resolve(infoName), json, StandardCharsets.UTF_8);
    return medias.toFile();
  }

  @Test
  public void matchesByInfoFileVpsId(@TempDir Path root) throws Exception {
    tz.setExtTableId("fVjpuc-H");
    // the folder name says nothing, the information file names the table
    File medias = tableFolder(root, "TZ_VPW", "TZ_VPW.info", "{\"Info\": {\"Title\": \"Something else\", \"VPSId\": \"fVjpuc-H\"}}");
    BulkImportMatcher matcher = new BulkImportMatcher(Arrays.asList(addams, tz));
    List<BulkImportMatcher.Match> result = matcher.suggest(new File(medias, "bg.png"), root.toFile(), BulkImportMatcher.MatchMode.FILENAME_AND_FOLDER, 3);
    assertEquals(2, result.get(0).game.getId());
    assertEquals("info", result.get(0).source);
    assertEquals(1.0, result.get(0).score);
  }

  @Test
  public void matchesByInfoFileTitle(@TempDir Path root) throws Exception {
    // no VPS id, the title is matched like a name; the only .info of the folder counts even when named after the table
    File medias = tableFolder(root, "Table1", "AFM_v2.info", "{\"Info\": {\"Title\": \"The Addams Family\", \"Manufacturer\": \"Bally\"}}");
    BulkImportMatcher matcher = new BulkImportMatcher(Arrays.asList(addams, tz));
    List<BulkImportMatcher.Match> result = matcher.suggest(new File(medias, "wheel.png"), root.toFile(), BulkImportMatcher.MatchMode.FILENAME_AND_FOLDER, 3);
    assertEquals(1, result.get(0).game.getId());
    assertEquals("info", result.get(0).source);

    // the file name mode ignores folders and their information files
    assertTrue(matcher.suggest(new File(medias, "wheel.png"), root.toFile(), BulkImportMatcher.MatchMode.FILENAME, 3).isEmpty());
  }

  @Test
  public void ignoresInfoFilesAboveRootAndBrokenOnes(@TempDir Path root) throws Exception {
    Files.writeString(root.resolve("Twilight Zone.info"), "{\"Info\": {\"Title\": \"Twilight Zone\"}}");
    File source = Files.createDirectories(root.resolve("source").resolve("Table1")).toFile();
    Files.writeString(source.toPath().resolve("Table1.info"), "not json");
    BulkImportMatcher matcher = new BulkImportMatcher(Arrays.asList(addams, tz));
    assertTrue(matcher.suggest(new File(source, "bg.png"), source.getParentFile(), BulkImportMatcher.MatchMode.FOLDER, 3).isEmpty());
  }
}
