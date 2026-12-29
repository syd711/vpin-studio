package de.mephisto.vpin.restclient.backups;

public class BackupDataStudio {
  public final static String BACKUP_FILENAME = "vpin-studio.json";
  private String comment;
  private String ignoredValidations;
  private boolean cardsDisabled;
  private boolean backglassRandomized;
  private Boolean fpPinEvent;
  private Boolean fpDmdExt;
  private boolean lcdTable;

  public boolean isLcdTable() {
    return lcdTable;
  }

  public void setLcdTable(boolean lcdTable) {
    this.lcdTable = lcdTable;
  }

  public Boolean getFpPinEvent() {
    return fpPinEvent;
  }

  public void setFpPinEvent(Boolean fpPinEvent) {
    this.fpPinEvent = fpPinEvent;
  }

  public Boolean getFpDmdExt() {
    return fpDmdExt;
  }

  public void setFpDmdExt(Boolean fpDmdExt) {
    this.fpDmdExt = fpDmdExt;
  }

  public boolean isBackglassRandomized() {
    return backglassRandomized;
  }

  public void setBackglassRandomized(boolean backglassRandomized) {
    this.backglassRandomized = backglassRandomized;
  }

  public boolean isCardsDisabled() {
    return cardsDisabled;
  }

  public void setCardsDisabled(boolean cardsDisabled) {
    this.cardsDisabled = cardsDisabled;
  }

  public String getIgnoredValidations() {
    return ignoredValidations;
  }

  public void setIgnoredValidations(String ignoredValidations) {
    this.ignoredValidations = ignoredValidations;
  }

  public String getComment() {
    return comment;
  }

  public void setComment(String comment) {
    this.comment = comment;
  }
}
