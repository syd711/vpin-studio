package de.mephisto.vpin.server.games;

import de.mephisto.vpin.connectors.vps.model.VpsAuthoredUrls;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.connectors.vps.model.VpsUrl;
import de.mephisto.vpin.restclient.preferences.VRSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.altcolor.AltColor;
import de.mephisto.vpin.restclient.altcolor.AltColorTypes;
import de.mephisto.vpin.restclient.altsound.AltSound;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.directb2s.TableBackglassPlugin;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.FrontendType;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.games.GameScoreValidation;
import de.mephisto.vpin.restclient.games.ValidationStateFactory;
import de.mephisto.vpin.restclient.highscores.HighscoreFiles;
import de.mephisto.vpin.restclient.highscores.HighscoreType;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.util.MimeTypeUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.restclient.validation.*;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSet;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.server.vpmu.VpmuScriptService;
import de.mephisto.vpin.server.vpx.NixieLayoutService;
import de.mephisto.vpin.server.vpx.VideoDisplays;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.doflinx.DOFLinxService;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.highscores.HighscoreResolver;
import de.mephisto.vpin.server.highscores.HighscoreService;
import de.mephisto.vpin.server.highscores.parsing.vpreg.VPRegService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpinmame.RomSetService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.puppack.PupDmdService;
import de.mephisto.vpin.server.vpx.NixieUploadCheck;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.system.SystemService;
import de.mephisto.vpin.server.vps.VpsService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VPXService;
import de.mephisto.vpin.server.vpx.VpxPluginFolders;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static de.mephisto.vpin.restclient.validation.GameValidationCode.*;
import static de.mephisto.vpin.server.VPinStudioServer.Features;

/**
 * See ValidationTexts
 */
@Service
public class GameValidationService implements InitializingBean, PreferenceChangedListener {
    private final static Logger LOG = LoggerFactory.getLogger(GameValidationService.class);

    private Frontend frontend;

    @Autowired
    private PreferencesService preferencesService;

    @Autowired
    private AltSoundService altSoundService;

    @Autowired
    private AltColorService altColorService;

    @Autowired
    private PupPacksService pupPacksService;

    @Autowired
    private PupDmdService pupDmdService;

    @Autowired
    private VPinMameService vPinMameService;

    @Autowired
    private FrontendService frontendService;

    @Autowired
    private SystemService systemService;

    @Autowired
    private HighscoreService highscoreService;

    @Autowired
    private HighscoreResolver highscoreResolver;

    @Autowired
    private VPinMameRomAliasService VPinMameRomAliasService;

    @Autowired
    private GameDetailsRepositoryService gameDetailsRepositoryService;

    @Autowired
    private VpsService vpsService;

    @Autowired
    private VPRegService vpRegService;

    @Autowired
    private VPXService vpxService;

    @Autowired
    private MusicService musicService;

    @Autowired
    private FolderLookupService folderLookupService;

    @Autowired
    private DOFLinxService dofLinxService;

    @Autowired
    private VpxSettingsService vpxSettingsService;

    @Autowired
    private LegacyAssetsService legacyAssetsService;

    @Autowired
    private VpmuScriptService vpmuScriptService;

    @Autowired
    private NixieLayoutService nixieLayoutService;

    /**
     * The media that is validated in Standalone mode, only the built-in frontend of VPX 10.9 shows it. The other
     * screens are ignored there, see StandaloneConnector#getFrontend.
     */
    private static final List<Integer> STANDALONE_MEDIA_CODES = List.of(CODE_NO_PLAYFIELD, CODE_NO_BACKGLASS, CODE_NO_WHEEL_IMAGE);

    /**
     * Scripts that are not reported as missing, all lower case: "osb.vbs" has the personal settings of the Orbital
     * Scoreboard. Tables only load it if the scoreboard is enabled in their script, but the scanner finds the include anyway.
     */
    private static final List<String> OPTIONAL_SCRIPTS = List.of("osb.vbs");

    private ValidationSettings validationSettings;
    private IgnoredValidationSettings ignoredValidationSettings;
    private boolean vrSupportEnabled;

    public List<ValidationState> validate(@NonNull Game game, boolean findFirst) {
        List<ValidationState> result = new ArrayList<>();
        boolean isVPX = game.isVpxGame();
        boolean isFP = game.isFpGame();
        boolean fptOrVpx = isVPX || isFP;

        if (fptOrVpx && isValidationEnabled(game, CODE_VPX_NOT_EXISTS)) {
            if (!game.getGameFile().exists()) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_VPX_NOT_EXISTS));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, GameValidationCode.CODE_NO_ROM)) {
            if (StringUtils.isEmpty(game.getRom())) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_ROM));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, CODE_ROM_INVALID)) {
            RomSetService.RomCheck romCheck = !StringUtils.isEmpty(game.getRom()) ? vPinMameService.checkRomFiles(game) : null;
            if (romCheck != null) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_ROM_INVALID, getRomOptions(romCheck)));
                if (findFirst) {
                    return result;
                }
            }
            else if (!StringUtils.isEmpty(game.getRom()) && !vPinMameService.isValidRom(game)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_ROM_INVALID));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, GameValidationCode.CODE_ROM_NOT_EXISTS)) {
            if (game.isRomRequired() && !vPinMameService.isRomExists(game)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_ROM_NOT_EXISTS));
                if (findFirst) {
                    return result;
                }
            }
        }

        //a disabled VR room is the correct setup for cabinets without VR support
        if (isVPX && vrSupportEnabled && isValidationEnabled(game, CODE_VR_DISABLED)) {
            if (game.isVrRoomSupport() && !game.isVrRoomEnabled()) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_VR_DISABLED));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, GameValidationCode.CODE_NO_DIRECTB2S_OR_PUPPACK)) {
            if (game.getDirectB2SPath() == null && !pupPacksService.isScanActive() && !pupPacksService.hasPupPack(game)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_DIRECTB2S_OR_PUPPACK));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, GameValidationCode.CODE_BACKGLASS_AND_BACKGLASSES_DISABLED)) {
            if (game.getDirectB2SPath() != null && !isB2SPluginUsed(game) && vpxService.isForceDisableB2S(game.getEmulator())) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_BACKGLASS_AND_BACKGLASSES_DISABLED));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, GameValidationCode.CODE_NO_DMDFOLDER)) {
            File dmdProjectFolder = StringUtils.isNotEmpty(game.getDMDProjectFolder()) ?
                    new File(game.getGameFile().getParent(), game.getDMDProjectFolder()) : null;
            if (dmdProjectFolder != null && !dmdProjectFolder.exists()) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_DMDFOLDER, game.getDMDProjectFolder()));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, GameValidationCode.CODE_SCRIPT_FILES_MISSING)) {
            if (game.getScripts() != null) {
                for (String script : game.getScripts()) {
                    if (OPTIONAL_SCRIPTS.contains(script.trim().toLowerCase(Locale.ROOT))) {
                        continue;
                    }
                    if (folderLookupService.findScriptFile(game, script) == null) {
                        result.add(ValidationStateFactory.create(GameValidationCode.CODE_SCRIPT_FILES_MISSING, script));
                        if (findFirst) {
                            return result;
                        }
                    }
                }
            }
        }

        if (Features.SCREEN_VALIDATOR && isValidationEnabled(game, CODE_SCREEN_SIZE_ISSUE)) {
            //TODO add impl
            result.add(ValidationStateFactory.create(GameValidationCode.CODE_SCREEN_SIZE_ISSUE));
        }

        //screen assets are validated for all emulators
        List<ValidationState> screenValidationResult = validateScreenAssets(game, findFirst, result);
        if (screenValidationResult != null) {
            return screenValidationResult;
        }

        if (isVPX) {
            List<ValidationState> validationStates = validatePupPack(game);
            if (!validationStates.isEmpty()) {
                result.add(validationStates.getFirst());
                if (findFirst) {
                    return result;
                }
            }
        }

        if (fptOrVpx && isValidationEnabled(game, CODE_VPS_MAPPING_MISSING)) {
            if (StringUtils.isEmpty(game.getExtTableId()) || StringUtils.isEmpty(game.getExtTableVersionId())) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_VPS_MAPPING_MISSING));
                if (findFirst) {
                    return result;
                }
            }
            else {
                VpsTable vpsTable = vpsService.getTableById(game.getExtTableId());
                if (vpsTable != null) {
                    if (isValidationEnabled(game, CODE_VPS_ALTCOLOR_MISSING) && game.getAltColorType() == null) {
                        List<VpsAuthoredUrls> altColorFiles = vpsTable.getAltColorFiles();
                        for (VpsAuthoredUrls altColorFile : altColorFiles) {
                            if (altColorFile.getUrls().isEmpty() || altColorFile.getUrls().stream().allMatch(VpsUrl::isBroken)) {
                                continue;
                            }

                            List<VpsUrl> urls = altColorFile.getUrls();
                            Optional<VpsUrl> nonPinsound = urls.stream().filter(u -> u.getUrl() != null && !u.getUrl().contains("pinsound")).findFirst();
                            if (nonPinsound.isPresent()) {
                                result.add(ValidationStateFactory.create(CODE_VPS_ALTCOLOR_MISSING));
                                if (findFirst) {
                                    return result;
                                }
                            }
                            break;
                        }
                    }

                    if (isValidationEnabled(game, CODE_VPS_ALTSOUND_MISSING) && !game.isAltSoundAvailable()) {
                        List<VpsAuthoredUrls> altSoundFiles = vpsTable.getAltSoundFiles();
                        for (VpsAuthoredUrls altSoundFile : altSoundFiles) {
                            if (altSoundFile.getUrls().isEmpty() || altSoundFile.getUrls().stream().allMatch(VpsUrl::isBroken)) {
                                continue;
                            }
                            result.add(ValidationStateFactory.create(CODE_VPS_ALTSOUND_MISSING));
                            if (findFirst) {
                                return result;
                            }
                            break;
                        }
                    }

                    if (isValidationEnabled(game, CODE_VPS_PUPPACK_MISSING) && !pupPacksService.isScanActive() && !pupPacksService.hasPupPack(game)) {
                        List<VpsAuthoredUrls> pupPackFiles = vpsTable.getPupPackFiles();
                        for (VpsAuthoredUrls pupPackFile : pupPackFiles) {
                            if (pupPackFile.getUrls().isEmpty() || pupPackFile.getUrls().stream().allMatch(VpsUrl::isBroken)) {
                                continue;
                            }
                            result.add(ValidationStateFactory.create(CODE_VPS_PUPPACK_MISSING));
                            if (findFirst) {
                                return result;
                            }
                            break;
                        }
                    }
                }
            }
        }

        if (isVPX) {
            List<ValidationState> validationStates = validateAltSound(game);
            if (!validationStates.isEmpty()) {
                result.add(validationStates.getFirst());
                if (findFirst) {
                    return result;
                }
            }

            validationStates = validateAltColor(game);
            if (!validationStates.isEmpty()) {
                result.add(validationStates.getFirst());
                if (findFirst) {
                    return result;
                }
            }

            validationStates = validateForceStereo(game);
            if (!validationStates.isEmpty()) {
                result.add(validationStates.getFirst());
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, CODE_VPX109_UNSUPPORTED)) {
            List<String> issues = getVpx109Issues(game);
            if (!issues.isEmpty()) {
                result.add(ValidationStateFactory.create(CODE_VPX109_UNSUPPORTED, issues));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, CODE_VPX109_ASSETS_REMAINING)) {
            List<String> assetTypes = legacyAssetsService.getMissingAssetTypes(game).stream().map(Enum::name).toList();
            if (!assetTypes.isEmpty()) {
                result.add(ValidationStateFactory.create(CODE_VPX109_ASSETS_REMAINING, assetTypes));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isVPX && isValidationEnabled(game, CODE_SCRIPT_CONTROLLER_STOP_MISSING)) {
            HighscoreType highscoreType = game.getHighscoreType();
            if (highscoreType == null || highscoreType.equals(HighscoreType.NVRam)) {
                File romFile = folderLookupService.getRomFile(game);
                if (romFile != null && romFile.exists()) {
                    if (game.isFoundTableExit() && !game.isFoundControllerStop()) {
                        result.add(ValidationStateFactory.create(GameValidationCode.CODE_SCRIPT_CONTROLLER_STOP_MISSING));
                        if (findFirst) {
                            return result;
                        }
                    }
                }
            }
        }

    if (isVPX && isValidationEnabled(game, CODE_NVOFFSET_MISMATCH)) {
      // the PinMAME plugin ignores the NVOffset, see getVpx109Issues
      if (!StringUtils.isEmpty(game.getRom()) && game.isRomRequired() && !isVpx109PinMamePluginUsed(game)) {
        List<GameDetails> otherGameDetailsWithSameRom = new ArrayList<>(gameDetailsRepositoryService.findByRomName(game.getRom())).stream().filter(g -> g.getRomName() != null && g.getPupId() != game.getId() && g.getRomName().equalsIgnoreCase(game.getRom())).toList();
        for (GameDetails otherGameDetails : otherGameDetailsWithSameRom) {
          if (otherGameDetails.getNvOffset() > 0 && game.getNvOffset() > 0 && otherGameDetails.getNvOffset() == game.getNvOffset()) {
            Game otherGame = frontendService.getOriginalGame(otherGameDetails.getPupId());
            if (otherGame != null) {
              //only complain if it is another table or has no VPS mapping!!!!!!!!!!!!!!
              if (otherGame.getExtTableId() != null && !otherGame.getExtTableId().equals(game.getExtTableId())) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NVOFFSET_MISMATCH, otherGame.getGameDisplayName(), String.valueOf(game.getNvOffset()), String.valueOf(otherGameDetails.getNvOffset())));
                if (findFirst) {
                  return result;
                }
              }
            }
          }
        }
      }
    }

        if (isVPX && isValidationEnabled(game, CODE_MUSIC_FILE_MISSING)) {
            List<String> missingResources = musicService.getMissingMp3Files(game);
            if (missingResources != null && !missingResources.isEmpty()) {
                result.add(ValidationStateFactory.create(CODE_MUSIC_FILE_MISSING, missingResources));
            }
        }
        return result;
    }

    @Nullable
    private List<ValidationState> validateScreenAssets(@NonNull Game game, boolean findFirst, List<ValidationState> result) {
        if (isValidationEnabled(game, CODE_NO_AUDIO)) {
            if (!validScreenAssets(game, VPinScreen.Audio)) {
                result.add(ValidationStateFactory.create(CODE_NO_AUDIO));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, CODE_NO_AUDIO_LAUNCH)) {
            if (!validScreenAssets(game, VPinScreen.AudioLaunch)) {
                result.add(ValidationStateFactory.create(CODE_NO_AUDIO_LAUNCH));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, CODE_NO_APRON)) {
            if (!validScreenAssets(game, VPinScreen.Menu)) {
                result.add(ValidationStateFactory.create(CODE_NO_APRON));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_INFO)) {
            if (!validScreenAssets(game, VPinScreen.GameInfo)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_INFO));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_HELP)) {
            if (!validScreenAssets(game, VPinScreen.GameHelp)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_HELP));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_TOPPER)) {
            if (!validScreenAssets(game, VPinScreen.Topper)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_TOPPER));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_BACKGLASS)) {
            if (!validScreenAssets(game, VPinScreen.BackGlass)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_BACKGLASS));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_DMD)) {
            if (!validScreenAssets(game, VPinScreen.DMD)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_DMD));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_PLAYFIELD)) {
            if (!validScreenAssets(game, VPinScreen.PlayField)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_PLAYFIELD));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_LOADING)) {
            if (!validScreenAssets(game, VPinScreen.Loading)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_LOADING));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_OTHER2)) {
            if (!validScreenAssets(game, VPinScreen.Other2)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_OTHER2));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_WHEEL_IMAGE)) {
            if (!validScreenAssets(game, VPinScreen.Wheel)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_WHEEL_IMAGE));
                if (findFirst) {
                    return result;
                }
            }
        }

        if (isValidationEnabled(game, GameValidationCode.CODE_NO_LOGO)) {
            if (!validScreenAssets(game, VPinScreen.Logo)) {
                result.add(ValidationStateFactory.create(GameValidationCode.CODE_NO_LOGO));
                if (findFirst) {
                    return result;
                }
            }
        }

        return null;
    }

    private boolean validScreenAssets(Game game, VPinScreen screen) {
        // the medias folder has no FullDMD media, it is the media of the score view
        VPinScreen mediaScreen = frontendService.isUsingMediasFolder(game) ? VpxMediaFiles.getStandaloneScreen(screen) : screen;
        List<File> screenAssets = frontendService.getMediaFiles(game, mediaScreen);
        ValidationProfile defaultProfile = validationSettings.getDefaultProfile();
        ValidationConfig config = defaultProfile.getOrCreateConfig(screen.getValidationCode());
        if (!screenAssets.isEmpty()) {
            if (config.getOption().equals(ValidatorOption.empty)) {
                return false;
            }

            for (File file : screenAssets) {
                // the still images VPX 10.9 captures are WebP files, which have no mime type here
                String mimeType = file.getName().toLowerCase().endsWith(".webp") ? "image/webp" : MimeTypeUtil.determineMimeType(file);
                if (mimeType != null) {
                    if (mimeType.contains("audio") && config.getMedia().equals(ValidatorMedia.audio)) {
                        return true;
                    }
                    if (mimeType.contains("video") && (config.getMedia().equals(ValidatorMedia.video) || config.getMedia().equals(ValidatorMedia.imageOrVideo))) {
                        return true;
                    }
                    if (mimeType.contains("image") && (config.getMedia().equals(ValidatorMedia.image) || config.getMedia().equals(ValidatorMedia.imageOrVideo))) {
                        return true;
                    }
                }
            }
            return false;
        }
        else {
            return !config.getOption().equals(ValidatorOption.mandatory);
        }
    }

    public List<ValidationState> validateForceStereo(Game game) {
        List<ValidationState> result = new ArrayList<>();

        if (Features.VPINMAME_OPTIONS && isValidationEnabled(game, CODE_FORCE_STEREO) && !StringUtils.isEmpty(game.getRom()) && !game.isAltSoundAvailable()
                && !isVpx109PinMamePluginUsed(game)) {
            VPinMameOptions gameOptions = vPinMameService.getOptions(game.getRom());
            VPinMameOptions options = vPinMameService.getOptions(VPinMameOptions.DEFAULT_KEY);

            if (gameOptions.isExistInRegistry()) {
                //no in registry, so check against defaults
                if (!gameOptions.isForceStereo()) {
                    result.add(ValidationStateFactory.create(CODE_FORCE_STEREO));
                }
            }
            else {
                //no in registry, so check against defaults
                if (!options.isForceStereo()) {
                    result.add(ValidationStateFactory.create(CODE_FORCE_STEREO));
                }
            }
        }
        return result;
    }

    public List<ValidationState> validateAltColor(Game game) {
        if (game.getAltColorType() == null || game.getAltColorType().equals(AltColorTypes.mame)) {
            return Collections.emptyList();
        }
        List<ValidationState> result = new ArrayList<>();

        AltColor altColor = altColorService.getAltColor(game);
        AltColorTypes altColorType = altColor.getAltColorType();
        if (altColorType == null) {
            return Collections.emptyList();
        }

        // the plugins of VPX 10.9 colorize on their own, without the DmdDevice and the options of VPinMAME
        boolean legacyVPinMame = !isVpx109PinMamePluginUsed(game);

        // skip this check in standalone as DmdDevice is part of the VPX bundle
        if (!Features.IS_STANDALONE && legacyVPinMame) {
            File mameFolder = vPinMameService.getMameFolder();
            File dmdDevicedll = new File(mameFolder, "DmdDevice.dll");
            File dmdDevice64dll = new File(mameFolder, "DmdDevice64.dll");
            File dmdextexe = new File(mameFolder, "dmdext.exe");
            File dmdDeviceIni = new File(mameFolder, "DmdDevice.ini");

            if (isValidationEnabled(game, CODE_ALT_COLOR_DMDDEVICE_FILES_MISSING)) {
                if (!dmdDevicedll.exists() && !dmdDevice64dll.exists()) {
                    result.add(ValidationStateFactory.create(CODE_ALT_COLOR_DMDDEVICE_FILES_MISSING, dmdDevicedll.getName()));
                }

                if (!dmdextexe.exists()) {
                    result.add(ValidationStateFactory.create(CODE_ALT_COLOR_DMDDEVICE_FILES_MISSING, dmdextexe.getName()));
                }

                if (!dmdDeviceIni.exists()) {
                    result.add(ValidationStateFactory.create(CODE_ALT_COLOR_DMDDEVICE_FILES_MISSING, dmdDeviceIni.getName()));
                }
            }
        }

        switch (altColorType) {
            case pal: {
                if (isValidationEnabled(game, CODE_ALT_COLOR_FILES_MISSING)) {
                    if (!altColor.contains("pin2dmd.pal") && altColor.contains("pin2dmd.vni")) {
                        result.add(ValidationStateFactory.create(CODE_ALT_COLOR_FILES_MISSING, "pin2dmd.pal"));
                    }
                }
                if (!legacyVPinMame) {
                    validateColorizationPlugin(game, "VNI", UploaderAnalysis.PAL_SUFFIX, result);
                }
                break;
            }
            case mame: {
                // a .vni file only has the scenes, the colors are in the .pal file
                if (isValidationEnabled(game, CODE_ALT_COLOR_FILES_MISSING)) {
                    altColor.getFiles().stream()
                            .filter(f -> UploaderAnalysis.VNI_SUFFIX.equalsIgnoreCase(FilenameUtils.getExtension(f)))
                            .findFirst()
                            .ifPresent(f -> result.add(ValidationStateFactory.create(CODE_ALT_COLOR_FILES_MISSING,
                                    FilenameUtils.getBaseName(f) + "." + UploaderAnalysis.PAL_SUFFIX)));
                }
                break;
            }
            case serum: {
                validateSerumFile(game, altColor, UploaderAnalysis.SERUM_SUFFIX, result);
                validateSerumCROMc(game, result);
                if (!legacyVPinMame) {
                    validateColorizationPlugin(game, "Serum", UploaderAnalysis.SERUM_SUFFIX, result);
                }
                break;
            }
            case cROMc: {
                validateSerumFile(game, altColor, UploaderAnalysis.CROMC_SUFFIX, result);
                validateSerumV1(game, result);
                if (!legacyVPinMame) {
                    validateColorizationPlugin(game, "Serum", UploaderAnalysis.CROMC_SUFFIX, result);
                }
                break;
            }
            default: {
                //ignore
            }
        }

        // without the registry there are no VPinMAME options to check, standalone VPX colorizes through its plugins
        if (Features.VPINMAME_OPTIONS && legacyVPinMame && game.isVpxGame() && !StringUtils.isEmpty(game.getRom())) {
            VPinMameOptions gameOptions = vPinMameService.getOptions(game.getRom());
            if (gameOptions.isExistInRegistry()) {
                if (isValidationEnabled(game, CODE_ALT_COLOR_COLORIZE_DMD_ENABLED) && !gameOptions.isColorizeDmd()) {
                    result.add(ValidationStateFactory.create(CODE_ALT_COLOR_COLORIZE_DMD_ENABLED));
                }
                if (isValidationEnabled(game, CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED) && !gameOptions.isUseExternalDmd()) {
                    result.add(ValidationStateFactory.create(CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED));
                }
            }
            else {
                VPinMameOptions options = vPinMameService.getOptions(VPinMameOptions.DEFAULT_KEY);

                //no in registry, so check against defaults
                if (isValidationEnabled(game, CODE_ALT_COLOR_COLORIZE_DMD_ENABLED) && !options.isColorizeDmd()) {
                    result.add(ValidationStateFactory.create(CODE_ALT_COLOR_COLORIZE_DMD_ENABLED));
                }
                if (isValidationEnabled(game, CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED) && !options.isUseExternalDmd()) {
                    result.add(ValidationStateFactory.create(CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED));
                }
            }
        }
        return result;
    }

    /**
     * A Serum file (.cRZ, .cROMc) is named after the ROM alias or the ROM, matching the folder lookup and
     * the installation in {@link AltColorService}; Zen games use their DMDext game name.
     */
    private void validateSerumFile(Game game, AltColor altColor, String suffix, List<ValidationState> result) {
        if (!isValidationEnabled(game, CODE_ALT_COLOR_FILES_MISSING)) {
            return;
        }

        List<String> names = new ArrayList<>();
        if (game.isZenGame()) {
            names.add(dofLinxService.getGameNameForAltColor(game) + "." + suffix);
        }
        else {
            if (!StringUtils.isEmpty(game.getRomAlias())) {
                names.add(game.getRomAlias() + "." + suffix);
            }
            // the plugins of VPX 10.9 only look for the name of the alias
            if (!StringUtils.isEmpty(game.getRom()) && (names.isEmpty() || !isVpx109PinMamePluginUsed(game))) {
                names.add(game.getRom() + "." + suffix);
            }
        }

        if (!names.isEmpty() && names.stream().noneMatch(altColor::contains)) {
            result.add(ValidationStateFactory.create(CODE_ALT_COLOR_FILES_MISSING, names.get(0)));
        }
    }

    /**
     * The colorization type "serum" means a .cRZ without a .cROMc (a .cROMc wins, see {@link AltColorService}). The
     * Serum plugin of VPX 10.9 only loads &lt;rom&gt;.cROMc, a .cRZ is skipped (vpinball plugins/serum
     * GetColorization), so the table runs without colors unless the Serum plugin is off and the colorization runs
     * through the DMD device of VPinMAME.
     */
    private void validateSerumCROMc(Game game, List<ValidationState> result) {
        if (!isValidationEnabled(game, CODE_ALT_COLOR_SERUM_CROMC_REQUIRED)) {
            return;
        }
        if (!isVpx109PinMamePluginUsed(game) || !isPluginEnabled(game, game.getEmulator(), "Serum")) {
            return;
        }
        String name = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
        String fileName = StringUtils.defaultString(name) + "." + UploaderAnalysis.CROMC_SUFFIX;
        result.add(altColorService.isSerumFileConvertible(game)
            ? ValidationStateFactory.create(CODE_ALT_COLOR_SERUM_CROMC_REQUIRED, fileName, GameValidationCode.OPTION_SERUM_CONVERTIBLE)
            : ValidationStateFactory.create(CODE_ALT_COLOR_SERUM_CROMC_REQUIRED, fileName));
    }

    /**
     * The Serum plugin of VPX 10.9 does not play Serum v1 colorizations, also if they are in a .cROMc file (libserum
     * "Serum v1 colorizations are not supported").
     */
    private void validateSerumV1(Game game, List<ValidationState> result) {
        if (!isValidationEnabled(game, CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED)) {
            return;
        }
        if (!isVpx109PinMamePluginUsed(game) || !isPluginEnabled(game, game.getEmulator(), "Serum") || !altColorService.isSerumV1(game)) {
            return;
        }
        String name = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
        result.add(ValidationStateFactory.create(CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED, StringUtils.defaultString(name) + "." + UploaderAnalysis.CROMC_SUFFIX));
    }

    /**
     * Whether the Serum or VNI plugin of VPX 10.9 is enabled and finds the colorization: next to the table or in the folder
     * set for the plugin, in a subfolder with the name of the alias or the ROM (vpinball serum.cpp, vni.cpp GetColorization).
     */
    private void validateColorizationPlugin(@NonNull Game game, @NonNull String pluginId, @NonNull String suffix, @NonNull List<ValidationState> result) {
        if (!isValidationEnabled(game, CODE_ALT_COLOR_VPX109_UNUSED)) {
            return;
        }
        if (!isPluginEnabled(game, game.getEmulator(), pluginId)) {
            result.add(ValidationStateFactory.create(CODE_ALT_COLOR_VPX109_UNUSED, AltColorIssue.PLUGIN_DISABLED.name(), pluginId));
            return;
        }

        List<File> folders = altColorService.getAltColorFolders(game).stream().filter(f -> {
            String[] names = f.list();
            return names != null && Arrays.stream(names).anyMatch(n -> suffix.equalsIgnoreCase(FilenameUtils.getExtension(n)));
        }).toList();
        if (folders.isEmpty()) {
            return;
        }

        boolean serum = "Serum".equals(pluginId);
        List<File> roots = new ArrayList<>();
        if (game.getGameFolder() != null) {
            roots.add(new File(game.getGameFolder(), serum ? "serum" : "vni"));
            roots.add(new File(game.getGameFolder(), FolderLookupService.PINMAME_FOLDER + "/altcolor"));
        }
        VpxPluginFolders pluginFolders = vpxSettingsService.getPluginFolders(game.getEmulator());
        File pluginFolder = pluginFolders == null ? null : serum ? pluginFolders.serumPath() : pluginFolders.vniPath();
        if (pluginFolder != null) {
            roots.add(pluginFolder);
        }
        // the folder of the other plugin may have such files too, they do not matter if this plugin finds its own
        File folder = folders.stream().filter(f -> roots.stream().anyMatch(root -> FileUtils.isStrictlyBelow(root, f))).findFirst().orElse(null);
        if (folder == null) {
            folder = folders.get(0);
            result.add(ValidationStateFactory.create(CODE_ALT_COLOR_VPX109_UNUSED, AltColorIssue.SHARED_FOLDER.name(), folder.getParentFile().getAbsolutePath()));
            return;
        }

        String name = !StringUtils.isEmpty(game.getRomAlias()) ? game.getRomAlias() : game.getRom();
        if (!StringUtils.isEmpty(name) && !name.equalsIgnoreCase(folder.getName())) {
            result.add(ValidationStateFactory.create(CODE_ALT_COLOR_VPX109_UNUSED, AltColorIssue.FOLDER_NAME.name(), folder.getAbsolutePath(), name));
        }
    }

    /**
     * What of the table does not work with the plugins of VPX 10.9, see {@link Vpx109Issue}. Nothing is reported for
     * files whose plugin is disabled for the emulator or in the table ini, VPX uses the legacy components then.
     */
    @NonNull
    List<String> getVpx109Issues(@NonNull Game game) {
        List<String> issues = new ArrayList<>();
        GameEmulator emulator = game.getEmulator();
        if (emulator == null || !emulator.isVpxEmulator() || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
            return issues;
        }
        File backglass = game.getDirectB2SFile();
        boolean hasBackglass = backglass != null && backglass.isFile();
        if (AltColorTypes.pac.equals(game.getAltColorType()) && isPinMamePluginUsed(game, emulator, hasBackglass)) {
            issues.add(Vpx109Issue.PAC.name());
        }
        if (hasBackglass && BackglassFileType.isB2SPro(backglass.getName()) && isBackglassPluginEnabled(game, emulator) && !isB2SProPluginEnabled(game, emulator)) {
            issues.add(Vpx109Issue.B2SPRO.name());
        }
        if (hasBackglass) {
            long backglassPlugins = VpxPlugins.BACKGLASS_PLUGINS.stream().filter(id -> isPluginEnabled(game, emulator, id)).count();
            if (backglassPlugins > 1) {
                issues.add(Vpx109Issue.BACKGLASS_PLUGIN_CONFLICT.name());
            }
            else if (backglassPlugins == 0) {
                TableBackglassPlugin plugin = vpxSettingsService.getTableBackglassPlugin(game);
                if (plugin != null && plugin.getMissingPlugin() != null) {
                    issues.add(Vpx109Issue.BACKGLASS_PLUGIN_MISSING.withDetail(plugin.getMissingPlugin()));
                }
            }
        }
        //the sound mode is stored in the registry only, the plugin has none
        if (Features.VPINMAME_OPTIONS && !StringUtils.isEmpty(game.getRom())
                && vPinMameService.getSoundMode(game.getRomAlias(), game.getRom(), game.getScannedRom()) >= 2
                && isPinMamePluginUsed(game, emulator, hasBackglass)) {
            issues.add(Vpx109Issue.PINSOUND.name());
        }
        //core.vbs shows a script error instead of switching the nvram
        if (game.getNvOffset() > 0 && isPinMamePluginUsed(game, emulator, hasBackglass)) {
            issues.add(Vpx109Issue.NVOFFSET.withDetail(String.valueOf(game.getNvOffset())));
        }
        if (!pupPacksService.isScanActive()) {
            PupPack pupPack = pupPacksService.getPupPack(game);
            List<Integer> loop = pupPack != null && pupPack.getScreensPup() != null ? pupPack.getScreensPup().findCustomPosLoop() : List.of();
            if (!loop.isEmpty() && isPluginEnabled(game, emulator, "PUP")) {
                issues.add(Vpx109Issue.PUP_CUSTOMPOS_LOOP.withDetail(loop.stream().map(String::valueOf).collect(Collectors.joining(" → "))));
            }
        }
        if (pupDmdService.isDmdPositionMissing(game) && isPluginEnabled(game, emulator, "PUP")) {
            issues.add(Vpx109Issue.PUP_DMD.name());
        }
        else if (pupDmdService.isDmdPositionUncertain(game) && isPluginEnabled(game, emulator, "PUP")) {
            issues.add(Vpx109Issue.PUP_DMD_UNCERTAIN.name());
        }
        int invalidLine = NixieUploadCheck.getInvalidLine(game);
        if (invalidLine >= 0 && isPluginEnabled(game, emulator, "Nixie")) {
            issues.add(Vpx109Issue.NIX_INVALID.withDetail(String.valueOf(invalidLine)));
        }
        if (Features.VPMU_ENABLED) {
            addVpmuIssues(issues, game, emulator, invalidLine >= 0);
        }
        if (game.isVpinSpa()) {
            issues.add(Vpx109Issue.VPINSPA.name());
        }
        if (game.getResFile() != null && game.getResFile().isFile() && isBackglassPluginEnabled(game, emulator)) {
            issues.add(Vpx109Issue.RES_FILE.name());
        }
        return issues;
    }

    /**
     * The ROMs PinMAME does not support need the VPMU plugin.
     */
    private void addVpmuIssues(@NonNull List<String> issues, @NonNull Game game, @NonNull GameEmulator emulator, boolean invalidLayout) {
        VpmuRomSet set = VpmuRomSets.find(game.getRom());
        // originals may be named like a game
        if (set == null || !set.playedByVpmu() || (VpmuRomSets.get(game.getRom()) == null && !game.isRomRequired())) {
            return;
        }
        if (!isPluginEnabled(game, emulator, VpxPlugins.VPMU)) {
            issues.add(vpxSettingsService.isPluginFolderInstalled(emulator, VpxPlugins.VPMU) ? Vpx109Issue.VPMU_PLUGIN_DISABLED.name()
                    : Vpx109Issue.VPMU_PLUGIN_MISSING.name());
        }
        String oldScript = vpmuScriptService.getOldScript(game);
        if (oldScript != null) {
            issues.add(Vpx109Issue.VPMU_OLD_SCRIPT.withDetail(oldScript));
        }
        // a PUP pack may show something else there
        if (!invalidLayout && isPluginEnabled(game, emulator, "Nixie") && (game.getPupPackName() == null || !isPluginEnabled(game, emulator, "PUP"))) {
            VideoDisplays.VideoDisplay display = nixieLayoutService.getDisplayWithoutLayout(emulator, game);
            if (display != null) {
                issues.add(Vpx109Issue.VPMU_NO_LAYOUT.withDetail(display.width() + "x" + display.height()));
            }
        }
    }

    /**
     * The installed assets of a VPX 10.9 table that are not used in the game, the table overview marks them. Ignored
     * validations are left out.
     */
    @NonNull
    public List<AssetType> getUnusedAssets(@NonNull Game game) {
        List<AssetType> result = new ArrayList<>();
        if (!isVpx109(game)) {
            return result;
        }
        GameEmulator emulator = game.getEmulator();
        if (game.isAltSoundAvailable() && isValidationEnabled(game, CODE_ALT_SOUND_VPX109_UNUSED)
                && isVpx109PinMamePluginUsed(game) && validateAltSoundPlugin(game, emulator) != null) {
            result.add(AssetType.ALT_SOUND);
        }

        boolean unsupportedEnabled = isValidationEnabled(game, CODE_VPX109_UNSUPPORTED);
        if (game.getAltColorType() != null) {
            boolean unusedPac = AltColorTypes.pac.equals(game.getAltColorType()) && unsupportedEnabled && isVpx109PinMamePluginUsed(game);
            if (unusedPac || validateAltColor(game).stream()
                    .anyMatch(s -> s.getCode() == CODE_ALT_COLOR_VPX109_UNUSED || s.getCode() == CODE_ALT_COLOR_SERUM_CROMC_REQUIRED
                            || s.getCode() == CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED)) {
                result.add(AssetType.ALT_COLOR);
            }
        }
        if (game.getPupPackName() != null && pupPacksService.isPupPackUnused(game)) {
            result.add(AssetType.PUP_PACK);
        }
        if (unsupportedEnabled && isBackglassPluginEnabled(game, emulator)) {
            if (BackglassFileType.isB2SPro(game.getDirectB2SPath()) && !isB2SProPluginEnabled(game, emulator)) {
                result.add(AssetType.DIRECTB2S);
            }
            if (game.getResPath() != null) {
                result.add(AssetType.RES);
            }
        }
        // VPX only imports the .pov file of a table without an .ini file
        if (game.getPovPath() != null && game.getIniPath() != null) {
            result.add(AssetType.POV);
        }
        return result;
    }

    /**
     * @return the name of the ROM, the reason (damaged, parent or files), the names of the missing files or ROMs
     */
    static List<String> getRomOptions(RomSetService.@NonNull RomCheck check) {
        List<String> options = new ArrayList<>();
        options.add(check.rom());
        options.add(check.damaged() ? "damaged" : !check.missingParents().isEmpty() ? "parent" : "files");
        options.addAll(!check.missingParents().isEmpty() ? check.missingParents() : check.missingFiles());
        return options;
    }

    /**
     * False for VPX 10.8 and for VPX 10.9 tables that still use the legacy VPinMAME.
     */
    public boolean isVpx109PinMamePluginUsed(@NonNull Game game) {
        GameEmulator emulator = game.getEmulator();
        return emulator != null && emulator.isVpxEmulator() && EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())
                && isPinMamePluginUsed(game, emulator);
    }

    /**
     * The legacy B2S server creates the legacy VPinMAME, so with the B2S plugin off, only tables without a backglass
     * use the PinMAME plugin.
     */
    public boolean isPinMamePluginUsed(@NonNull Game game, @NonNull GameEmulator emulator) {
        File backglass = game.getDirectB2SFile();
        return isPinMamePluginUsed(game, emulator, backglass != null && backglass.isFile());
    }

    private boolean isPinMamePluginUsed(@NonNull Game game, @NonNull GameEmulator emulator, boolean hasBackglass) {
        return isPluginEnabled(game, emulator, "PinMAME") && (!hasBackglass || isBackglassPluginEnabled(game, emulator));
    }

    /**
     * VPX reads the enabled state of a plugin from the table ini first.
     */
    public boolean isPluginEnabled(@NonNull Game game, @NonNull GameEmulator emulator, @NonNull String pluginId) {
        File ini = game.getEffectiveIniFile();
        if (ini != null && ini.isFile()) {
            try {
                Boolean enabled = VpxIni.parseBool(VpxIni.readValues(ini).getOrDefault("plugin." + pluginId.toLowerCase(), Map.of()).get("enable"));
                if (enabled != null) {
                    return vpxSettingsService.isTablePluginEnabled(emulator, pluginId, enabled);
                }
            }
            catch (Exception e) {
                LOG.warn("Failed to read {}: {}", ini.getAbsolutePath(), e.getMessage());
            }
        }
        return vpxSettingsService.isPluginEnabled(emulator, pluginId);
    }

    private boolean isB2SProPluginEnabled(@NonNull Game game, @NonNull GameEmulator emulator) {
        return isPluginEnabled(game, emulator, VpxPlugins.B2S_PRO);
    }

    /**
     * Whether VPX shows the backglass: with its own B2S plugin or with a plugin that replaces it.
     */
    private boolean isBackglassPluginEnabled(@NonNull Game game, @NonNull GameEmulator emulator) {
        return VpxPlugins.BACKGLASS_PLUGINS.stream().anyMatch(id -> isPluginEnabled(game, emulator, id));
    }

    public List<ValidationState> validateAltSound(Game game) {
        List<ValidationState> result = new ArrayList<>();
        if (game.isAltSoundAvailable()) {
            if (isValidationEnabled(game, CODE_ALT_SOUND_VPX109_UNUSED) && isVpx109PinMamePluginUsed(game)) {
                ValidationState state = validateAltSoundPlugin(game, game.getEmulator());
                if (state != null) {
                    result.add(state);
                }
            }

            // the AltSound plugin of VPX 10.9 plays every pack it finds, it has no sound mode
            if (Features.VPINMAME_OPTIONS && isValidationEnabled(game, CODE_ALT_SOUND_NOT_ENABLED) && !isVpx109PinMamePluginUsed(game)) {
                if (altSoundService.getAltSoundMode(game) <= 0) {
                    result.add(ValidationStateFactory.create(GameValidationCode.CODE_ALT_SOUND_NOT_ENABLED));
                }
            }

            if (isValidationEnabled(game, CODE_ALT_SOUND_INVALID_ROWS)) {
                List<String> options = altSoundService.getInvalidRowOptions(game);
                if (!options.isEmpty()) {
                    result.add(ValidationStateFactory.create(CODE_ALT_SOUND_INVALID_ROWS, options));
                }
            }

            if (isValidationEnabled(game, CODE_ALT_SOUND_FILE_MISSING)) {
                AltSound altSound = altSoundService.getAltSound(game);
                if (altSound != null && altSound.isMissingAudioFiles()) {
                    result.add(ValidationStateFactory.create(GameValidationCode.CODE_ALT_SOUND_FILE_MISSING));
                }
            }
        }
        return result;
    }

    /**
     * The AltSound plugin of VPX 10.9 finds the packs next to the table and in the folder set in the VPinballX.ini, but
     * not the ones in the VPinMAME folder.
     */
    @Nullable
    private ValidationState validateAltSoundPlugin(@NonNull Game game, @NonNull GameEmulator emulator) {
        File folder = altSoundService.getAltSoundFolder(game);
        if (folder == null) {
            return null;
        }
        if (!isPluginEnabled(game, emulator, "AltSound")) {
            return ValidationStateFactory.create(CODE_ALT_SOUND_VPX109_UNUSED, AltSoundIssue.PLUGIN_DISABLED.name(), folder.getAbsolutePath());
        }
        File tableFolder = game.getGameFolder();
        if (tableFolder != null && (FileUtils.isStrictlyBelow(new File(tableFolder, "altsound"), folder)
                || FileUtils.isStrictlyBelow(new File(tableFolder, FolderLookupService.PINMAME_FOLDER + "/altsound"), folder))) {
            return null;
        }
        VpxPluginFolders pluginFolders = vpxSettingsService.getPluginFolders(emulator);
        File pluginFolder = pluginFolders != null ? pluginFolders.altSoundFolder() : null;
        if (pluginFolder == null || !FileUtils.isStrictlyBelow(pluginFolder, folder)) {
            return ValidationStateFactory.create(CODE_ALT_SOUND_VPX109_UNUSED, AltSoundIssue.SHARED_FOLDER.name(), folder.getParentFile().getAbsolutePath());
        }
        if (!VpxPluginFolders.isAltSoundFolderName(pluginFolder)) {
            return ValidationStateFactory.create(CODE_ALT_SOUND_VPX109_UNUSED, AltSoundIssue.FOLDER_NAME.name(), pluginFolder.getAbsolutePath());
        }
        return null;
    }

    public List<ValidationState> validatePupPack(Game game) {
        List<ValidationState> result = new ArrayList<>();
        if (!pupPacksService.isScanActive()) {
            if (isValidationEnabled(game, CODE_PUP_PACK_FILE_MISSING)) {
                List<String> missingResources = pupPacksService.getMissingResources(game);
                if (missingResources != null && !missingResources.isEmpty()) {
                    result.add(ValidationStateFactory.create(GameValidationCode.CODE_PUP_PACK_FILE_MISSING, missingResources));
                }
            }

            if (game.getDirectB2SPath() == null && pupPacksService.hasPupPack(game) && pupPacksService.isPupPackDisabled(game)) {
                ValidationState validationState = ValidationStateFactory.create(CODE_NO_DIRECTB2S_AND_PUPPACK_DISABLED);
                result.add(validationState);
            }
        }
        return result;
    }

    /** the B2S plugin of VPX 10.9 does not need controller.vbs to show the backglass */
    private boolean isB2SPluginUsed(@NonNull Game game) {
        return isVpx109(game) && isBackglassPluginEnabled(game, game.getEmulator());
    }

    private static boolean isVpx109(@NonNull Game game) {
        return game.isVpxGame() && game.getEmulator() != null && EmulatorVersion.isVpx109CommandLine(game.getEmulator().getEmulatorVersion());
    }

    private boolean isValidationEnabled(@NonNull Game game, int code) {
        if (frontend.getIgnoredValidations().contains(code)) {
            return false;
        }
        if (Features.IS_STANDALONE && STANDALONE_MEDIA_CODES.contains(code) && !isVpx109(game)) {
            return false;
        }
        if (ignoredValidationSettings.isIgnored(String.valueOf(code))) {
            return false;
        }

        List<Integer> ignoredValidations = game.getIgnoredValidations();
        if (ignoredValidations == null) {
            return false;
        }

        if (ignoredValidations.contains(code)) {
            return false;
        }

        return true;
    }

    /**
     * Checks the screen assets only, independent of other validation issues: validate(game, true) stops at the
     * first issue, so a table with e.g. a missing ROM is never checked for missing media.
     */
    public boolean hasMissingScreenAssets(@NonNull Game game) {
        return validateScreenAssets(game, true, new ArrayList<>()) != null;
    }

    public boolean hasMissingAssets(List<ValidationState> states) {
        List<Integer> codes = states.stream().map(s -> s.getCode()).toList();
        if (codes.isEmpty()) {
            return false;
        }

        if (codes.contains(CODE_NO_AUDIO)
                || codes.contains(CODE_NO_AUDIO_LAUNCH)
                || codes.contains(CODE_NO_APRON)
                || codes.contains(CODE_NO_INFO)
                || codes.contains(CODE_NO_HELP)
                || codes.contains(CODE_NO_TOPPER)
                || codes.contains(CODE_NO_BACKGLASS)
                || codes.contains(CODE_NO_DMD)
                || codes.contains(CODE_NO_PLAYFIELD)
                || codes.contains(CODE_NO_LOADING)
                || codes.contains(CODE_NO_OTHER2)
                || codes.contains(CODE_NO_LOGO)
                || codes.contains(CODE_NO_WHEEL_IMAGE)) {
            return true;
        }
        return false;
    }

  public GameScoreValidation validateHighscoreStatus(Game game, GameDetails gameDetails, TableDetails tableDetails, FrontendType frontendType, ServerSettings serverSettings) {
    GameScoreValidation validation = new GameScoreValidation();
    validation.setValidScoreConfiguration(true);
    HighscoreFiles highscoreFiles = highscoreService.getHighscoreFiles(game);

    String rom = tableDetails != null ? tableDetails.getRomName() : null;
    if (StringUtils.isEmpty(rom)) {
      rom = gameDetails.getRomName();
    }
    String originalRom = VPinMameRomAliasService.getRomForAlias(game.getEmulator(), game.getGameFile() != null ? game.getGameFile().getParentFile() : null, rom);
    boolean aliasedRom = false;
    if (!StringUtils.isEmpty(originalRom)) {
        aliasedRom = true;
        rom = originalRom;
    }

    // only the original ROM of an alias exists as file
    if (game.isRomRequired() && !vPinMameService.isRomExists(game, rom)) {
      validation.setRomIcon(GameScoreValidation.ERROR_ICON);
      validation.setRomIconColor(GameScoreValidation.ERROR_COLOR);
      validation.setRomStatus(GameScoreValidation.STATUS_ROM_NOT_FOUND);
      return validation;
    }

        String tableName = TableDataUtil.getEffectiveTableName(tableDetails, gameDetails, frontendType);
        String hsName = TableDataUtil.getEffectiveHighscoreFilename(tableDetails, gameDetails, serverSettings, frontendType);

        //the highscore file was found
        if (!StringUtils.isEmpty(hsName) && highscoreFiles.contains(hsName)) {
            validation.setHighscoreFilenameIcon(GameScoreValidation.OK_ICON);
            validation.setHighscoreFilenameIconColor(GameScoreValidation.OK_COLOR);
            validation.setHighscoreFilenameStatus(GameScoreValidation.STATUS_HSFILE_MATCH_FOUND);
            return validation;
        }

    //aliased ROM was found as nvram file
    if (aliasedRom && (highscoreService.isSupportedRom(rom) || highscoreService.isSupportedRom(rom.toLowerCase()) || highscoreService.isSupportedRom(tableName))) {
      validation.setRomIcon(GameScoreValidation.OK_ICON);
      validation.setRomIconColor(GameScoreValidation.OK_COLOR);
      validation.setRomStatus(GameScoreValidation.STATUS_ROM_ALIASED_MATCH_FOUND);
      return validation;
    }

    //the ROM was found as nvram file
    if (highscoreService.isSupportedRom(String.valueOf(rom)) || highscoreService.isSupportedRom(String.valueOf(rom).toLowerCase()) || highscoreService.isSupportedRom(tableName)) {
      validation.setRomIcon(GameScoreValidation.OK_ICON);
      validation.setRomIconColor(GameScoreValidation.OK_COLOR);
      validation.setRomStatus(GameScoreValidation.STATUS_ROM_MATCH_FOUND);
      return validation;
    }

        //the ROM was found as VPReg.stg entry
        if (vpRegService.isValid(game)) {
            validation.setRomIcon(GameScoreValidation.OK_ICON);
            validation.setRomIconColor(GameScoreValidation.OK_COLOR);
            validation.setRomStatus(GameScoreValidation.STATUS_VPREG_STG_MATCH_FOUND);
            return validation;
        }

        //not played and no highscore file found
        if (!game.isPlayed() && !StringUtils.isEmpty(hsName) && !highscoreFiles.contains(hsName)) {
            validation.setHighscoreFilenameIcon(GameScoreValidation.UNPLAYED_ICON);
            validation.setHighscoreFilenameIconColor(GameScoreValidation.OK_COLOR);
            validation.setHighscoreFilenameStatus(GameScoreValidation.STATUS_NOT_PLAYED_HSFILE_NOT_FOUND);
            return validation;
        }

        File nvRamFile = highscoreResolver.getNvRamFile(game);

        //not played and the ROM VPReg.stg entry not found
        if (!game.isPlayed() && (nvRamFile == null || !nvRamFile.exists()) && !vpRegService.isValid(game)) {
            validation.setRomIcon(GameScoreValidation.UNPLAYED_ICON);
            validation.setRomIconColor(GameScoreValidation.OK_COLOR);
            validation.setRomStatus(GameScoreValidation.STATUS_NOT_PLAYED_NO_MATCH_FOUND);
            return validation;
        }

        //no fields are set
        if (StringUtils.isEmpty(rom) && StringUtils.isEmpty(tableName) && StringUtils.isEmpty(hsName)) {
            validation.setValidScoreConfiguration(false);
            validation.setRomIcon(GameScoreValidation.ERROR_ICON);
            validation.setRomIconColor(GameScoreValidation.ERROR_COLOR);
            validation.setRomStatus(GameScoreValidation.STATUS_FIELDS_NOT_SET);
            return validation;
        }

    //ROM is not supported
    if (!StringUtils.isEmpty(rom) && HighscoreType.NVRam.equals(game.getHighscoreType()) && (highscoreService.isSupportedRom(rom) || highscoreService.isSupportedRom(rom.toLowerCase()))) {
      validation.setValidScoreConfiguration(false);
      validation.setRomIcon(GameScoreValidation.ERROR_ICON);
      validation.setRomIconColor(GameScoreValidation.ERROR_COLOR);
      validation.setRomStatus(GameScoreValidation.STATUS_ROM_NOT_SUPPORTED);
      return validation;
    }

        //game has been played, but the text file has not been generated
        if (game.isPlayed() && !StringUtils.isEmpty(hsName) && !highscoreFiles.contains(hsName) && !highscoreFiles.contains(game.getScannedHsFileName())) {
            validation.setValidScoreConfiguration(false);
            validation.setRomIcon(GameScoreValidation.ERROR_ICON);
            validation.setRomIconColor(GameScoreValidation.ERROR_COLOR);
            validation.setRomStatus(GameScoreValidation.STATUS_PLAYED_HSFILE_NOT_FOUND);
            return validation;
        }

        //game has been played, but the .nvram or VPReg has not been found
        if (game.isPlayed() && !StringUtils.isEmpty(rom) && (nvRamFile == null || !nvRamFile.exists()) && !vpRegService.isValid(game) && !highscoreFiles.contains(hsName) && !highscoreFiles.contains(game.getScannedHsFileName())) {
            validation.setValidScoreConfiguration(false);
            validation.setRomIcon(GameScoreValidation.ERROR_ICON);
            validation.setRomIconColor(GameScoreValidation.ERROR_COLOR);
            validation.setRomStatus(GameScoreValidation.STATUS_PLAYED_NO_MATCH_FOUND);
            return validation;
        }

        return validation;
    }

    @Override
    public void preferenceChanged(String propertyName, Object oldValue, Object newValue) {
        if (propertyName.equals(PreferenceNames.IGNORED_VALIDATION_SETTINGS)) {
            ignoredValidationSettings = preferencesService.getJsonPreference(PreferenceNames.IGNORED_VALIDATION_SETTINGS, IgnoredValidationSettings.class);
        }
        if (propertyName.equals(PreferenceNames.VALIDATION_SETTINGS)) {
            validationSettings = preferencesService.getJsonPreference(PreferenceNames.VALIDATION_SETTINGS, ValidationSettings.class);
        }
        if (propertyName.equals(PreferenceNames.VR_SETTINGS)) {
            VRSettings vrSettings = preferencesService.getJsonPreference(PreferenceNames.VR_SETTINGS, VRSettings.class);
            vrSupportEnabled = vrSettings != null && vrSettings.isEnabled();
        }
    }

    @Override
    public void afterPropertiesSet() {
        preferencesService.addChangeListener(this);
        frontend = frontendService.getFrontend();
        this.preferenceChanged(PreferenceNames.SERVER_SETTINGS, null, null);
        this.preferenceChanged(PreferenceNames.VALIDATION_SETTINGS, null, null);
        this.preferenceChanged(PreferenceNames.IGNORED_VALIDATION_SETTINGS, null, null);
        this.preferenceChanged(PreferenceNames.VR_SETTINGS, null, null);
        LOG.info("{} initialization finished.", this.getClass().getSimpleName());
    }
}
