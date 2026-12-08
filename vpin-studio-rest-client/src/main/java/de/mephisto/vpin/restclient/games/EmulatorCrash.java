package de.mephisto.vpin.restclient.games;

/**
 * A crash of the emulator that was launched from the Studio, see {@link GameStatus#getCrash()}.
 */
public class EmulatorCrash {
  private int gameId = -1;
  private String gameName;
  /**
   * The exit code of the emulator process, if it is known.
   */
  private Integer exitCode;
  /**
   * The emulator version as written in the crash report, e.g. "v10.9.0 Beta (Rev. 7267 ...)".
   */
  private String version;
  /**
   * The exception, e.g. "0xC0000005 - EXCEPTION_ACCESS_VIOLATION".
   */
  private String reason;
  /**
   * The first module of the call stack that is neither the emulator nor Windows, e.g. "plugin-score-server64.dll".
   */
  private String module;
  /**
   * The function of {@link #module} in the call stack, e.g. "ScoreServerPluginLoad".
   */
  private String function;
  /**
   * The absolute path of the crash report, null if the emulator did not write one.
   */
  private String crashReport;

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public String getGameName() {
    return gameName;
  }

  public void setGameName(String gameName) {
    this.gameName = gameName;
  }

  public Integer getExitCode() {
    return exitCode;
  }

  public void setExitCode(Integer exitCode) {
    this.exitCode = exitCode;
  }

  public String getVersion() {
    return version;
  }

  public void setVersion(String version) {
    this.version = version;
  }

  public String getReason() {
    return reason;
  }

  public void setReason(String reason) {
    this.reason = reason;
  }

  public String getModule() {
    return module;
  }

  public void setModule(String module) {
    this.module = module;
  }

  public String getFunction() {
    return function;
  }

  public void setFunction(String function) {
    this.function = function;
  }

  public String getCrashReport() {
    return crashReport;
  }

  public void setCrashReport(String crashReport) {
    this.crashReport = crashReport;
  }

  @Override
  public String toString() {
    return "EmulatorCrash[game=" + gameName + ", exitCode=" + exitCode + ", reason=" + reason + ", module=" + module
        + ", function=" + function + ", report=" + crashReport + "]";
  }
}
