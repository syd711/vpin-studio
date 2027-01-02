package de.mephisto.vpin.ui.backglassmanager;

import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDetail;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.validation.BackglassValidationCode;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.ui.tables.panels.BaseGameModel;
import de.mephisto.vpin.ui.tables.panels.BaseLoadingModel;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;

import static de.mephisto.vpin.ui.Studio.client;

public class DirectB2SModel extends BaseLoadingModel<DirectB2S, DirectB2SModel> implements BaseGameModel {
  private final static Logger LOG = LoggerFactory.getLogger(DirectB2SModel.class);

  // not null when loaded
  private DirectB2SDetail backglassDetail;

  // display name of the matching table, null when no table matches (resolved in load())
  private String gameDisplayName;
  private String gameFileName;

  public DirectB2SModel(DirectB2S backglass) {
    super(backglass);
  }

  @Override
  public void load() {
    this.backglassDetail = client.getBackglassServiceClient().getDirectB2SDetail(bean.getEmulatorId(), bean.getVersion(0), bean.getGameId());
    GameRepresentation game = bean.getGameId() > 0 ? client.getGameService().getGameCached(bean.getGameId()) : null;
    this.gameDisplayName = game != null ? game.getGameDisplayName() : null;
    this.gameFileName = game != null ? game.getGameFileName() : null;
  }

  /**
   * The (vpx) file name of the matching table, null if no table matches or the model is not loaded yet.
   */
  public String getGameFileName() {
    return bean.getGameId() > 0 ? gameFileName : null;
  }

  /**
   * The display name of the matching table, null if no table matches or the model is not loaded yet.
   */
  public String getGameDisplayName() {
    return bean.getGameId() > 0 ? gameDisplayName : null;
  }

  public DirectB2S getBacklass() {
    return getBean();
  }

  @Override
  public boolean sameBean(DirectB2S other) {
    return bean.getEmulatorId() == other.getEmulatorId() && Strings.CI.equals(bean.getFileName(), other.getFileName());
  }

  public boolean sameBean(int emulatorId, String fileName) {
    return bean.getEmulatorId() == emulatorId && Strings.CI.equals(bean.getFileName(), fileName);
  }

  @Override
  public String getName() {
    return bean.getName();
  }

  public int getEmulatorId() {
    return bean.getEmulatorId();
  }

  @Override     // BaseGameModel
  public int getGameId() {
    return bean.getGameId();
  }

  public String getFileName() {
    return bean.getFileName();
  }

  public int getHideGrill() {
    return backglassDetail != null ? backglassDetail.getHideGrill() : 0;
  }

  public boolean isHideB2SDMD() {
    return backglassDetail != null ? backglassDetail.isHideB2SDMD() : false;
  }

  public boolean isHideBackglass() {
    return backglassDetail != null ? backglassDetail.isHideBackglass() : false;
  }

  public int getHideDMD() {
    return backglassDetail != null ? backglassDetail.getHideDMD() : 0;
  }

  public boolean hasDmd() {
    return backglassDetail != null ? backglassDetail.isDmdImageAvailable() : false;
  }

  public boolean isFullDmd() {
    return backglassDetail != null ? backglassDetail.isFullDmd() : false;
  }

  public int getDmdWidth() {
    return backglassDetail != null ? backglassDetail.getDmdWidth() : 0;
  }

  public int getDmdHeight() {
    return backglassDetail != null ? backglassDetail.getDmdHeight() : 0;
  }

  public int getGrillHeight() {
    return backglassDetail != null ? backglassDetail.getGrillHeight() : 0;
  }

  /** the Nixie plugin of VPX 10.9 should draw the ScoreView, but the backglass hides its layout */
  public boolean isNixieLayoutHidden() {
    return backglassDetail != null && backglassDetail.isB2sScoreView() && (backglassDetail.isNixieLayout() || backglassDetail.isLcdTable());
  }

  public boolean isDmdPositionUncertain() {
    return backglassDetail != null && backglassDetail.isDmdPositionUncertain();
  }

  public boolean isNixieLayout() {
    return backglassDetail != null && backglassDetail.isNixieLayout();
  }

  public int getNbScores() {
    return backglassDetail != null ? backglassDetail.getNbScores() : 0;
  }

  public String getResPath() {
    return backglassDetail != null ? backglassDetail.getResPath() : null;
  }

  public String getFramePath() {
    return backglassDetail != null ? backglassDetail.getFramePath() : null;
  }

  //---------------------------------------

  public int getValidationCode() {
    ValidationState validationState = null;
    if (backglassDetail != null && !backglassDetail.getValidations().isEmpty()) {
      validationState = backglassDetail.getValidations().getFirst();
    }
    return validationState != null ? validationState.getCode() : -1;
  }

  public boolean isGameAvailable() {
    return backglassDetail == null ? false : 
      !ValidationState.contains(backglassDetail.getValidations(), BackglassValidationCode.CODE_NO_GAME);
  }

  public boolean hasWrongFullDMDRatioError() {
    return backglassDetail == null ? false : 
      ValidationState.contains(backglassDetail.getValidations(), BackglassValidationCode.CODE_WRONG_FULLDMD_RATIO);
  }

  //---------------------------------------

  @Override
  public boolean equals(Object object) {
    if (this == object) return true;
    if (object == null || getClass() != object.getClass()) return false;
    if (!super.equals(object)) return false;
    DirectB2SModel that = (DirectB2SModel) object;
    return Objects.equals(backglassDetail, that.backglassDetail);
  }

  @Override
  public int hashCode() {
    return Objects.hash(super.hashCode(), backglassDetail);
  }
}
