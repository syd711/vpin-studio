package de.mephisto.vpin.connectors.mania.model;

import java.util.List;

public class PagedVpsTables {
  private int page;
  private int pageSize;
  private int total;
  private List<ManiaVpsTable> tables;

  public int getPage() {
    return page;
  }

  public void setPage(int page) {
    this.page = page;
  }

  public int getPageSize() {
    return pageSize;
  }

  public void setPageSize(int pageSize) {
    this.pageSize = pageSize;
  }

  public int getTotal() {
    return total;
  }

  public void setTotal(int total) {
    this.total = total;
  }

  public List<ManiaVpsTable> getTables() {
    return tables;
  }

  public void setTables(List<ManiaVpsTable> tables) {
    this.tables = tables;
  }
}
