package de.mephisto.vpin.server.puppack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CustomPos loops, which the PUP plugin of VPX 10.9 refuses to position (PUPScreen::AddChild).
 */
public class ScreensPubCustomPosTest {

  private static final String HEADER = "ScreenNum,ScreenDes,PlayList,PlayFile,Loopit,Active,Priority,CustomPos\n";

  @TempDir
  File folder;

  private ScreensPub screens(String lines) throws IOException {
    File file = new File(folder, "screens.pup");
    Files.writeString(file.toPath(), HEADER + lines);
    return new ScreensPub(file);
  }

  @Test
  void loopIsFound() throws IOException {
    ScreensPub screens = screens("""
        2,"Backglass","","",0,ForceBack,0,"5,0,0,100,100"
        5,"FullDMD","","",0,ForceBack,0,"2,0,0,100,100"
        11,"Overlay","","",0,ForceBack,0,"5,10,10,80,80"
        """);
    assertThat(screens.findCustomPosLoop()).containsExactly(2, 5, 2);
  }

  @Test
  void chainsSelfPositionsAndOverlaysAreNoLoop() throws IOException {
    ScreensPub screens = screens("""
        5,"FullDMD","","",0,ForceBack,0,"2,0,0,100,100"
        11,"Child","","",0,ForceBack,0,"5,10,10,80,80"
        12,"Self","","",0,ForceBack,0,"12,0,0,50,50"
        13,"Overlay","","",0,ForceBack,0,"99,0,0,50,50"
        14,"None","","",0,ForceBack,0,
        """);
    assertThat(screens.findCustomPosLoop()).isEmpty();
  }

  @Test
  void laterLineReplacesTheScreen() throws IOException {
    ScreensPub screens = screens("""
        2,"Backglass","","",0,ForceBack,0,"5,0,0,100,100"
        5,"FullDMD","","",0,ForceBack,0,"2,0,0,100,100"
        2,"Backglass","","",0,ForceBack,0,
        """);
    assertThat(screens.findCustomPosLoop()).isEqualTo(List.of());
  }
}
