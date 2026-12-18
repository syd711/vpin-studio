package de.mephisto.vpin.connectors.mania.model;

public class MessageResponse {
  private String message;
  private String error;
  private String code;

  public String getMessage() {
    return message;
  }

  public void setMessage(String message) {
    this.message = message;
  }

  public String getError() {
    return error;
  }

  public void setError(String error) {
    this.error = error;
  }

  public String getCode() {
    return code;
  }

  public void setCode(String code) {
    this.code = code;
  }

  public boolean hasError() {
    return error != null && !error.isEmpty();
  }
}
