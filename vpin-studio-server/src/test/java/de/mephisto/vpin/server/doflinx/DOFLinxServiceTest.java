package de.mephisto.vpin.server.doflinx;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.doflinx.DOFLinxSettings;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class DOFLinxServiceTest {

  @Mock
  private PreferencesService preferencesService;

  @InjectMocks
  private DOFLinxService service;

  @TempDir
  private Path folder;

  @Test
  void onlyDOFLinxItselfIsDetected() {
    assertTrue(DOFLinxService.isDOFLinxExe("C:\\vPinball\\DOFLinx\\DOFLinx.exe"));
    assertFalse(DOFLinxService.isDOFLinxExe("C:\\vPinball\\DOFLinx\\DOFLinxConfig.exe"));
    assertFalse(DOFLinxService.isDOFLinxExe("C:\\vPinball\\DOFLinx\\DOFLinxMsg.exe"));
  }

  @Test
  void findsIniInRootAndConfigFolder() throws Exception {
    DOFLinxSettings settings = new DOFLinxSettings();
    settings.setInstallationFolder(folder.toString());
    when(preferencesService.getJsonPreference(PreferenceNames.DOFLINX_SETTINGS, DOFLinxSettings.class)).thenReturn(settings);
    service.preferenceChanged(PreferenceNames.DOFLINX_SETTINGS, null, null);

    File rootIni = folder.resolve("DOFLinx.INI").toFile();
    assertEquals(rootIni, service.getDOFLinxINI());

    Path configIni = Files.createDirectories(folder.resolve("config")).resolve("DOFLinx.INI");
    Files.createFile(configIni);
    assertEquals(configIni.toFile(), service.getDOFLinxINI());

    Files.createFile(rootIni.toPath());
    assertEquals(rootIni, service.getDOFLinxINI());
  }
}
