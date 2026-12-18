package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;
import java.util.Objects;

public class Contact {
  private String cabinetUuid1;
  private String cabinetUuid2;
  private ContactStatus status;
  private Date creationDate;
  private Date modificationDate;

  public Date getCreationDate() {
    return creationDate;
  }

  public void setCreationDate(Date creationDate) {
    this.creationDate = creationDate;
  }

  public Date getModificationDate() {
    return modificationDate;
  }

  public void setModificationDate(Date modificationDate) {
    this.modificationDate = modificationDate;
  }

  public String getCabinetUuid1() {
    return cabinetUuid1;
  }

  public void setCabinetUuid1(String cabinetUuid1) {
    this.cabinetUuid1 = cabinetUuid1;
  }

  public String getCabinetUuid2() {
    return cabinetUuid2;
  }

  public void setCabinetUuid2(String cabinetUuid2) {
    this.cabinetUuid2 = cabinetUuid2;
  }

  public ContactStatus getStatus() {
    return status;
  }

  public void setStatus(ContactStatus status) {
    this.status = status;
  }

  @Override
  public boolean equals(Object o) {
    if (o == null || getClass() != o.getClass()) return false;
    Contact contact = (Contact) o;
    return Objects.equals(cabinetUuid1, contact.cabinetUuid1) && Objects.equals(cabinetUuid2, contact.cabinetUuid2) && status == contact.status;
  }

  @Override
  public int hashCode() {
    return Objects.hash(cabinetUuid1, cabinetUuid2, status);
  }
}
