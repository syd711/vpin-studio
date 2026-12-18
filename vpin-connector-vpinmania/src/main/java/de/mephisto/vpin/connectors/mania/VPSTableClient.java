package de.mephisto.vpin.connectors.mania;

import de.mephisto.vpin.connectors.mania.model.ManiaVpsTable;
import de.mephisto.vpin.connectors.mania.model.ManiaVpsTableData;
import de.mephisto.vpin.connectors.mania.model.PagedVpsTables;
import de.mephisto.vpin.connectors.mania.model.SynchronizationModel;
import de.mephisto.vpin.connectors.mania.model.VpsTableId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Client for VPS table operations.
 * API endpoints: /api/vps/*
 */
public class VPSTableClient extends VPinManiaClientService {
  private final static Logger LOG = LoggerFactory.getLogger(VPSTableClient.class);

  public VPSTableClient(VPinManiaClient client) {
    super(client);
  }

  /**
   * Get all VPS table IDs.
   * GET /api/vps/tableids
   * Public endpoint - no authentication required.
   *
   * @return list of table IDs
   */
  public List<String> getTableIds() {
    try {
      VpsTableId[] result = getRestClient().get(API + "vps/tableids", VpsTableId[].class);
      return Arrays.stream(result).map(VpsTableId::getIds).collect(Collectors.toList());
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS table IDs request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS table IDs request failed: " + e.getMessage());
    }
  }

  /**
   * Get VPS tables with pagination.
   * GET /api/vps/tables
   * Optional authentication (required for filterInstalled).
   *
   * @param page     page number (0-based)
   * @param pageSize results per page
   * @param order    sort order ("asc" or "desc")
   * @param orderBy  sort field ("0"=Scored, "1"=Played, "2"=Rating)
   * @return paginated VPS tables
   */
  public PagedVpsTables getVpsTables(int page, int pageSize, String order, String orderBy) {
    try {
      String url = API + "vps/tables?page=" + page + "&pageSize=" + pageSize + "&order=" + order + "&orderBy=" + orderBy;
      return getRestClient().get(url, PagedVpsTables.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS tables request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS tables request failed: " + e.getMessage());
    }
  }

  /**
   * Get VPS tables with pagination and installed filter.
   * GET /api/vps/tables
   *
   * @param page            page number (0-based)
   * @param pageSize        results per page
   * @param order           sort order ("asc" or "desc")
   * @param orderBy         sort field ("0"=Scored, "1"=Played, "2"=Rating)
   * @param filterInstalled filter by installed tables
   * @param cabinetId       cabinet ID (required if filterInstalled=true)
   * @return paginated VPS tables
   */
  public PagedVpsTables getVpsTables(int page, int pageSize, String order, String orderBy, boolean filterInstalled, long cabinetId) {
    try {
      StringBuilder url = new StringBuilder(API + "vps/tables?page=" + page + "&pageSize=" + pageSize + "&order=" + order + "&orderBy=" + orderBy);
      if (filterInstalled) {
        url.append("&filterInstalled=true&cabinetId=").append(cabinetId);
      }
      return getRestClient().get(url.toString(), PagedVpsTables.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS tables request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS tables request failed: " + e.getMessage());
    }
  }

  /**
   * Get all VPS tables (legacy method, returns all without pagination).
   * GET /api/vps/tables
   *
   * @return list of VPS tables
   */
  public List<ManiaVpsTable> getVpsTables() {
    try {
      PagedVpsTables result = getRestClient().get(API + "vps/tables", PagedVpsTables.class);
      return result != null ? result.getTables() : Arrays.asList();
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS tables request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS tables request failed: " + e.getMessage());
    }
  }

  /**
   * Get a single VPS table by IDs.
   * GET /api/vps/table/{vpsTableId}/{vpsVersionId}
   * Public endpoint - no authentication required.
   *
   * @param vpsTableId   VPS table ID
   * @param vpsVersionId VPS version ID
   * @return VPS table
   */
  public ManiaVpsTable getVpsTable(String vpsTableId, String vpsVersionId) {
    try {
      return getRestClient().get(API + "vps/table/" + vpsTableId + "/" + vpsVersionId, ManiaVpsTable.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS table request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS table request failed: " + e.getMessage());
    }
  }

  /**
   * Get all versions of a VPS table.
   * GET /api/vps/data/{vpsTableId}
   * Public endpoint - no authentication required.
   *
   * @param vpsTableId VPS table ID
   * @return VPS table data with all versions
   */
  public ManiaVpsTableData getVpsTableData(String vpsTableId) {
    try {
      ManiaVpsTableData data = new ManiaVpsTableData();
      List<ManiaVpsTable> list = Arrays.asList(getRestClient().get(API + "vps/data/" + vpsTableId, ManiaVpsTable[].class));
      data.setTables(list);
      return data;
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS data request failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS data request failed: " + e.getMessage());
    }
  }

  /**
   * Insert or update a VPS table.
   * POST /api/vps/update
   * Authentication required.
   *
   * @param vpsTableId   VPS table ID
   * @param vpsVersionId VPS version ID
   * @return created/updated VPS table
   */
  public ManiaVpsTable submit(String vpsTableId, String vpsVersionId) {
    try {
      ManiaVpsTable table = new ManiaVpsTable();
      table.setVpsTableId(vpsTableId);
      table.setVpsVersionId(vpsVersionId);
      return getRestClient().post(API + "vps/update", table, ManiaVpsTable.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS submit failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS submit failed: " + e.getMessage());
    }
    catch (Exception e) {
      LOG.error("VPS submit failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "VPS submit failed: " + e.getMessage());
    }
  }

  /**
   * Update played count for a VPS table.
   * POST /api/vps/playedcount
   * Authentication required.
   *
   * @param vpsTableId   VPS table ID
   * @param vpsVersionId VPS version ID
   * @return updated VPS table
   */
  public ManiaVpsTable updatePlayedCount(String vpsTableId, String vpsVersionId) {
    try {
      ManiaVpsTable table = new ManiaVpsTable();
      table.setVpsTableId(vpsTableId);
      table.setVpsVersionId(vpsVersionId);
      return getRestClient().post(API + "vps/playedcount", table, ManiaVpsTable.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS played count update failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS played count update failed: " + e.getMessage());
    }
    catch (Exception e) {
      LOG.error("VPS played count update failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "VPS played count update failed: " + e.getMessage());
    }
  }

  /**
   * Delete played count for a VPS table.
   * DELETE /api/vps/playedcount/{vpsTableId}/{vpsVersionId}
   * Requires editor or administrator account.
   *
   * @param vpsTableId   VPS table ID
   * @param vpsVersionId VPS version ID
   * @return true if successful
   */
  public boolean deletePlayedCount(String vpsTableId, String vpsVersionId) {
    try {
      return getRestClient().delete(API + "vps/playedcount/" + vpsTableId + "/" + vpsVersionId);
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS played count deletion failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS played count deletion failed: " + e.getMessage());
    }
  }

  /**
   * Synchronize ratings.
   * GET /api/vps/synchronize
   * Public endpoint - only runs if >59 minutes since last sync.
   *
   * @return synchronization result
   */
  public SynchronizationModel synchronize() {
    try {
      return getRestClient().get(API + "vps/synchronize", SynchronizationModel.class);
    }
    catch (HttpClientErrorException e) {
      LOG.error("VPS synchronize failed: " + RestClient.mask(e.getMessage()));
      throw new ResponseStatusException(e.getStatusCode(), "VPS synchronize failed: " + e.getMessage());
    }
  }
}
