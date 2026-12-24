package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.vps.model.VpsTable;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.validation.*;
import de.mephisto.vpin.ui.tables.panels.BaseGameModel;
import de.mephisto.vpin.ui.tables.panels.BaseLoadingModel;

import static de.mephisto.vpin.ui.Studio.client;

public class GameRepresentationModel extends BaseLoadingModel<GameRepresentation, GameRepresentationModel> implements BaseGameModel {

  VpsTable vpsTable;

  GameEmulatorRepresentation gameEmulator;

  FrontendMediaRepresentation frontendMedia;

  public GameRepresentationModel(GameRepresentation game) {
    super(game);
  }

  public GameRepresentation getGame() {
    return getBean();
  }

  @Override     // BaseGameModel
  public int getGameId() {
    return bean.getId();
  }

  @Override
  public boolean sameBean(GameRepresentation other) {
    return bean.getId() == other.getId();
  }

  public FrontendMediaRepresentation getFrontendMedia() {
    if (frontendMedia == null) {
      frontendMedia = client.getFrontendService().getFrontendMedia(bean.getId());
    }
    return frontendMedia;
  }

  public VpsTable getVpsTable() {
    return vpsTable;
  }

  public GameEmulatorRepresentation getGameEmulator() {
    return gameEmulator;
  }

  /**
   * @return true if the media of the screen is not validated, for this table or by the frontend
   */
  static boolean isScreenIgnored(GameRepresentation game, VPinScreen screen) {
    int code = screen.getValidationCode();
    return game.getIgnoredValidations().contains(code)
        || client.getFrontendService().getFrontendCached().getIgnoredValidations().contains(code);
  }

  public String getStatusColor(VPinScreen screen, ValidationSettings validationSettings) {
    if (!MediaSupport.isSupported(bean)) {
      return ThemeColors.ICON_DISABLED;
    }
    FrontendMediaItemRepresentation defaultMediaItem = getFrontendMedia().getDefaultMediaItem(screen);
    ValidationProfile defaultProfile = validationSettings.getDefaultProfile();
    ValidationConfig config = defaultProfile.getOrCreateConfig(screen.getValidationCode());
    boolean ignored = isScreenIgnored(bean, screen);

    if (defaultMediaItem != null) {
      String mimeType = defaultMediaItem.getMimeType();
      if (mimeType.contains("audio")) {
        if (!ignored && !config.getMedia().equals(ValidatorMedia.audio)) {
          return ThemeColors.DANGER;
        }
      }
      else if (mimeType.contains("image")) {
        if (!ignored && !config.getMedia().equals(ValidatorMedia.image) && !config.getMedia().equals(ValidatorMedia.imageOrVideo)) {
          return ThemeColors.DANGER;
        }
      }
      else if (mimeType.contains("video")) {
        if (!ignored && !config.getMedia().equals(ValidatorMedia.video) && !config.getMedia().equals(ValidatorMedia.imageOrVideo)) {
          return ThemeColors.DANGER;
        }
      }

      if (!ignored && config.getOption().equals(ValidatorOption.empty)) {
        return ThemeColors.DANGER;
      }
    }
    else {
      if (!ignored) {
        if (config.getOption().equals(ValidatorOption.empty)) {
          return ThemeColors.ICON_DISABLED;
        }
        else if (config.getOption().equals(ValidatorOption.optional)) {
          return ThemeColors.ICON_DISABLED;
        }
        else if (config.getOption().equals(ValidatorOption.mandatory)) {
          return ThemeColors.DANGER;
        }
      }
    }

    return ThemeColors.WHITE;
  }

  @Override
  public String getName() {
    return bean.getGameDisplayName();
  }

  @Override
  public void load() {
    this.frontendMedia = null;
    if (bean != null) {
      this.vpsTable = client.getVpsService().getTableById(bean.getExtTableId());
      this.gameEmulator = client.getEmulatorService().getGameEmulator(bean.getEmulatorId());
    }
  }
}