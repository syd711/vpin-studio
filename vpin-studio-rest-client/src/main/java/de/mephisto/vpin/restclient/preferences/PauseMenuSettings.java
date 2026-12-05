package de.mephisto.vpin.restclient.preferences;

import de.mephisto.vpin.restclient.JsonSettings;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.VPinScreen;

import java.util.ArrayList;
import java.util.List;

public class PauseMenuSettings extends JsonSettings {
  private boolean useOverlayKey;
  private int inputDebounceMs = 0;
  private VPinScreen tutorialsScreen = VPinScreen.Topper;
  private boolean tutorialsOnScreen = false;
  private int tutorialMarginLeft = 0;
  private int tutorialMarginTop = 0;
  private int tutorialsRotation = 0;
  private boolean tutorialFullscreen = true;
  private boolean pressPause = true;
  private boolean alwaysTakeScreenshot = false;

  private boolean autoScale = true;
  private boolean apronMode = false;
  private int stageOffsetX = 0;
  private int stageOffsetY = 0;
  private boolean multiScreenUser = false;
  private boolean includeDmdFrame = false;
  private List<Integer> multiScreenIds = new ArrayList<>(List.of(1));

  private int testDuration = 8;
  private int testGameId = -1;
  private int unpauseDelay = 1000;
  private int scaling = 0;

  //default is 90 degree rotation
  private int rotation = 90;

  private boolean showIscoredScores = true;
  private boolean showManiaScores = true;
  private boolean showWovpScores = true;
  private boolean showTutorials = true;
  private boolean showTodos = false;
  private boolean showAchievements = true;
  private boolean showRules = true;
  private boolean showInfoCard = true;
  private boolean showPlayerSwitcher = true;


  private int visibleItemCount = 3;

  private String pauseButton;
  private String startButton;
  private String leftButton;
  private String rightButton;
  private String overlayButton;
  private String screenshotButton;
  private String resetButton;
  private String recordingButton;
  private String vrToggleButton;
  private String playerSwitchButton;
  private String inputFilterList;

  //action keys that only trigger when pressed twice within doublePressIntervalMs
  private boolean pauseButtonDoublePress;
  private boolean overlayButtonDoublePress;
  private boolean screenshotButtonDoublePress;
  private boolean resetButtonDoublePress;
  private boolean recordingButtonDoublePress;
  private boolean vrToggleButtonDoublePress;
  private boolean playerSwitchButtonDoublePress;
  private int doublePressIntervalMs = 250;

  public boolean isPauseButtonDoublePress() {
    return pauseButtonDoublePress;
  }

  public void setPauseButtonDoublePress(boolean pauseButtonDoublePress) {
    this.pauseButtonDoublePress = pauseButtonDoublePress;
  }

  public boolean isOverlayButtonDoublePress() {
    return overlayButtonDoublePress;
  }

  public void setOverlayButtonDoublePress(boolean overlayButtonDoublePress) {
    this.overlayButtonDoublePress = overlayButtonDoublePress;
  }

  public boolean isScreenshotButtonDoublePress() {
    return screenshotButtonDoublePress;
  }

  public void setScreenshotButtonDoublePress(boolean screenshotButtonDoublePress) {
    this.screenshotButtonDoublePress = screenshotButtonDoublePress;
  }

  public boolean isResetButtonDoublePress() {
    return resetButtonDoublePress;
  }

  public void setResetButtonDoublePress(boolean resetButtonDoublePress) {
    this.resetButtonDoublePress = resetButtonDoublePress;
  }

  public boolean isRecordingButtonDoublePress() {
    return recordingButtonDoublePress;
  }

  public void setRecordingButtonDoublePress(boolean recordingButtonDoublePress) {
    this.recordingButtonDoublePress = recordingButtonDoublePress;
  }

  public boolean isVrToggleButtonDoublePress() {
    return vrToggleButtonDoublePress;
  }

  public void setVrToggleButtonDoublePress(boolean vrToggleButtonDoublePress) {
    this.vrToggleButtonDoublePress = vrToggleButtonDoublePress;
  }

  public String getPlayerSwitchButton() {
    return playerSwitchButton;
  }

  public void setPlayerSwitchButton(String playerSwitchButton) {
    this.playerSwitchButton = playerSwitchButton;
  }

  public boolean isPlayerSwitchButtonDoublePress() {
    return playerSwitchButtonDoublePress;
  }

  public void setPlayerSwitchButtonDoublePress(boolean playerSwitchButtonDoublePress) {
    this.playerSwitchButtonDoublePress = playerSwitchButtonDoublePress;
  }

  /**
   * Pause menu entry to switch the active player, only shown with two or more players.
   */
  public boolean isShowPlayerSwitcher() {
    return showPlayerSwitcher;
  }

  public void setShowPlayerSwitcher(boolean showPlayerSwitcher) {
    this.showPlayerSwitcher = showPlayerSwitcher;
  }

  public int getDoublePressIntervalMs() {
    return doublePressIntervalMs;
  }

  public void setDoublePressIntervalMs(int doublePressIntervalMs) {
    this.doublePressIntervalMs = doublePressIntervalMs;
  }

  public boolean isAutoScale() {
    return autoScale;
  }

  public void setAutoScale(boolean autoScale) {
    this.autoScale = autoScale;
  }

  public boolean isTutorialFullscreen() {
    return tutorialFullscreen;
  }

  public void setTutorialFullscreen(boolean tutorialFullscreen) {
    this.tutorialFullscreen = tutorialFullscreen;
  }

  public int getVisibleItemCount() {
    return visibleItemCount;
  }

  public void setVisibleItemCount(int visibleItemCount) {
    this.visibleItemCount = visibleItemCount;
  }

  public boolean isShowRules() {
    return showRules;
  }

  public void setShowRules(boolean showRules) {
    this.showRules = showRules;
  }

  public boolean isShowInfoCard() {
    return showInfoCard;
  }

  public void setShowInfoCard(boolean showInfoCard) {
    this.showInfoCard = showInfoCard;
  }

  public boolean isShowAchievements() {
    return showAchievements;
  }

  public void setShowAchievements(boolean showAchievements) {
    this.showAchievements = showAchievements;
  }

  public boolean isShowTodos() {
    return showTodos;
  }

  public void setShowTodos(boolean showTodos) {
    this.showTodos = showTodos;
  }

  public boolean isAlwaysTakeScreenshot() {
    return alwaysTakeScreenshot;
  }

  public void setAlwaysTakeScreenshot(boolean alwaysTakeScreenshot) {
    this.alwaysTakeScreenshot = alwaysTakeScreenshot;
  }

  public int getScaling() {
    return scaling;
  }

  public void setScaling(int scaling) {
    this.scaling = scaling;
  }

  public boolean isApronMode() {
    return apronMode;
  }

  public void setApronMode(boolean apronMode) {
    this.apronMode = apronMode;
  }

  public int getStageOffsetX() {
    return stageOffsetX;
  }

  public void setStageOffsetX(int stageOffsetX) {
    this.stageOffsetX = stageOffsetX;
  }

  public int getStageOffsetY() {
    return stageOffsetY;
  }

  public void setStageOffsetY(int stageOffsetY) {
    this.stageOffsetY = stageOffsetY;
  }

  public int getTutorialMarginLeft() {
    return tutorialMarginLeft;
  }

  public void setTutorialMarginLeft(int tutorialMarginLeft) {
    this.tutorialMarginLeft = tutorialMarginLeft;
  }

  public int getTutorialMarginTop() {
    return tutorialMarginTop;
  }

  public void setTutorialMarginTop(int tutorialMarginTop) {
    this.tutorialMarginTop = tutorialMarginTop;
  }

  public int getTutorialsRotation() {
    return tutorialsRotation;
  }

  public void setTutorialsRotation(int tutorialsRotation) {
    this.tutorialsRotation = tutorialsRotation;
  }

  public boolean isMultiScreenUser() {
    return multiScreenUser;
  }

  public void setMultiScreenUser(boolean multiScreenUser) {
    this.multiScreenUser = multiScreenUser;
  }

  public List<Integer> getMultiScreenIds() {
    return multiScreenIds;
  }

  public void setMultiScreenIds(List<Integer> multiScreenIds) {
    this.multiScreenIds = multiScreenIds;
  }

  public boolean isIncludeDmdFrame() {
    return includeDmdFrame;
  }

  public void setIncludeDmdFrame(boolean includeDmdFrame) {
    this.includeDmdFrame = includeDmdFrame;
  }

  public boolean isPressPause() {
    return pressPause;
  }

  public void setPressPause(boolean pressPause) {
    this.pressPause = pressPause;
  }

  public boolean isTutorialsOnScreen() {
    return tutorialsOnScreen;
  }

  public void setTutorialsOnScreen(boolean tutorialsOnScreen) {
    this.tutorialsOnScreen = tutorialsOnScreen;
  }

  public int getRotation() {
    return rotation;
  }

  public void setRotation(int rotation) {
    this.rotation = rotation;
  }

  public boolean isShowWovpScores() {
    return showWovpScores;
  }

  public void setShowWovpScores(boolean showWovpScores) {
    this.showWovpScores = showWovpScores;
  }

  public boolean isShowTutorials() {
    return showTutorials;
  }

  public void setShowTutorials(boolean showTutorials) {
    this.showTutorials = showTutorials;
  }

  public int getUnpauseDelay() {
    return unpauseDelay;
  }

  public void setUnpauseDelay(int unpauseDelay) {
    this.unpauseDelay = unpauseDelay;
  }

  private boolean muteOnPause = false;

  private int pauseMenuScreenId = -1;

  public boolean isMuteOnPause() {
    return muteOnPause;
  }

  public void setMuteOnPause(boolean muteOnPause) {
    this.muteOnPause = muteOnPause;
  }

  public int getTestDuration() {
    return testDuration;
  }

  public void setTestDuration(int testDuration) {
    this.testDuration = testDuration;
  }

  public int getTestGameId() {
    return testGameId;
  }

  public void setTestGameId(int testGameId) {
    this.testGameId = testGameId;
  }

  public boolean isShowIscoredScores() {
    return showIscoredScores;
  }

  public void setShowIscoredScores(boolean showIscoredScores) {
    this.showIscoredScores = showIscoredScores;
  }

  public boolean isShowManiaScores() {
    return showManiaScores;
  }

  public void setShowManiaScores(boolean showManiaScores) {
    this.showManiaScores = showManiaScores;
  }

  public int getPauseMenuScreenId() {
    return pauseMenuScreenId;
  }

  public void setPauseMenuScreenId(int pauseMenuScreenId) {
    this.pauseMenuScreenId = pauseMenuScreenId;
  }

  public String getVrToggleButton() {
    return vrToggleButton;
  }

  public void setVrToggleButton(String vrToggleButton) {
    this.vrToggleButton = vrToggleButton;
  }

  public String getRecordingButton() {
    return recordingButton;
  }

  public void setRecordingButton(String recordingButton) {
    this.recordingButton = recordingButton;
  }

  public String getInputFilterList() {
    return inputFilterList;
  }

  public void setInputFilterList(String inputFilterList) {
    this.inputFilterList = inputFilterList;
  }

  public String getPauseButton() {
    return pauseButton;
  }

  public void setPauseButton(String pauseButton) {
    this.pauseButton = pauseButton;
  }

  public String getStartButton() {
    return startButton;
  }

  public void setStartButton(String startButton) {
    this.startButton = startButton;
  }

  public String getLeftButton() {
    return leftButton;
  }

  public void setLeftButton(String leftButton) {
    this.leftButton = leftButton;
  }

  public String getRightButton() {
    return rightButton;
  }

  public void setRightButton(String rightButton) {
    this.rightButton = rightButton;
  }

  public String getScreenshotButton() {
    return screenshotButton;
  }

  public void setScreenshotButton(String screenshotButton) {
    this.screenshotButton = screenshotButton;
  }

  public String getOverlayButton() {
    return overlayButton;
  }

  public void setOverlayButton(String overlayButton) {
    this.overlayButton = overlayButton;
  }

  public String getResetButton() {
    return resetButton;
  }

  public void setResetButton(String resetButton) {
    this.resetButton = resetButton;
  }

  public int getInputDebounceMs() {
    return inputDebounceMs;
  }

  public void setInputDebounceMs(int inputDebounceMs) {
    this.inputDebounceMs = inputDebounceMs;
  }

  public VPinScreen getTutorialsScreen() {
    return tutorialsScreen;
  }

  public void setTutorialsScreen(VPinScreen videoScreen) {
    this.tutorialsScreen = videoScreen;
  }

  public boolean isUseOverlayKey() {
    return useOverlayKey;
  }

  public void setUseOverlayKey(boolean useOverlayKey) {
    this.useOverlayKey = useOverlayKey;
  }

  @Override
  public String getSettingsName() {
    return PreferenceNames.PAUSE_MENU_SETTINGS;
  }
}
