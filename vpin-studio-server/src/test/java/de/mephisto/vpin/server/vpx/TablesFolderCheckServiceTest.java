package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.TablesFolderCheck;
import de.mephisto.vpin.restclient.vpx.TablesFolderCheck.Type;
import de.mephisto.vpin.server.games.Game;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class TablesFolderCheckServiceTest {

  @TempDir
  File root;

  private final TablesFolderCheckService service = new TablesFolderCheckService();

  private void file(String... names) throws IOException {
    for (String name : names) {
      File file = new File(root, name);
      file.getParentFile().mkdirs();
      Files.write(file.toPath(), name.endsWith(".vpx") ? new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, 1} : new byte[]{1, 2});
    }
  }

  private List<String> find(TablesFolderCheck check, Type type) {
    return check.getEntries().stream().filter(e -> e.getType() == type)
        .map(e -> String.join("|", e.getPaths()).replace('\\', '/')).toList();
  }

  @Test
  void cleanFolders_haveNoFindings() throws IOException {
    file("AFM/AFM v1.2.vpx", "AFM/AFM v1.2.directb2s", "AFM/AFM v1.2 (1).directb2s", "AFM/AFM.info", "AFM/afm v1.2.ini", "AFM/AFM v1.2-vr.ini",
        "AFM/shared.vbs", "AFM/pinmame/roms/afm.zip", "AFM/medias/(Wheel) AFM.png", "AFM/medias/(Wheel) AFM02.png", "AFM/medias/(Audio).mp3",
        "AFM/notes/readme.txt", "Music/track.mp3", "TZ.UltraDMD/a.png", "afm_113b/a.txt", ".git/config",
        "Williams/MM/MM.vpx", "Loose.vpx", "Loose.directb2s", "controller.vbs", "VPinballX.ini",
        "B2STools/a.txt", "Plugins64/a.dll", "pupBackups/a.zip", "Christmas.Flex/a.png", "logs/a.log", "darkchaos_glf.ini",
        "Blank/Table .vpx", "Blank/medias/(Other) Table .png");
    Game game = mock(Game.class);
    when(game.getRom()).thenReturn("afm_113b");
    when(game.getScripts()).thenReturn(new String[]{"shared.vbs"});
    TablesFolderCheck check = service.check(root, List.of(game));
    assertThat(check.getTables()).isEqualTo(4);
    assertThat(check.getEntries()).isEmpty();
  }

  @Test
  void damagedAndDuplicateTables() throws IOException {
    file("A/Table.vpx", "B/table.vpx");
    Files.write(new File(root, "A/Empty.vpx").toPath(), new byte[0]);
    Files.writeString(new File(root, "B/Page.vpx").toPath(), "<html>");
    TablesFolderCheck check = service.check(root, List.of());
    assertThat(find(check, Type.DAMAGED_TABLE)).containsExactly("A/Empty.vpx", "B/Page.vpx");
    assertThat(find(check, Type.DUPLICATE_TABLE)).containsExactly("A/Table.vpx|B/table.vpx");
    assertThat(check.getEntries()).hasSize(3);
  }

  @Test
  void foldersWithoutATable() throws IOException {
    file("AFM/AFM.vpx", "Old/medias/(Wheel) Old.png", "Old/nested/deep/Old.directb2s", "Williams/TZ/TZ.vpx", "Williams/Left/a.txt");
    new File(root, "Nothing/inner").mkdirs();
    TablesFolderCheck check = service.check(root, List.of());
    assertThat(find(check, Type.FOLDER_WITHOUT_TABLE)).containsExactly("Old", "Williams/Left");
    assertThat(find(check, Type.EMPTY_FOLDER)).containsExactly("Nothing");
    assertThat(check.getEntries()).hasSize(3);
    assertThat(check.getEntries().getFirst().getFiles()).isEqualTo(2);
    assertThat(check.getEntries().getFirst().getSize()).isEqualTo(4);
  }

  @Test
  void strayFiles() throws IOException {
    file("AFM/AFM v2.vpx", "AFM/AFM v1.directb2s", "AFM/Other.directb2s", "AFM/Other.vbs", "AFM/medias/(Wheel) Other.png", "AFM/medias/notes.txt",
        "Loose.vpx", "Gone.directb2s");
    TablesFolderCheck check = service.check(root, List.of());
    // "AFM v1" starts with the name of the folder
    assertThat(find(check, Type.STRAY_FILE)).containsExactly("AFM/medias/(Wheel) Other.png", "AFM/Other.directb2s", "AFM/Other.vbs", "Gone.directb2s");
    assertThat(check.getEntries()).hasSize(4);
  }
}
