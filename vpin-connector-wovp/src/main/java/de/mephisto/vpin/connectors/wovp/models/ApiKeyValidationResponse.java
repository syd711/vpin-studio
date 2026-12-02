package de.mephisto.vpin.connectors.wovp.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.apache.commons.lang3.StringUtils;

import java.util.Date;

public class ApiKeyValidationResponse {
  private boolean success;
  private String userId;
  private String firstName;
  private String lastName;
  /**
   * The HTTP status of a rejected validation, 0 if WOVP has not answered (see {@link #errorMessage}).
   */
  private int statusCode;
  /**
   * Set if WOVP could not be reached.
   */
  private String errorMessage;
  /**
   * Set if WOVP answered "Too many requests" (now or before): no request is sent to WOVP until then.
   */
  private Date blockedUntil;

  public Date getBlockedUntil() {
    return blockedUntil;
  }

  public void setBlockedUntil(Date blockedUntil) {
    this.blockedUntil = blockedUntil;
  }

  public int getStatusCode() {
    return statusCode;
  }

  public void setStatusCode(int statusCode) {
    this.statusCode = statusCode;
  }

  public String getErrorMessage() {
    return errorMessage;
  }

  public void setErrorMessage(String errorMessage) {
    this.errorMessage = errorMessage;
  }

  public String getFirstName() {
    return firstName;
  }

  public void setFirstName(String firstName) {
    this.firstName = firstName;
  }

  public String getLastName() {
    return lastName;
  }

  public void setLastName(String lastName) {
    this.lastName = lastName;
  }

  public boolean isSuccess() {
    return success;
  }

  public void setSuccess(boolean success) {
    this.success = success;
  }

  public String getUserId() {
    return userId;
  }

  public void setUserId(String userId) {
    this.userId = userId;
  }

  @JsonIgnore
  public String getName() {
    String name = "";
    if (!StringUtils.isEmpty(firstName)) {
      name += (firstName + " ");
    }
    if (!StringUtils.isEmpty(lastName)) {
      name += lastName;
    }

    return name;
  }
}
