package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDetail;
import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.games.ValidationStateFactory;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.validation.*;
import de.mephisto.vpin.server.emulators.EmulatorService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.BackglassNamingHelper;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.preferences.PreferenceChangedListener;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

import static de.mephisto.vpin.restclient.validation.BackglassValidationCode.*;

/**
 * See ValidationTexts
 */
@Service
public class BackglassValidationService implements InitializingBean, PreferenceChangedListener {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassValidationService.class);

  private Frontend frontend;

  @Autowired
  private PreferencesService preferencesService;

  @Autowired
  private EmulatorService emulatorService;

  @Autowired
  private FrontendService frontendService;

  private IgnoredValidationSettings ignoredValidationSettings;


  public List<ValidationState> validate(@NonNull DirectB2SDetail directb2s, @Nullable Game game, 
      @Nullable DirectB2STableSettings tableSettings, DirectB2ServerSettings serverSettings, 
      boolean findFirst) {
        
    List<ValidationState> result = new ArrayList<>();

    GameEmulator emulator = emulatorService.getGameEmulator(directb2s.getEmulatorId());

    if (isValidationEnabled(directb2s, CODE_NO_GAME) && !emulator.isZenEmulator()) {
      String mainBaseName = FileUtils.baseUniqueFile(directb2s.getFilename());
      // the table named like the backglass, or for a backglass named after its folder (VPX 10.8.1), a table of that folder
      boolean gameAvailable = !BackglassNamingHelper.findGameFileNames(emulator.getGamesDirectory(), mainBaseName, emulator.getGameExtensions()).isEmpty();
      if (!gameAvailable) {
        result.add(ValidationStateFactory.create(CODE_NO_GAME));
        if (findFirst) {
          return result;
        }
      }
    }

    if (isValidationEnabled(directb2s, CODE_B2SPRO_UNSUPPORTED)) {
      if (directb2s.isB2sProUnsupported()) {
        result.add(ValidationStateFactory.create(CODE_B2SPRO_UNSUPPORTED));
        if (findFirst) {
          return result;
        }
      }
    }

    // the B2S plugin of VPX 10.9 has no start mode
    if (isValidationEnabled(directb2s, CODE_NOT_RUN_AS_EXE) && (tableSettings == null || !tableSettings.isPluginUsed())) {
      boolean serverLaunchAsExe = serverSettings != null && serverSettings.getDefaultStartMode() == DirectB2ServerSettings.EXE_START_MODE;
      // when no tableSettings, use standard
      int tableLaunchAsExe = tableSettings != null ? tableSettings.getStartAsEXE() : 2;
      if (tableLaunchAsExe == 0 || tableLaunchAsExe == 2 && !serverLaunchAsExe) {
        result.add(ValidationStateFactory.create(CODE_NOT_RUN_AS_EXE));
        if (findFirst) {
          return result;
        }
      }
    }

    if (isValidationEnabled(directb2s, CODE_NO_SCOREVIEW_DMD)) {
      if (isScoreViewDmdMissing(directb2s)) {
        result.add(ValidationStateFactory.create(CODE_NO_SCOREVIEW_DMD));
        if (findFirst) {
          return result;
        }
      }
    }

    if (isValidationEnabled(directb2s, CODE_NO_VISIBLE_DMD)) {
      if (directb2s.isNoVisibleDmd()) {
        result.add(ValidationStateFactory.create(CODE_NO_VISIBLE_DMD));
        if (findFirst) {
          return result;
        }
      }
    }

    if (isValidationEnabled(directb2s, CODE_DMD_POSITION_ESTIMATED)) {
      if (directb2s.isDmdPositionEstimated()) {
        result.add(ValidationStateFactory.create(CODE_DMD_POSITION_ESTIMATED));
        if (findFirst) {
          return result;
        }
      }
    }

    // the DMD image is only shown on the score view
    if (isValidationEnabled(directb2s, CODE_NO_FULLDMD) && !directb2s.isDmdImageUnused()) {
      if (!directb2s.isDmdImageAvailable()) {
        result.add(ValidationStateFactory.create(CODE_NO_FULLDMD));
        if (findFirst) {
          return result;
        }
      }
    }

    if (isValidationEnabled(directb2s, CODE_WRONG_FULLDMD_RATIO) && !directb2s.isDmdImageUnused()) {
      if (directb2s.isDmdImageAvailable() && !directb2s.isFullDmd()) {
        result.add(ValidationStateFactory.create(CODE_WRONG_FULLDMD_RATIO));
        if (findFirst) {
          return result;
        }
      }
    }

    return result;
  }

  //---------------------------------------

  /**
   * @return true if the score view of VPX 10.9 does not show the DMD image together with the DMD: the B2S plugin shows
   * the image, but no DMD has been placed on it, or a DMD has been placed, but the Nixie plugin draws the score view
   * because of the renderer priorities. .B2SPro files are shown by the B2S Pro plugin, which
   * keeps its DMD positions in another file. Backglasses with score displays are for games without DMD (EM and
   * alphanumeric games), their DMD image is a score panel or artwork. For LCD tables and tables with their own layout, the
   * Nixie plugin is the right one.
   */
  public static boolean isScoreViewDmdMissing(@NonNull DirectB2SDetail directb2s) {
    boolean placed = directb2s.getDmdDisplays() > 0;
    boolean nixie = directb2s.isLcdTable() || directb2s.isNixieLayout();
    return (placed ? directb2s.isB2sScoreViewHidden() && !nixie : directb2s.isB2sScoreView()) && directb2s.isDmdImageAvailable()
        && directb2s.getNbScores() == 0 && !BackglassFileType.isB2SPro(directb2s.getFilename());
  }

  private boolean isValidationEnabled(@NonNull DirectB2SDetail directb2s, int code) {
    if (frontend.getIgnoredValidations().contains(code)) {
      return false;
    }
    if (ignoredValidationSettings.isIgnored(String.valueOf(code))) {
      return false;
    }

    //List<Integer> ignoredValidations = directb2s.getIgnoredValidations();
    //if (ignoredValidations != null && ignoredValidations.contains(code) ) {
    //  return false;
    //}

    return true;
  }


  @Override
  public void preferenceChanged(String propertyName, Object oldValue, Object newValue) {
    if (propertyName.equals(PreferenceNames.IGNORED_VALIDATION_SETTINGS)) {
      ignoredValidationSettings = preferencesService.getJsonPreference(PreferenceNames.IGNORED_VALIDATION_SETTINGS, IgnoredValidationSettings.class);
    }
  }

  @Override
  public void afterPropertiesSet() {
    preferencesService.addChangeListener(this);
    frontend = frontendService.getFrontend();
    this.preferenceChanged(PreferenceNames.SERVER_SETTINGS, null, null);
    this.preferenceChanged(PreferenceNames.IGNORED_VALIDATION_SETTINGS, null, null);
    LOG.info("{} initialization finished.", this.getClass().getSimpleName());
  }
}
