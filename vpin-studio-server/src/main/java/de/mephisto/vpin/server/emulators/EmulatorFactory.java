package de.mephisto.vpin.server.emulators;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.emulators.EmulatorTemplate;
import de.mephisto.vpin.restclient.emulators.EmulatorValidation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorScript;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.MediaAccessStrategy;
import de.mephisto.vpin.server.frontend.popper.pupgames.PUPGameImporter;
import de.mephisto.vpin.server.frontend.standalone.StandaloneEmulatorLayout;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.steam.SteamService;
import de.mephisto.vpin.server.system.SystemService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Service;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.regex.Matcher;

@Service
public class EmulatorFactory implements ApplicationContextAware, InitializingBean {
    private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private ApplicationContext applicationContext;

    @NonNull
    public EmulatorValidation create(@NonNull EmulatorType emulatorType) {
        EmulatorValidation validation = new EmulatorValidation();
        if (isStandalone()) {
            return createStandalone(emulatorType, toPath(findInstallationFolder(emulatorType)));
        }

        switch (emulatorType) {
            case ZenFX: {
                validateZenFX(emulatorType, validation);
                break;
            }
            case ZenFX2: {
                validateDefault(emulatorType, validation);
                break;
            }
            case ZenFX3: {
                validateZenFX3(emulatorType, validation);
                break;
            }
            case PinballM: {
                validateZenM(emulatorType, validation);
                break;
            }
            case Zaccaria: {
                validateZaccaria(emulatorType, validation);
                break;
            }
            case PinballArcade: {
                validateDefault(emulatorType, validation);
                break;
            }
            case VisualPinball9: {
                validateVPX9(emulatorType, validation);
                break;
            }
            case VisualPinball: {
                validateVPX(emulatorType, validation);
                break;
            }
            case FuturePinball: {
                validateFuturePinball(emulatorType, validation);
                break;
            }
            case MAME: {
                validateMAME(emulatorType, validation);
                break;
            }
            case OTHER: {
                validatePC(emulatorType, validation);
                break;
            }
        }
        return validation;
    }

    @NonNull
    public EmulatorValidation create(@NonNull EmulatorTemplate template) {
        EmulatorValidation validation = new EmulatorValidation();
        if (isStandalone()) {
            return createStandalone(template.getEmulatorType(), toPath(findSiblingFolder(VPX_109_FOLDER)));
        }
        switch (template) {
            case VPX_109: {
                validateVPX109(template.getEmulatorType(), validation);
                break;
            }
        }
        return validation;
    }

    /**
     * The emulator of a VPX installation next to an existing one, based on the preset of its version.
     *
     * @param version the minor version, e.g. "10.9"
     * @param exe     the executable of the new installation
     * @param source  the emulator of the existing installation, if there is one
     */
    @NonNull
    GameEmulator createVpxEmulator(@NonNull String version, @NonNull File exe, @Nullable GameEmulator source) {
        boolean vpx109 = EmulatorVersion.isVpx109CommandLine(version);
        GameEmulatorRepresentation preset = (vpx109 ? create(EmulatorTemplate.VPX_109) : create(EmulatorType.VisualPinball)).getGameEmulator();
        File installationFolder = exe.getParentFile();

        GameEmulator emulator = new GameEmulator();
        emulator.setId(-1);
        emulator.setType(EmulatorType.VisualPinball);
        emulator.setEnabled(true);
        emulator.setName("Visual Pinball X " + version);
        emulator.setDescription("Visual Pinball X " + version);
        emulator.setGameExt(preset.getGameExt());
        emulator.setInstallationDirectory(installationFolder.getAbsolutePath());
        emulator.setGamesDirectory(new File(installationFolder, "Tables").getAbsolutePath());
        emulator.setRomDirectory(preset.getRomDirectory());
        emulator.setKeepDisplays(preset.getKeepDisplays());
        emulator.setMediaDirectory(source != null && source.getMediaDirectory() != null ? source.getMediaDirectory() : preset.getMediaDirectory());
        emulator.setExeName(exe.getName());
        emulator.setExeParameters(toExeParameters(source != null ? source.getExeParameters() : null, vpx109));
        if (preset.getLaunchScript() != null) {
            emulator.setLaunchScript(createScript(true, setScriptExe(preset.getLaunchScript().getScript(), exe.getName())));
        }
        if (preset.getExitScript() != null) {
            emulator.setExitScript(preset.getExitScript());
        }
        return emulator;
    }

    /**
     * The preset starts the default executable, the installed build may have another one, e.g. VPinballX_GL64.exe.
     */
    @NonNull
    static String setScriptExe(@NonNull String script, @NonNull String exeName) {
        return script.replaceFirst("(?m)^SET VPXEXE=.*$", Matcher.quoteReplacement("SET VPXEXE=" + exeName));
    }

    /**
     * PinballX starts the executable itself: the parameters of the existing emulator, without the ones VPX 10.9 rejects.
     */
    @NonNull
    static String toExeParameters(@Nullable String parameters, boolean vpx109) {
        String result = parameters != null ? parameters : "";
        if (vpx109) {
            result = result.replaceAll("(?i)(^|\\s)[-/](Primary|Minimized|ExtMinimized|EnableTrueFullScreen|DisableTrueFullScreen)(?=\\s|$)", "");
        }
        result = result.trim();
        return result.isEmpty() ? "-play \"[TABLEPATH]\\[TABLEFILE]\"" : result;
    }

    private boolean isStandalone() {
        return FrontendType.Standalone.equals(getSystemService().getFrontendType());
    }

    /**
     * Standalone mode: no launch scripts or media folder, the Studio starts the tables itself. The tables of the folder
     * are listed without an import, so the user has to confirm the detected folder or to select another one.
     *
     * @param installationDirectory the installation folder of the new emulator, empty if it is not known yet
     */
    @NonNull
    public EmulatorValidation createStandalone(@NonNull EmulatorType emulatorType, @Nullable String installationDirectory) {
        EmulatorValidation validation = new EmulatorValidation();
        if (emulatorType != EmulatorType.VisualPinball && !OSUtil.isWindows()) {
            validation.setErrorTitle(ServerMessages.msg("emulator.setup.windows_only_title"));
            validation.setErrorText(ServerMessages.msg("emulator.setup.windows_only_text", emulatorType.folderName()));
            return validation;
        }

        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
        emu.setId(-1);
        emu.setType(emulatorType);
        emu.setEnabled(true);
        emu.setGameExt(StandaloneEmulatorLayout.getGameExtension(emulatorType));
        validation.setGameEmulator(emu);

        if (StringUtils.isBlank(installationDirectory)) {
            return validation;
        }

        File folder = new File(installationDirectory.trim());
        if (!folder.isAbsolute() || !folder.isDirectory()) {
            validation.setErrorTitle(ServerMessages.msg("emulator.setup.folder_not_found_title"));
            validation.setErrorText(ServerMessages.msg("emulator.setup.folder_not_found_text", folder.getPath()));
            return validation;
        }

        File tablesFolder = StandaloneEmulatorLayout.getDefaultTablesFolder(emulatorType, folder);
        emu.setInstallationDirectory(folder.getAbsolutePath());
        emu.setGamesDirectory(tablesFolder.getAbsolutePath());
        validation.setExecutableMissing(!StandaloneEmulatorLayout.isExecutableFound(emulatorType, folder, OSUtil.isWindows()));
        validation.setGameCount(emulatorType.isPupGameImportSupported()
                ? PUPGameImporter.read(emulatorType, -1).size()
                : StandaloneEmulatorLayout.findTableFiles(emulatorType, tablesFolder).size());
        return validation;
    }

    /**
     * @return the installation folder of an emulator found on this system, null if there is none. Visual Pinball X is not
     * searched: the installation found usually is the one of the default emulator.
     */
    @Nullable
    private File findInstallationFolder(@NonNull EmulatorType emulatorType) {
        if (!OSUtil.isWindows()) {
            return null;
        }
        return switch (emulatorType) {
            case VisualPinball9 -> getParent(getSystemService().resolveVptExe());
            case FuturePinball -> getFuturePinballFolder(getSystemService().resolveFpExe());
            case MAME -> {
                File folder = new File("C:\\MAME");
                yield folder.isDirectory() ? folder : null;
            }
            case ZenFX, ZenFX2, ZenFX3, PinballM, Zaccaria, PinballArcade -> getSteamService().getGameFolder(emulatorType);
            default -> null;
        };
    }

    /**
     * The tables may be associated with the loader in the "BAM" subfolder of the installation.
     */
    @Nullable
    static File getFuturePinballFolder(@Nullable File fpExe) {
        File folder = getParent(fpExe);
        return folder != null && folder.getName().equalsIgnoreCase("BAM") ? folder.getParentFile() : folder;
    }

    @Nullable
    private static File getParent(@Nullable File exe) {
        return exe != null && exe.isFile() ? exe.getAbsoluteFile().getParentFile() : null;
    }

    /**
     * @return the existing folder next to the default installation
     */
    @Nullable
    private File findSiblingFolder(@NonNull String folderName) {
        File defaultFolder = getSystemService().getStandaloneInstallationFolder();
        File folder = defaultFolder != null ? new File(defaultFolder.getAbsoluteFile().getParentFile(), folderName) : null;
        return folder != null && folder.isDirectory() ? folder : null;
    }

    @Nullable
    private static String toPath(@Nullable File folder) {
        return folder != null ? folder.getAbsolutePath() : null;
    }

    private void validateDefault(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
        emu.setType(emulatorType);
        emu.setEnabled(true);
        validation.setGameEmulator(emu);
    }

    private void validateVPX(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
        emu.setType(emulatorType);
        emu.setEnabled(true);
        emu.setGameExt("vpx");
        emu.setInstallationDirectory("C:\\vPinball\\VisualPinball");
        emu.setGamesDirectory("C:\\vPinball\\VisualPinball");

    File vpxExe = getSystemService().resolveVpx64Exe();
    if (vpxExe != null && vpxExe.exists()) {
      emu.setInstallationDirectory(vpxExe.getParentFile().getAbsolutePath());
      emu.setGamesDirectory(new File(vpxExe.getParentFile(), "Tables").getAbsolutePath());
    }

        emu.setLaunchScript(createScript(true, "@echo off\n" +
                "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 30 10 60 \"Visual Pinball Player\" 2\n" +
                "cd /d \"[DIREMU]\"\n" +
                "\n" +
                "rem Change the following to EnableTrueFullScreen to default FullScreen Exclusive!\n" +
                "SET FSMODE=DisableTrueFullScreen\n" +
                "\n" +
                "SET VPXEXE=vpinballx.exe\n" +
                "\n" +
                "if \"[RECMODE]\"==\"1\" (SET FSMODE=DisableTrueFullScreen )\n" +
                "if /I \"[CUSTOM1]\"==\"NOFSX\" (SET FSMODE=DisableTrueFullScreen )\n" +
                "if NOT \"[ALTEXE]\"==\"\" (SET VPXEXE=[ALTEXE] )\n" +
                "\n" +
                "START /min \"\" %VPXEXE% -%FSMODE% -primary -LessCPUthreads -minimized -play \"[GAMEFULLNAME]\"\n" +
                "\n" +
                "if %FSMODE%==DisableTrueFullScreen (START \"\" \"[STARTDIR]Launch\\PopperKeepFocus.exe\" \"Visual Pinball Player\" 10)\n"));
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"Visual Pinball\" 4 1\n"));

        VPinMameService vPinMameService = getMameService();
        File romsFolder = vPinMameService.getRomsFolder();
        if (romsFolder.exists()) {
            emu.setRomDirectory(romsFolder.getAbsolutePath());
        }

        setMediaDir(emulatorType, emu);
        validation.setGameEmulator(emu);
    }

    /**
     * VPX 10.9 installed next to 10.8 as described in https://www.nailbuster.com/wikipinup/doku.php?id=vpinball109:
     * own folder "VisualPinball109", BGFX 64-bit build, media folder shared with the existing VPX emulator,
     * no "Keep Displays" (10.9 draws the FULLDMD underlays itself) and none of the command line options
     * 10.9 rejects (-Primary, -Minimized, -(Disable|Enable)TrueFullScreen).
     * The title of the player window is the table file name with the suffix " - Visual Pinball" (since build 7468).
     * No ROM folder: 10.9 reads ROMs from the PinMAME plugin folder of each table, not from VPinMAME.
     */
    static final String VPX_109_LAUNCH_SCRIPT = "for %%F in (\"[GAMEFULLNAME]\") do SET \"VPXTITLE=%%~nxF - Visual Pinball\"\n" +
            "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 30 10 60 \"%VPXTITLE%\" 2\n" +
            "cd /d \"[DIREMU]\"\n" +
            "\n" +
            "SET VPXEXE=VPinballX_BGFX64.exe\n" +
            "\n" +
            "if \"[RECMODE]\"==\"1\" (SET FSMODE=DisableTrueFullScreen )\n" +
            "if /I \"[CUSTOM1]\"==\"NOFSX\" (SET FSMODE=DisableTrueFullScreen )\n" +
            "if NOT \"[ALTEXE]\"==\"\" (SET VPXEXE=[ALTEXE] )\n" +
            "\n" +
            "START /min \"\" %VPXEXE% -play \"[GAMEFULLNAME]\"\n" +
            "\n" +
            "rem Uncomment if Popper loses the focus:\n" +
            "rem START \"\" \"[STARTDIR]Launch\\PopperKeepFocus.exe\" \"%VPXTITLE%\" 10\n";

    static final String VPX_109_EXIT_SCRIPT = "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"Visual Pinball\" 4 1\n";

    static final String VPX_109_FOLDER = "VisualPinball109";

    private void validateVPX109(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
        emu.setType(emulatorType);
        emu.setEnabled(true);
        emu.setGameExt("vpx");
        emu.setDescription("Visual Pinball X 10.9");

        File installFolder = new File("C:\\vPinball", VPX_109_FOLDER);
        File vpxExe = getSystemService().resolveVpx64Exe();
        if (vpxExe != null && vpxExe.exists() && vpxExe.getParentFile().getParentFile() != null) {
            // next to the existing installation, e.g. C:\vPinball\VisualPinball -> C:\vPinball\VisualPinball109
            installFolder = new File(vpxExe.getParentFile().getParentFile(), VPX_109_FOLDER);
        }
        emu.setInstallationDirectory(installFolder.getAbsolutePath());
        emu.setGamesDirectory(new File(installFolder, "Tables").getAbsolutePath());
        emu.setKeepDisplays("");

        emu.setLaunchScript(createScript(true, VPX_109_LAUNCH_SCRIPT));
        emu.setExitScript(createScript(false, VPX_109_EXIT_SCRIPT));

        // the same media folder as the existing VPX emulator
        setMediaDir(emulatorType, emu);
        validation.setGameEmulator(emu);
    }

    private void validateVPX9(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
        emu.setType(emulatorType);
        emu.setEnabled(true);
        emu.setGameExt("vpt");
        emu.setDescription("Visual Pinball 9");
        emu.setInstallationDirectory("C:\\vPinball\\VisualPinball");
        emu.setGamesDirectory("C:\\vPinball\\VisualPinball");

    File vptExe = getSystemService().resolveVptExe();
    if (vptExe != null && vptExe.exists()) {
      emu.setInstallationDirectory(vptExe.getParentFile().getAbsolutePath());
      emu.setGamesDirectory(new File(vptExe.getParentFile(), "Tables").getAbsolutePath());
    }

        emu.setLaunchScript(createScript(true, "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 10 10 60\n" +
                "cd /d \"[DIREMU]\"\n" +
                "if \"[ALTEXE]\" == \"\" (\n" +
                "      START /min \"\" vpinball995.exe \"[DIREMU]\" -play \"[GAMEFULLNAME]\"\n" +
                ") else  (\n" +
                "      START /min \"\" [ALTEXE].exe \"[DIREMU]\" -play \"[GAMEFULLNAME]\"\n" +
                ")"));
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"Visual Pinball\" 10 1"));

        VPinMameService vPinMameService = getMameService();
        File romsFolder = vPinMameService.getRomsFolder();
        if (romsFolder.exists()) {
            emu.setRomDirectory(romsFolder.getAbsolutePath());
        }

        setMediaDir(emulatorType, emu);
        validation.setGameEmulator(emu);
    }

    private void validateMAME(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
        emu.setType(emulatorType);
        emu.setEnabled(true);
        emu.setGameExt("zip");
        emu.setDescription("MAME Emulator");
        emu.setInstallationDirectory("C:\\MAME");
        emu.setGamesDirectory("C:\\MAME\\roms");
        emu.setLaunchScript(createScript(true, "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 2 2 10 \"Multiple Arcade Machine Emulator\"\n" +
                "\n" +
                "C:\n" +
                "\n" +
                "cd \"C:\\MAME\"\n" +
                "\n" +
                "START \"\" \"mame.exe\" \"[GAMEFULLNAME]\"\n"));
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" PROC \"mame\" 3 1\n"));

        setMediaDir(emulatorType, emu);
        validation.setGameEmulator(emu);
    }

    private void validateFuturePinball(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
        emu.setType(emulatorType);
        emu.setGameExt("fpt");
        emu.setEnabled(true);
        emu.setInstallationDirectory("C:\\vPinball\\FuturePinball");
        emu.setGamesDirectory("C:\\vPinball\\FuturePinall");

    File fpExe = getSystemService().resolveFpExe();
    if (fpExe != null && fpExe.exists()) {
      emu.setInstallationDirectory(fpExe.getParentFile().getAbsolutePath());
      emu.setGamesDirectory(new File(fpExe.getParentFile(), "Tables").getAbsolutePath());
    }

        String dmdDeviceIni = "C:\\vPinball\\VisualPinball\\VPinMAME\\DmdDevice.ini";
        String mamePath = "C:\\vPinball\\VisualPinball\\VPinMAME";

        VPinMameService vPinMameService = getMameService();
        File dmdDeviceIniFile = vPinMameService.getDmdDeviceIni();
        if (dmdDeviceIniFile.exists()) {
            dmdDeviceIni = dmdDeviceIniFile.getAbsolutePath();
            mamePath = dmdDeviceIniFile.getParentFile().getAbsolutePath();
        }


        emu.setLaunchScript(createScript(true, "Rem :Enable FP Backglass and Arcade Mode\n" +
                "\n" +
                "REG ADD \"HKCU\\Software\\Future Pinball\\GamePlayer\" /v \"ArcadeMode\" /t REG_DWORD /d 1 /f\n" +
                "REG ADD \"HKCU\\Software\\Future Pinball\\GamePlayer\" /v \"SecondMonitorEnable\" /t REG_DWORD /d 1 /f\n" +
                "\n" +
                "Rem :Disable FP Backglass and Arcade Mode if \"Custom Launch Param\" = PinEvent\n" +
                "\n" +
                "if \"[custom1]\"==\"PinEvent\" (REG ADD \"HKCU\\Software\\Future Pinball\\GamePlayer\" /v \"ArcadeMode\" /t REG_DWORD /d 0 /f)\n" +
                "if \"[custom1]\"==\"PinEvent\" (REG ADD \"HKCU\\Software\\Future Pinball\\GamePlayer\" /v \"SecondMonitorEnable\" /t REG_DWORD /d 0 /f)\n" +
                "\n" +
                "Rem :If you use DOFLinx, Remove>rem<from the next 2 Lines) and Add **PinEvent** to **Custom Launch Param** in Game Manager\n" +
                "rem if \"[custom1]\"==\"PinEvent\" (cd /d \"C:\\directoutput\")\n" +
                "rem if \"[custom1]\"==\"PinEvent\" (DOFLinxMsg \"PROCESSES=\")\n" +
                "\n" +
                "Rem :Run DMDExt only if \"Custom Var #2\" DOES NOT = NO_DMDExt\n" +
                "\n" +
                "if NOT \"[custom2]\"==\"NO_DMDExt\" (c:)\n" +
                "if NOT \"[custom2]\"==\"NO_DMDExt\" (cd \"" + mamePath + "\")\n" +
                "if NOT \"[custom2]\"==\"NO_DMDExt\" (start /min \"\" \"dmdext.exe\" mirror --source=futurepinball -q --virtual-stay-on-top --fps 60 -g \"[GAMENAME]\" --use-ini=\"" + dmdDeviceIni + "\")\n" +
                "if NOT \"[custom2]\"==\"NO_DMDExt\" (timeout /t 1)\n" +
                "\n" +
                "Rem :Launch Future Pinball\n" +
                "\n" +
                "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 10 5 60 \"BSP Software*\"\n" +
                "START \"\" \"[DIREMU]\\BAM\\FPLoader.exe\" /open \"[GAMEFULLNAME]\" /play /exit /arcaderender /STAYINRAM\n"));
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"Future Pinball\" 2 1\n" +
                "\n" +
                "REG ADD \"HKCU\\Software\\Future Pinball\\GamePlayer\" /v \"ArcadeMode\" /t REG_DWORD /d 1 /f\n" +
                "REG ADD \"HKCU\\Software\\Future Pinball\\GamePlayer\" /v \"SecondMonitorEnable\" /t REG_DWORD /d 1 /f\n" +
                "taskkill /f /im \"dmdext.exe\"\n" +
                "\n" +
                "Rem :If you use DOFLinx, Remove>rem<from the next 3 Lines (Have the PROCESSES= Match the one in your DOFLinx.INI But leave \"\n" +
                "\n" +
                "rem timeout /t 1\n" +
                "rem cd /d \"C:\\directoutput\"\n" +
                "rem DOFLinxMsg \"PROCESSES=\"\n"));

        setMediaDir(emulatorType, emu);
        validation.setGameEmulator(emu);
    }

    private void validatePC(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();
        emu.setType(emulatorType);
        emu.setEnabled(true);
        emu.setGameExt("lnk");
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"[CUSTOM1]\" 4 1"));
        emu.setLaunchScript(createScript(true, "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 5 1 5 \"timeout\"\n" +
                "cd /d \"[DIRGAME]\"\n" +
                "start \"\" \"[GAMEFULLNAME]\""));

        setMediaDir(emulatorType, emu);
        validation.setGameEmulator(emu);
    }


    private void validateZenFX(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = setupSteamEmulator(emulatorType, validation);
        if (emu == null) {
            return;
        }

        emu.setGameExt("pxp");
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"PinballFX\" 4 1"));
        emu.setLaunchScript(createScript(true, "SET ALTPARAM=\n" +
                "if \"[ALTMODE]\"==\"Classic\"  (SET ALTPARAM=Classic)\n" +
                "if \"[ALTMODE]\"==\"Hotseat2\" (SET ALTPARAM=Hotseat_2 )\n" +
                "if \"[ALTMODE]\"==\"Hotseat3\" (SET ALTPARAM=Hotseat_3 )\n" +
                "if \"[ALTMODE]\"==\"Hotseat4\" (SET ALTPARAM=Hotseat_4 )\n" +
                "if \"[ALTMODE]\"==\"Pro\" (SET ALTPARAM=Pro )\n" +
                "if \"[ALTMODE]\"==\"Practice\" (SET ALTPARAM=Practice )\n" +
                "\n" +
                "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 5 5 20 \"PinballFX\"\n" +
                "cd /d \"[DIREMU]\"\n" +
                "START \"\" \"steam.exe\" -applaunch 2328760 -Table [?ROM?] -GameMode %ALTPARAM%"));

        validation.setGameEmulator(emu);
    }

    private void validateZenFX3(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = setupSteamEmulator(emulatorType, validation);
        if (emu == null) {
            return;
        }

        emu.setGameExt("pxp");
        emu.setGamesDirectory(new File(getSteamService().getGameFolder(emulatorType), "data\\steam").getAbsolutePath());
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"Pinball FX3\" 4 1\n"));
        emu.setLaunchScript(createScript(true, "@echo off\n" +
                "\n" +
                "rem remove next two rem to use or setup DMDEXT for FX3\n" +
                "rem cd /d \"%PopperInstDir%\\VisualPinball\\VPinMAME\"\n" +
                "rem start /min \"\" \"dmdext.exe\" mirror --source=pinballfx3 -q -d auto --virtual-hide-grip --virtual-position=x y w -o PinUP\\[GAMENAME]\n" +
                "\n" +
                "rem remove the next two rem lines to setup PUpDMD for FX3\n" +
                "rem cd /d \"%PopperInstDir%\\VisualPinball\\VPinMAME\"\n" +
                "rem start /min \"\" \"PUPDMDControl.exe\" FX3 PINUP\\[GAMENAME]\n" +
                "\n" +
                "REM SET ALTPARAM=-class\n" +
                "REM if \"[ALTMODE]\"==\"arcade\"  (SET ALTPARAM=)\n" +
                "REM If you prefer arcade Change the 1st 2 lines below to look like ones above\n" +
                "REM Default is classic and arcade\n" +
                "\n" +
                "SET ALTPARAM=\n" +
                "if \"[ALTMODE]\"==\"classic\"  (SET ALTPARAM=-class )\n" +
                "if \"[ALTMODE]\"==\"hotseat2\" (SET ALTPARAM=-hotseat_2 )\n" +
                "if \"[ALTMODE]\"==\"hotseat3\" (SET ALTPARAM=-hotseat_3 )\n" +
                "if \"[ALTMODE]\"==\"hotseat4\" (SET ALTPARAM=-hotseat_4 )\n" +
                "\n" +
                "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 5 5 20 \"Pinball FX3\"\n" +
                "\n" +
                "START \"\" \"[DIREMU]\\steam.exe\" -applaunch 442120 %ALTPARAM% -table_[GAMENAME]"));

        validation.setGameEmulator(emu);
    }


    private void validateZenM(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = setupSteamEmulator(emulatorType, validation);
        if (emu == null) {
            return;
        }

        emu.setGameExt("pxp");
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"PinballM\" 4 1"));
        emu.setLaunchScript(createScript(true, "SET ALTPARAM=\n" +
                "if \"[ALTMODE]\"==\"Classic\"  (SET ALTPARAM=Classic)\n" +
                "if \"[ALTMODE]\"==\"Hotseat2\" (SET ALTPARAM=Hotseat_2 )\n" +
                "if \"[ALTMODE]\"==\"Hotseat3\" (SET ALTPARAM=Hotseat_3 )\n" +
                "if \"[ALTMODE]\"==\"Hotseat4\" (SET ALTPARAM=Hotseat_4 )\n" +
                "if \"[ALTMODE]\"==\"Pro\" (SET ALTPARAM=Pro )\n" +
                "if \"[ALTMODE]\"==\"Practice\" (SET ALTPARAM=Practice )\n" +
                "\n" +
                "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 5 5 20 \"PinballM\"\n" +
                "cd /d \"[DIREMU]\"\n" +
                "START \"\" \"steam.exe\" -applaunch 2337640 -Table [?ROM?] -GameMode %ALTPARAM%"));

        validation.setGameEmulator(emu);
    }


    private void validateZaccaria(EmulatorType emulatorType, EmulatorValidation validation) {
        GameEmulatorRepresentation emu = setupSteamEmulator(emulatorType, validation);
        if (emu == null) {
            return;
        }

        emu.setDescription("Zaccaria Pinball");
        emu.setGameExt("");

        emu.setKeepDisplays("0,1,9,10");
        emu.setExitScript(createScript(false, "\"[STARTDIR]LAUNCH\\PUPCLOSER.EXE\" WINTIT \"Zaccaria_Pinball\" 10 5 2"));
        emu.setLaunchScript(createScript(true, "START \"\" \"[STARTDIR]Launch\\VPXSTARTER.exe\" 5 5 5 \"Zaccaria Pinball\"\n" +
                "SET ALTPARAM=_player 1\n" +
                "if \"[ALTMODE]\"==\"zplayers2\" (SET ALTPARAM=_player 2 )\n" +
                "if \"[ALTMODE]\"==\"zplayers3\" (SET ALTPARAM=_player 3 )\n" +
                "if \"[ALTMODE]\"==\"zplayers4\" (SET ALTPARAM=_player 4 )\n" +
                "START \"\" \"[DIREMU]\\steam.exe\" -applaunch 444930 -rotate right -skipmenu \"[GAMENAME]\" -skipmenu%ALTPARAM% -skipmenu_gamemode classic_simulation\n"));

        validation.setGameEmulator(emu);
    }

    @Nullable
    private GameEmulatorRepresentation setupSteamEmulator(EmulatorType emulatorType, EmulatorValidation validation) {
        File gameFolder = getSteamService().getGameFolder(emulatorType);
        if (gameFolder == null) {
            validation.setErrorTitle(ServerMessages.msg("emulator.setup.no_install_dir_title"));
            validation.setErrorText(ServerMessages.msg("emulator.setup.no_install_dir_text"));
            return null;
        }

        List<TableDetails> read = PUPGameImporter.read(emulatorType, -1);
        if (read.isEmpty()) {
            validation.setErrorTitle(ServerMessages.msg("emulator.setup.import_failed_title"));
            validation.setErrorText(ServerMessages.msg("emulator.setup.import_failed_text"));
            return null;
        }

        validation.setGameCount(read.size());

        GameEmulatorRepresentation emu = new GameEmulatorRepresentation();

        setMediaDir(emulatorType, emu);

        emu.setType(emulatorType);
        emu.setEnabled(true);
        emu.setInstallationDirectory(getSteamService().getSteamFolder().getAbsolutePath());
        emu.setExeName("");
        emu.setSafeName(emulatorType.folderName());
        emu.setDescription(emulatorType.folderName());
        emu.setGamesDirectory("");
        return emu;
    }

    private void setMediaDir(EmulatorType emulatorType, GameEmulatorRepresentation emu) {
        MediaAccessStrategy mediaStrategy = getFrontendService().getFrontendConnector().getMediaAccessStrategy();
        File folder = mediaStrategy.getEmulatorMediaFolder(emulatorType);
        if (folder != null) {
            emu.setMediaDirectory(folder.getAbsolutePath());
        }
    }

    private GameEmulatorScript createScript(boolean startScript, String script) {
        GameEmulatorScript s = new GameEmulatorScript();
        s.setScript(script);
        return s;
    }

    private SteamService getSteamService() {
        return applicationContext.getBean(SteamService.class);
    }

    private FrontendService getFrontendService() {
        return applicationContext.getBean(FrontendService.class);
    }

    private VPinMameService getMameService() {
        return applicationContext.getBean(VPinMameService.class);
    }

    private SystemService getSystemService() {
        return applicationContext.getBean(SystemService.class);
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.applicationContext = applicationContext;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        LOG.info("{} initialization finished.", this.getClass().getSimpleName());
    }
}
