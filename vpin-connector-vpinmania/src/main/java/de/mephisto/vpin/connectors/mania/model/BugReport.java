package de.mephisto.vpin.connectors.mania.model;

/**
 * The form data of a bug report, the names match the fields of the BugReportService of the VPin Mania server.
 */
public class BugReport {
  private String title;
  private String description;
  private String steps;
  private String contact;
  private String tableName;
  private String studioVersion;
  private String serverVersion;
  private String operatingSystem;
  private String errorText;

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getSteps() {
    return steps;
  }

  public void setSteps(String steps) {
    this.steps = steps;
  }

  public String getContact() {
    return contact;
  }

  public void setContact(String contact) {
    this.contact = contact;
  }

  public String getTableName() {
    return tableName;
  }

  public void setTableName(String tableName) {
    this.tableName = tableName;
  }

  public String getStudioVersion() {
    return studioVersion;
  }

  public void setStudioVersion(String studioVersion) {
    this.studioVersion = studioVersion;
  }

  public String getServerVersion() {
    return serverVersion;
  }

  public void setServerVersion(String serverVersion) {
    this.serverVersion = serverVersion;
  }

  public String getOperatingSystem() {
    return operatingSystem;
  }

  public void setOperatingSystem(String operatingSystem) {
    this.operatingSystem = operatingSystem;
  }

  public String getErrorText() {
    return errorText;
  }

  public void setErrorText(String errorText) {
    this.errorText = errorText;
  }
}
