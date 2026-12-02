package de.mephisto.vpin.ui.util;

import de.mephisto.vpin.restclient.util.OSUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class WindowsFileAssociationsTest {

  @Test
  void scriptHostsExecuteTheFile() {
    assertFalse(WindowsFileAssociations.isProgramCommand("\"%SystemRoot%\\System32\\WScript.exe\" \"%1\" %*"));
    assertFalse(WindowsFileAssociations.isProgramCommand("C:\\WINDOWS\\System32\\CScript.exe \"%1\" %*"));
    assertFalse(WindowsFileAssociations.isProgramCommand("\"%1\" %*"));
    assertFalse(WindowsFileAssociations.isProgramCommand("C:\\WINDOWS\\system32\\OpenWith.exe \"%1\""));
    assertFalse(WindowsFileAssociations.isProgramCommand(null));
    assertFalse(WindowsFileAssociations.isProgramCommand(""));
  }

  @Test
  void editorsShowTheFile() {
    assertTrue(WindowsFileAssociations.isProgramCommand("\"C:\\Users\\me\\AppData\\Local\\Programs\\Microsoft VS Code\\Code.exe\" \"%1\""));
    assertTrue(WindowsFileAssociations.isProgramCommand("C:\\Program Files\\Notepad++\\notepad++.exe \"%1\""));
    assertTrue(WindowsFileAssociations.isProgramCommand("C:\\WINDOWS\\System32\\Notepad.exe %1"));
  }

  @Test
  void executableOfCommandLine() {
    assertEquals("C:\\Program Files\\Notepad++\\notepad++.exe", WindowsFileAssociations.getExecutable("C:\\Program Files\\Notepad++\\notepad++.exe \"%1\""));
    assertEquals("C:\\a b\\c.exe", WindowsFileAssociations.getExecutable("\"C:\\a b\\c.exe\" \"%1\""));
  }

  @Test
  void resolvesAssociationOnWindows() {
    assumeTrue(OSUtil.isWindows());
    // .txt is always associated with a program, .exe always executes itself
    assertTrue(WindowsFileAssociations.isOpenedByProgram("txt"));
    assertFalse(WindowsFileAssociations.isOpenedByProgram(".exe"));
    // the result for .vbs depends on the machine, it must just resolve
    WindowsFileAssociations.isOpenedByProgram("vbs");
  }
}
