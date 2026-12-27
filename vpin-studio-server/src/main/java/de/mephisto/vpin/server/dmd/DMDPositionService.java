package de.mephisto.vpin.server.dmd;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDataScore;
import de.mephisto.vpin.restclient.directb2s.DirectB2sScreenRes;
import de.mephisto.vpin.restclient.dmd.*;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.vpinmame.VPinMameOptions;
import de.mephisto.vpin.restclient.preferences.ServerSettings;
import de.mephisto.vpin.server.directb2s.BackglassService;
import de.mephisto.vpin.server.frontend.VPinScreenService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.games.GameService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.preferences.PreferencesService;
import de.mephisto.vpin.server.system.DefaultPictureService;

import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class DMDPositionService {
  private final static Logger LOG = LoggerFactory.getLogger(DMDPositionService.class);


  @Autowired
  private GameService gameService;
  @Autowired
  private BackglassService backglassService;
  @Autowired
  private VPinMameService vPinMameService;
  @Autowired
  private VPinScreenService screenService;
  @Autowired
  private PreferencesService preferenceService;
  @Autowired
  private GameLifecycleService gameLifecycleService;
  @Autowired
  private DefaultPictureService defaultPictureService;
  @Autowired
  private DMDDeviceIniService dmdDeviceIniService;

  public DMDInfo getDMDInfo(int gameId) {
    Game game = getGame(gameId);
    String rom = dmdDeviceIniService.getRom(game);
    String storeName = dmdDeviceIniService.getStoreName(game);

    DMDInfo dmdinfo = new DMDInfo();
    dmdinfo.setGameId(game.getId());
    dmdinfo.setGameRom(rom);
    dmdinfo.setDmdStoreName(storeName);

    DMDType type = null;
    if (useExternalDmd(rom)) {
      // leave undertermined
    }
    else if (isShowDmd(rom)) {
      type = DMDType.VpinMAMEDMD;
    }
    else {
      type = DMDType.NoDMD;
    }
    return loadDMDInfo(dmdinfo, game, type);
  }

  public DMDInfo switchDMDInfo(DMDInfo dmdinfo, DMDType type) {
    Game game = getGame(dmdinfo.getGameId());
    return loadDMDInfo(dmdinfo, game, type);
  }

  /**
   * Reset the DMD zones to the positions stored in the backglass
   * Works only for Alphanumeric zones
   */
  public DMDInfo resetToScores(DMDInfo dmdinfo) {
    if (DMDType.AlphaNumericDMD.equals(dmdinfo.getDMDType())) {
      Game game = getGame(dmdinfo.getGameId());
      List<FrontendPlayerDisplay> screenResDisplays = screenService.getScreenResDisplays(game);
      List<DMDInfoZone> alphaNumZones = getAlphaNumericScores(game, screenResDisplays);
      dmdinfo.setZones(alphaNumZones);

      // then add screen information, must be done after x,y are set
      for (DMDInfoZone zone : dmdinfo.getZones()) {
        fillScreenInfo(zone, screenResDisplays);
      }
    }
    return dmdinfo;
  }

  private DMDInfo loadDMDInfo(DMDInfo dmdinfo, Game game, DMDType type) {
    List<FrontendPlayerDisplay> screenResDisplays = screenService.getScreenResDisplays(game);

    DMDInfoZone mainZone = new DMDInfoZone();
    List<DMDInfoZone> alphaNumZones = getAlphaNumericScores(game, screenResDisplays);

    DmdDeviceIni ini = dmdDeviceIniService.load(game.getEmulator());
    boolean forceAspectRatio = false;
    if (type == null || type.equals(DMDType.VirtualDMD) || type.equals(DMDType.AlphaNumericDMD)) {
      if (ini != null) {

        // now determine type if not set
        if (type == null) {
          String section = dmdinfo.getDmdStoreName();
          Boolean virtualDmdEnabled = ini.getBoolean(section, "virtualdmd enabled");
          if (virtualDmdEnabled == null) {
            virtualDmdEnabled = ini.getBoolean("virtualdmd", "enabled");
          }
          boolean alphaNumericEnabled = ini.getBoolean(section, "alphanumeric enabled", ini.getBoolean("alphanumeric", "enabled", false));
          // both are enabled by default, dmdext only uses the alphanumeric display for tables with scores
          type = alphaNumericEnabled && !alphaNumZones.isEmpty() ? DMDType.AlphaNumericDMD :
              virtualDmdEnabled == null? DMDType.VpinMAMEDMD: 
              virtualDmdEnabled ? DMDType.VirtualDMD : DMDType.NoDMD;
        }

        fillDMDInfoFromIni(dmdinfo, mainZone, alphaNumZones, ini, type);
        // like in dmdext, the position of the table in the ini wins over the registry
        if (!dmdinfo.isLocallySaved() && !type.equals(DMDType.AlphaNumericDMD) && dmdDeviceIniService.isUseRegistry(ini)) {
          fillDMDInfoFromRegistry(dmdinfo, mainZone, dmdinfo.getDmdStoreName());
        }
        forceAspectRatio = !ini.getBoolean("virtualdmd", "ignorear", false);
      }
      else {
        type = DMDType.VpinMAMEDMD;
      }
    }

    if (type.equals(DMDType.VpinMAMEDMD)) {
      fillDMDInfoFromRegistry(dmdinfo, mainZone, dmdinfo.getGameRom());
    }

    // set the type
    dmdinfo.setDMDType(type);

    // for mono zone DMD 
    if (type.equals(DMDType.VirtualDMD) || type.equals(DMDType.VpinMAMEDMD)) {
      // ensure minimum dimension
      if (mainZone.getWidth() == 0) {
        mainZone.setWidth(100);
      }
      if (mainZone.getHeight() == 0) {
        mainZone.setHeight(mainZone.getWidth() / 4);
      }

      // if Force AspectRatio is selected, select current ratio
      dmdinfo.setForceAspectRatio(forceAspectRatio);
      DMDAspectRatio aspectRatio = DMDAspectRatio.ratioOff;
      if (forceAspectRatio) {
        double ratio = (double) mainZone.getWidth() / mainZone.getHeight();
        for (DMDAspectRatio ar : List.of(DMDAspectRatio.ratio3x1, DMDAspectRatio.ratio4x1, DMDAspectRatio.ratio8x1)) {
          // if existing dmd size ratio is close to a standard AR, activate the checkbox
          if (ar.isKeepRatio() && Math.abs(ratio - ar.getValue()) < 0.01) {
            aspectRatio = ar;
          }
        }
        dmdinfo.setAspectRatio(aspectRatio);
      }
      // enforce aspect ratio if selected
      mainZone.adjustAspectRatio(aspectRatio);

      dmdinfo.setZones(Collections.singletonList(mainZone));
    }
    if (type.equals(DMDType.AlphaNumericDMD)) {
      dmdinfo.setZones(alphaNumZones);
    }

    // then add screen information, must be done after x,y are set
    for (DMDInfoZone zone : dmdinfo.getZones()) {
      fillScreenInfo(zone, screenResDisplays);
    }

    // check presence of fullDmd screen
    FrontendPlayerDisplay fulldmdDisplay = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, VPinScreen.Menu);
    dmdinfo.setSupportFullDmd(fulldmdDisplay != null);

    dmdinfo.setSupportExtDmd(ini != null);

    dmdinfo.setSupportAlphaNumericDmd(alphaNumZones != null && alphaNumZones.size() > 0);

    // load the preference on how to save dmd disablement
    ServerSettings serverSettings = preferenceService.getJsonPreference(PreferenceNames.SERVER_SETTINGS);
    dmdinfo.setDisableViaIni(serverSettings.isDisableDmdViaIni());
    dmdinfo.setDisableInVpinMame(serverSettings.isDisableDmdInMame());
    dmdinfo.setDisableBackglassScores(serverSettings.isDisableBackglassScore());

    return dmdinfo;
  }

  private List<DMDInfoZone> getAlphaNumericScores(Game game, List<FrontendPlayerDisplay> screenResDisplays) {
    List<DMDInfoZone> alphaNumZones = new ArrayList<>();

    // load alphanumeric scores
    DirectB2SData data = backglassService.getDirectB2SData(game);
    if (data != null && data.getNbScores() > 0) {
      DirectB2sScreenRes screenres = backglassService.getScreenRes(game, false);
      if (screenres != null) {
        for (DirectB2SDataScore score : data.getScores()) {
          VPinScreen screen = VPinScreen.BackGlass;
          double imageWidth = data.getBackgroundWidth();
          double imageHeight = data.getBackgroundHeight();

          if ("DMD".equalsIgnoreCase(score.getParent())) {
            screen = VPinScreen.Menu;
            imageWidth = data.getDmdWidth();
            imageHeight = data.getDmdHeight();
          }

          // DMD not supported =, bring all scores on backglass
          FrontendPlayerDisplay dmdDisplay = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, screen);
          // DMD not supported =, bring all scores on backglass
          if (dmdDisplay == null) {
            screen = VPinScreen.BackGlass;
            dmdDisplay = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, screen);
          }

          double x = VPinScreen.Menu.equals(screen) ? screenres.getDmdMinX() : screenres.getBackglassMinX();
          double y = VPinScreen.Menu.equals(screen) ? screenres.getDmdMinY() : screenres.getBackglassMinY();

          double ratioX = VPinScreen.Menu.equals(screen) ? screenres.getDmdWidth() : screenres.getBackglassWidth();
          ratioX /= imageWidth;
          double ratioY = VPinScreen.Menu.equals(screen) ? screenres.getDmdHeight() : screenres.getBackglassHeight();
          ratioY /= imageHeight;

          DMDInfoZone zone = new DMDInfoZone(screen, (int) (score.getX() * ratioX + x), (int) (score.getY() * ratioY + y),
              (int) (score.getWidth() * ratioX), (int) (score.getHeight() * ratioY));
          alphaNumZones.add(zone);
        }
      }
    }
    return alphaNumZones;
  }

  private void fillDMDInfoFromRegistry(DMDInfo dmdinfo, DMDInfoZone zone, @Nullable String name) {
    if (!StringUtils.isBlank(name)) {
      dmdinfo.setUseRegistry(true);
      boolean existInRegistry = vPinMameService.fillDmdPosition(name, zone);
      dmdinfo.setLocallySaved(existInRegistry);
    }
  }

  private void fillDMDInfoFromIni(DMDInfo info, DMDInfoZone main, List<DMDInfoZone> alphaNumZones, DmdDeviceIni ini, DMDType type) {
    String section = info.getDmdStoreName();
    info.setUseRegistry(false);
    info.setLocallySaved(DMDType.AlphaNumericDMD.equals(type) ?
        ini.contains(section, "alphanumeric pos.0.left") : dmdDeviceIniService.hasPosition(ini, section));

    dmdDeviceIniService.fillPosition(ini, section, main);

    // scaling options, only the table specific ones, null when not set
    info.setScaleToHd(ini.getBoolean(section, "scaletohd"));
    info.setScalerMode(ini.get(section, "scalermode"));

    // load alphanumeric scores if any
    int pos = 0;
    for (DMDInfoZone zone : alphaNumZones) {
      String prefix = "alphanumeric pos." + pos + ".";
      zone.setX(ini.getInt(section, prefix + "left", zone.getX()));
      zone.setY(ini.getInt(section, prefix + "top", zone.getY()));
      zone.setHeight(ini.getInt(section, prefix + "height", zone.getHeight()));
      // width is not used in dmddevice.ini but persisted by studio
      zone.setWidth(ini.getInt(section, prefix + "width", zone.getWidth()));
      pos++;
    }
  }

  private void fillScreenInfo(DMDInfoZone dmdinfo, List<FrontendPlayerDisplay> screenResDisplays) {
    // determine on which screen the DMD is positionned onto
    boolean ondisplay = false;
    for (FrontendPlayerDisplay display : screenResDisplays) {
      if (display.contains(dmdinfo.getCenterX(), dmdinfo.getCenterY())) {
        fillScreenInfo(dmdinfo, display);
        ondisplay = true;
        break;
      }
    }

    FrontendPlayerDisplay bgDisplay = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, VPinScreen.BackGlass);
    if (!ondisplay && bgDisplay != null) {
      fillScreenInfo(dmdinfo, bgDisplay);
      //FIXME dmdinfo.centerOnScreen();
      //setX(getScreenWidth() / 2 - getWidth() / 2);
      //setY(getScreenHeight() / 2 - getHeight() / 2);
    }
  }

  private void fillScreenInfo(DMDInfoZone dmdinfo, FrontendPlayerDisplay display) {

    dmdinfo.setOnScreen(display.getScreen());

    dmdinfo.setX(dmdinfo.getX() - display.getMinX());
    dmdinfo.setY(dmdinfo.getY() - display.getMinY());

    reposition(dmdinfo, display.getWidth(), display.getHeight());
  }

  private void reposition(DMDInfoZone dmdinfo, int screenWidth, int screenHeight) {
    // optionally reposition the dmd within the bound of the new screen
    // mind dmdinfo coordinates are relatives so no need to consider x,y of the screen 
    if (dmdinfo.getX() < 0) {
      dmdinfo.setX(0);
    }
    if (dmdinfo.getX() + dmdinfo.getWidth() >= screenWidth) {
      if (screenWidth < dmdinfo.getWidth()) {
        dmdinfo.setWidth(screenWidth);
      }
      dmdinfo.setX(screenWidth - dmdinfo.getWidth());
    }

    if (dmdinfo.getY() < 0) {
      dmdinfo.setY(0);
    }
    if (dmdinfo.getY() + dmdinfo.getHeight() >= screenHeight) {
      if (screenHeight < dmdinfo.getHeight()) {
        dmdinfo.setHeight(screenHeight);
      }
      dmdinfo.setY(screenHeight - dmdinfo.getHeight());
    }
  }

  //------------------------------------
  // MOVE AND POSITION

  public DMDInfoZone moveDMDInfo(int gameId, DMDInfoZone dmdinfo, VPinScreen targetScreen) {
    Game game = getGame(gameId);

    List<FrontendPlayerDisplay> screenResDisplays = screenService.getScreenResDisplays(game);

    // Reposition DMD relative to upper left corner of the backglass screen
    //FrontendPlayerDisplay display = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, dmdinfo.getOnScreen());

    // now position on the new target screen
    if (targetScreen != null) {
      dmdinfo.setOnScreen(targetScreen);
      FrontendPlayerDisplay display = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, targetScreen);
      //DirectB2sScreenRes screenres = backglassService.getScreenRes(game, false);
      if (display != null) {
        reposition(dmdinfo, display.getWidth(), display.getHeight());
      }
    }
    return dmdinfo;
  }

  public DMDInfoZone autoPositionDMDInfo(int gameId, DMDInfoZone dmdinfo) {
    Game game = getGame(gameId);
    List<FrontendPlayerDisplay> screenResDisplays = screenService.getScreenResDisplays(game);
    //DirectB2sScreenRes screenres = backglassService.getScreenRes(game, false);

    FrontendPlayerDisplay display = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, dmdinfo.getOnScreen());
    if (display != null) {
      double factorX = display.getWidth(), factorY = display.getHeight();

      byte[] image = defaultPictureService.getPicture(game, dmdinfo.getOnScreen());

      if (image != null) {
        try {
          BufferedImage buffered = ImageIO.read(new ByteArrayInputStream(image));
          // null if the format is not supported
          List<Integer> position = buffered != null ? new DMDPositionDetector().processImage(buffered) : null;
          if (position != null && position.size() == 4) {
            // coordinates are in pixels, transform in screen coordinate
            factorX /= buffered.getWidth();
            factorY /= buffered.getHeight();
            dmdinfo.setX((int) (position.getFirst() * factorX + dmdinfo.getMargin()));
            dmdinfo.setY((int) (position.get(1) * factorY + dmdinfo.getMargin()));
            dmdinfo.setWidth((int) ((position.get(2) - position.getFirst()) * factorX - 2 * dmdinfo.getMargin()));
            dmdinfo.setHeight((int) ((position.get(3) - position.get(1)) * factorY - 2 * dmdinfo.getMargin()));
          }
        }
        catch (IOException ioe) {
          LOG.error("cannot generate image from dmd base64 data", ioe);
        }
      }
    }

    // enforce aspect ratio if selected
    //dmdinfo.adjustAspectRatio();
    return dmdinfo;
  }

  //------------------------------------
  // SAVE

  public boolean saveDMDInfo(DMDInfo dmdinfo) {
    Game game = getGame(dmdinfo.getGameId());
    String rom = dmdDeviceIniService.getRom(game);
    String storeName = dmdDeviceIniService.getStoreName(game);

    dmdinfo.setDmdStoreName(storeName);

    List<FrontendPlayerDisplay> screenResDisplays = screenService.getScreenResDisplays(game);
    //DirectB2sScreenRes screenres = backglassService.getScreenRes(game, false);
    //screenService.addDeviceOffsets(screenres);

    for (DMDInfoZone zone : dmdinfo.getZones()) {
      // enforce aspect ratio
      //zone.adjustAspectRatio(dmdinfo.getAspectRatio());

      // Reposition DMD relative to upper left corner of the backglass screen
      FrontendPlayerDisplay display = FrontendPlayerDisplay.valueOfScreen(screenResDisplays, zone.getOnScreen());
      if (display != null) {
        zone.setX(zone.getX() + display.getMinX());
        zone.setY(zone.getY() + display.getMinY());
      }

      // round to int all number
      zone.setX(Math.round(zone.getX()));
      zone.setY(Math.round(zone.getY()));
      zone.setWidth(Math.round(zone.getWidth()));
      zone.setHeight(Math.round(zone.getHeight()));
    }

    //----------
    // Case of NO DMD
    if (dmdinfo.getDMDType().equals(DMDType.NoDMD)) {
      boolean disabled = dmdinfo.isDisableViaIni() && dmdDeviceIniService.disableDMDInIni(game);
      if (dmdinfo.isDisableInVpinMame() && rom != null) {
        setMameOptions(rom, false, false);
        disabled = true;
      }
      checkSaved(disabled);

      // reactivate scores if they were disabled
      showBackglassScores(game);

      // also persist preference for next dmd
      try {
        ServerSettings serverSettings = preferenceService.getJsonPreference(PreferenceNames.SERVER_SETTINGS);
        serverSettings.setDisableDmdViaIni(dmdinfo.isDisableViaIni());
        serverSettings.setDisableDmdInMame(dmdinfo.isDisableInVpinMame());
        preferenceService.savePreference(serverSettings);
      }
      catch (Exception e) {
        LOG.error("Cannot save server preference for disable options, exception ignored : {}", e.getMessage());
      }

      return true;
    }
    //----------
    // Case of PinMAME DMD
    else if (dmdinfo.getDMDType().equals(DMDType.VpinMAMEDMD)) {
      DMDInfoZone mainZone = getMainZone(dmdinfo);
      checkSaved(rom != null && mainZone != null);
      setMameOptions(rom, true, false);
      showBackglassScores(game);

      // then save positions in registry
      return vPinMameService.saveDmdPosition(rom, mainZone);
    }
    //----------
    // case of VirtualDMD
    else if (dmdinfo.getDMDType().equals(DMDType.VirtualDMD)) {
      DmdDeviceIni ini = dmdDeviceIniService.load(game.getEmulator());
      DMDInfoZone mainZone = getMainZone(dmdinfo);
      checkSaved(ini != null && mainZone != null && (dmdDeviceIniService.isUseRegistry(ini) ?
          dmdDeviceIniService.saveDMDInfoInRegistry(game, dmdinfo, mainZone) :
          dmdDeviceIniService.saveVirtualDMDInfoInIni(game, dmdinfo, mainZone, dmdinfo.isLocallySaved())));

      // only use the external DMD if it is configured
      setMameOptions(rom, false, true);
      showBackglassScores(game);
      return true;
    }
    //----------
    // case of AlphaNumericDMD
    else if (dmdinfo.getDMDType().equals(DMDType.AlphaNumericDMD)) {
      checkSaved(dmdDeviceIniService.saveAlphaNumericDMDInfoInIni(game, dmdinfo));

      // update scores in backglass
      backglassService.upddateScoresDisplayState(game, dmdinfo.isDisableBackglassScores());

      // also persist preference for next dmd
      try {
        ServerSettings serverSettings = preferenceService.getJsonPreference(PreferenceNames.SERVER_SETTINGS);
        serverSettings.setDisableBackglassScore(dmdinfo.isDisableBackglassScores());
        preferenceService.savePreference(serverSettings);
      }
      catch (Exception e) {
        LOG.error("Cannot save server preference for disable options, exception ignored : {}", e.getMessage());
      }

      setMameOptions(rom, false, true);
      return true;
    }
    else {
      throw new RuntimeException("DMD Type " + dmdinfo.getDMDType() + " not supported");
    }
  }

  /**
   * Fails the request instead of reporting success, so that the user sees that the position was not stored.
   */
  private void checkSaved(boolean saved) {
    if (!saved) {
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, ServerMessages.msg("dmd.error.not_saved"));
    }
  }

  /**
   * Shows the backglass scores again that were hidden for the alphanumeric DMD. The backglass is only rewritten if there are hidden ones.
   */
  private void showBackglassScores(@NonNull Game game) {
    DirectB2SData data = backglassService.getDirectB2SData(game);
    if (data != null && data.getNbScores() > 0 && data.getScores().stream().anyMatch(s -> s.getDisplayState() != 0)) {
      backglassService.upddateScoresDisplayState(game, false);
    }
  }

  private DMDInfoZone getMainZone(DMDInfo dmdinfo) {
    List<DMDInfoZone> zones = dmdinfo.getZones();
    return zones.size() > 0 ? zones.getFirst() : null;
  }


  //------------------------------------
  // Utilities

  @NonNull
  private Game getGame(int gameId) {
    Game game = gameService.getGame(gameId);
    if (game == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No game found for id " + gameId);
    }
    return game;
  }

  private boolean isShowDmd(String rom) {
    return rom != null ? vPinMameService.getOptions(rom).isShowDmd() : false;
  }

  private boolean useExternalDmd(String rom) {
    return rom != null ? vPinMameService.getOptions(rom).isUseExternalDmd() : true;
  }

  private void setMameOptions(String rom, boolean showDmd, boolean useExternalDmd) {
    if (rom != null) {
      VPinMameOptions options = vPinMameService.getOptions(rom);
      options.setShowDmd(showDmd);
      options.setUseExternalDmd(useExternalDmd);
      vPinMameService.saveOptions(options);
      gameLifecycleService.notifyGameAssetsChanged(AssetType.DMD_PACK, rom);
    }
  }
}
