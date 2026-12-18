package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.CabinetContact;
import de.mephisto.vpin.connectors.mania.model.Contact;
import de.mephisto.vpin.connectors.mania.model.ContactStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client for contact/friend management operations.
 * API endpoints: /api/cabinet/{cabinetId}/contacts/*
 */
public class ContactClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(ContactClient.class);

  public ContactClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * Get contacts by status.
   * GET /api/cabinet/{cabinetId}/contacts/status/{status}
   *
   * @param cabinetId cabinet ID
   * @param status    contact status ("invited" or "accepted")
   * @return list of contacts
   */
  public List<CabinetContact> getContactsByStatus(long cabinetId, ContactStatus status) {
    try {
      return Arrays.asList(getRestClient().get(API + "cabinet/" + cabinetId + "/contacts/status/" + status, CabinetContact[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Contact request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Contact request failed: " + e.getMessage());
    }
  }

  /**
   * Get accepted contacts.
   * GET /api/cabinet/{cabinetId}/contacts/status/accepted
   *
   * @param cabinetId cabinet ID
   * @return list of accepted contacts
   */
  public List<CabinetContact> getContacts(long cabinetId) {
    return getContactsByStatus(cabinetId, ContactStatus.accepted);
  }

  /**
   * Get accounts for a contact cabinet.
   * GET /api/cabinet/{cabinetId}/contacts/accounts/{contactUuid}
   *
   * @param cabinetId   cabinet ID
   * @param contactUuid contact cabinet UUID
   * @return list of accounts
   */
  public List<Account> getContactAccounts(long cabinetId, String contactUuid) {
    try {
      return Arrays.asList(getRestClient().get(API + "cabinet/" + cabinetId + "/contacts/accounts/" + contactUuid, Account[].class));
    }
    catch (HttpClientErrorException e) {
      LOG.error("Contact accounts request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "Contact accounts request failed: " + e.getMessage());
    }
  }
}
