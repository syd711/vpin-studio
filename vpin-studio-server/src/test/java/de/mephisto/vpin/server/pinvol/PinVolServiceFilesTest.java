package de.mephisto.vpin.server.pinvol;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.pinvol.PinVolPreferences;
import de.mephisto.vpin.restclient.pinvol.PinVolTableEntry;
import de.mephisto.vpin.restclient.pinvol.PinVolUpdate;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.SystemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Reading and writing of the PinVol files, the expectations follow the PinVol sources (UIWin.cs, AppMonitor.cs).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class PinVolServiceFilesTest {
  private static final String SYSTEM = "System\t48\t50\t2\t3\t1";

  @Mock
  private PreferencesService preferencesService;
  @Mock
  private SystemService systemService;
  @Mock
  private GameService gameService;
  @Mock
  private GameLifecycleService gameLifecycleService;
  @InjectMocks
  private PinVolService pinVolService;

  @TempDir
  Path dir;

  @BeforeEach
  void setUp() throws Exception {
    when(preferencesService.getPreferenceValue(PreferenceNames.PINVOL_FOLDER)).thenReturn(dir.toString());
    Files.writeString(dir.resolve("PinVolSettings.ini"), "# PinVol config\r\n\r\nmute = Windows+F8\r\nSSFdBLimit = 12\r\n");
    Files.writeString(dir.resolve("PinVolVol.ini"), "# PinVol volume levels\r\nGlobal = 73\r\nNight = 11\r\nDefault = 55\r\n");
  }

  @Test
  void readsAllFiles() throws Exception {
    tables("# comment", "", SYSTEM, "VP.Old\t80\t70", "broken", "VP.Twice\t1\t1\t0\t0\t0", "VP.Twice\t2\t2\t-3\t0\t0");

    PinVolPreferences preferences = pinVolService.getPinVolTablePreferences();

    assertThat(preferences.getDefaultVol()).isEqualTo(55);
    assertThat(preferences.getGlobal()).isEqualTo(73);
    assertThat(preferences.getNight()).isEqualTo(11);
    assertThat(preferences.getSsfDbLimit()).isEqualTo(12);
    assertThat(preferences.getTableEntries()).extracting(PinVolTableEntry::getName).containsExactly("System", "VP.Old", "VP.Twice");
    assertThat(preferences.getTableEntry("VP.Old").getSecondaryVolume()).isEqualTo(70);
    assertThat(preferences.getTableEntry("VP.Twice").getPrimaryVolume()).isEqualTo(2);
    assertThat(preferences.getTableEntry("VP.Twice").getSsfBassVolume()).isEqualTo(-3);
  }

  @Test
  void usesPinVolDefaultsWithoutTablesFile() throws Exception {
    assertThat(pinVolService.getPinVolTablePreferences().getSystemVolume().getPrimaryVolume()).isEqualTo(55);
    Files.delete(dir.resolve("PinVolVol.ini"));
    assertThat(pinVolService.getPinVolTablePreferences().getSystemVolume().getPrimaryVolume()).isEqualTo(66);

    pinVolService.save(update(game(1, "Taxi.vpx"), null));
    assertThat(tables()).containsExactly("VP.Taxi\t11\t12\t1\t2\t3");
  }

  @Test
  void detectsExternalChanges() throws Exception {
    tables(SYSTEM);
    assertThat(pinVolService.getPinVolTablePreferences().getTableEntries()).hasSize(1);
    tables(SYSTEM, "VP.Taxi\t1\t1\t0\t0\t0");
    assertThat(pinVolService.getPinVolTablePreferences().getTableEntries()).hasSize(2);
  }

  @Test
  void saveAndDeleteOnlyAffectTheExactTable() throws Exception {
    String other = "VP.Taxi (Williams 1988)\t66\t50\t0\t0\t0";
    tables(SYSTEM, other);
    Game taxi = game(1, "Taxi.vpx");

    pinVolService.delete(taxi);
    assertThat(tables()).containsExactly(SYSTEM, other);

    pinVolService.save(update(taxi, null));
    assertThat(tables()).containsExactly(SYSTEM, other, "VP.Taxi\t11\t12\t1\t2\t3");

    pinVolService.delete(taxi);
    assertThat(tables()).containsExactly(SYSTEM, other);
  }

  @Test
  void saveKeepsOtherEntriesAndLimitsOnlyNewGains() throws Exception {
    tables(SYSTEM, "VP.Loud\t80\t70\t20\t-20\t0");
    PinVolTableEntry system = new PinVolTableEntry();
    system.setPrimaryVolume(30);
    system.setSsfBassVolume(99);

    pinVolService.save(update(game(1, "Taxi.vpx"), system));

    assertThat(tables()).containsExactly("System\t30\t0\t12\t0\t0", "VP.Loud\t80\t70\t20\t-20\t0", "VP.Taxi\t11\t12\t1\t2\t3");
  }

  @Test
  void usesTheTableNameOfPinVol() {
    assertThat(PinVolPreferences.getKey("sub\\Taxi [VPW].vpx", true, false)).isEqualTo("VP.Taxi [VPW");
    assertThat(PinVolPreferences.getKey("Taxi [VPW] 1.0.vpx", true, false)).isEqualTo("VP.Taxi [VPW] 1.0");
    assertThat(PinVolPreferences.getKey("Taxi [A].fpt", false, true)).isEqualTo("FP.Taxi [A]");
  }

  @Test
  void addsTheVpxWindowTitleOnce() throws Exception {
    Path settings = dir.resolve("PinVolSettings.ini");
    String original = Files.readString(settings);

    pinVolService.addVpxProgram();
    String expected = original + "Program = displayName:\"VP.$1\",appType:\"VP\",windowPattern:\"" + PinVolService.VPX_WINDOW_PATTERN + "\"\r\n";
    assertThat(Files.readString(settings)).isEqualTo(expected);
    assertThat(pinVolService.getPinVolTablePreferences().getSsfDbLimit()).isEqualTo(12);

    pinVolService.addVpxProgram();
    assertThat(Files.readString(settings)).isEqualTo(expected);
  }

  @Test
  void addsTheVpxWindowTitleWithoutSettingsOrLineEnd() throws Exception {
    Path settings = dir.resolve("PinVolSettings.ini");
    Files.writeString(settings, "SSFdBLimit = 12");
    pinVolService.addVpxProgram();
    assertThat(Files.readAllLines(settings)).hasSize(2).first().isEqualTo("SSFdBLimit = 12");

    Files.delete(settings);
    pinVolService.addVpxProgram();
    assertThat(Files.readAllLines(settings)).hasSize(1);
  }

  @Test
  void keepsOwnVpxProgramAndTheFileOfARunningPinVol() throws Exception {
    Path settings = dir.resolve("PinVolSettings.ini");
    String own = "program = displayName:\"VPX\",windowPattern:\"^.* - Visual Pinball$\"\r\n";
    Files.writeString(settings, own);
    pinVolService.addVpxProgram();
    assertThat(Files.readString(settings)).isEqualTo(own);

    Files.writeString(settings, "SSFdBLimit = 12\r\n");
    when(systemService.isProcessRunning("PinVol")).thenReturn(true);
    pinVolService.addVpxProgram();
    assertThat(Files.readString(settings)).isEqualTo("SSFdBLimit = 12\r\n");
  }

  @Test
  void vpxWindowTitleMatchesTheTableEntry() {
    for (String fileName : List.of("Taxi (Williams 1988).vpx", "Taxi v1.2 [VPW].vpx", "Taxi*]].vpx", "Old.vpt")) {
      for (String suffix : List.of("", "*", " [READ ONLY]", " [READ ONLY]*")) {
        Matcher matcher = Pattern.compile(PinVolService.VPX_WINDOW_PATTERN).matcher(fileName + suffix + " - Visual Pinball");
        assertThat(matcher.find()).isTrue();
        assertThat("VP." + matcher.group(1)).isEqualTo(PinVolPreferences.getKey(fileName, true, false));
      }
    }
    assertThat("Visual Pinball Player").doesNotContainPattern(PinVolService.VPX_WINDOW_PATTERN);
    assertThat("Visual Pinball - [Taxi]").doesNotContainPattern(PinVolService.VPX_WINDOW_PATTERN);
  }

  @Test
  void ignoresGamesPinVolDoesNotDetect() throws Exception {
    tables(SYSTEM);
    Game game = game(1, "Table_191.pxp");
    when(game.isVpxGame()).thenReturn(false);

    pinVolService.save(update(game, null));

    assertThat(tables()).containsExactly(SYSTEM);
  }

  @Test
  void renameKeepsTheVolume() throws Exception {
    tables(SYSTEM, "VP.Old\t80\t70\t1\t2\t3");
    Game game = game(1, "Old.vpx");

    pinVolService.rename(game, "Old.vpx", "New.vpx", true);
    assertThat(tables()).containsExactly(SYSTEM, "VP.Old\t80\t70\t1\t2\t3", "VP.New\t80\t70\t1\t2\t3");

    pinVolService.rename(game, "Old.vpx", "Newer.vpx", false);
    assertThat(tables()).containsExactly(SYSTEM, "VP.New\t80\t70\t1\t2\t3", "VP.Newer\t80\t70\t1\t2\t3");
  }

  @Test
  void restoresFiles() throws Exception {
    tables(SYSTEM);
    pinVolService.restoreFiles("Default = 20\r\n", null, "VP.A\t1\t1\t0\t0\t0\r\n", null);

    assertThat(tables()).containsExactly("VP.A\t1\t1\t0\t0\t0");
    assertThat(pinVolService.getPinVolTablePreferences().getDefaultVol()).isEqualTo(20);
    assertThat(pinVolService.getPinVolTablePreferences().getSsfDbLimit()).isEqualTo(12);
  }

  @Test
  void failedReadDoesNotOverwriteTheFile() throws Exception {
    //a folder can not be read as file
    Files.createDirectory(dir.resolve("PinVolTables.ini"));

    assertThatThrownBy(() -> pinVolService.save(update(game(1, "Taxi.vpx"), null))).isInstanceOf(Exception.class);
    assertThat(dir.resolve("PinVolTables.ini")).isDirectory();
  }

  @Test
  void pinVolIsClosedBeforeTheFileIsRead() throws Exception {
    Files.createFile(dir.resolve("PinVol.exe"));
    tables(SYSTEM);
    when(systemService.isProcessRunning("PinVol")).thenReturn(true);
    when(systemService.closeProcess(anyString(), anyLong())).thenAnswer(i -> {
      //PinVol saves pending changes on exit
      tables("System\t99\t99\t0\t0\t0");
      return true;
    });

    Game taxi = game(1, "Taxi.vpx");
    pinVolService.save(update(taxi, null));
    assertThat(tables()).containsExactly("System\t99\t99\t0\t0\t0", "VP.Taxi\t11\t12\t1\t2\t3");

    //cancels the delayed restart, the test must not launch anything
    pinVolService.killPinVol();
  }

  private void tables(String... lines) throws Exception {
    Files.write(dir.resolve("PinVolTables.ini"), List.of(lines));
  }

  private List<String> tables() throws Exception {
    return Files.readAllLines(dir.resolve("PinVolTables.ini")).stream().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
  }

  private Game game(int id, String fileName) {
    Game game = mock(Game.class);
    when(game.getId()).thenReturn(id);
    when(game.getGameFileName()).thenReturn(fileName);
    when(game.isVpxGame()).thenReturn(true);
    when(gameService.getGame(id)).thenReturn(game);
    return game;
  }

  private PinVolUpdate update(Game game, PinVolTableEntry system) {
    PinVolTableEntry entry = new PinVolTableEntry();
    entry.setPrimaryVolume(11);
    entry.setSecondaryVolume(12);
    entry.setSsfBassVolume(1);
    entry.setSsfRearVolume(2);
    entry.setSsfFrontVolume(3);
    PinVolUpdate update = new PinVolUpdate();
    update.setTableVolume(entry);
    update.setSystemVolume(system);
    update.setGameIds(List.of(game.getId()));
    return update;
  }
}
