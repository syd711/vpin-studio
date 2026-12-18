package de.mephisto.vpin.connectors.mania.model;

import java.util.ArrayList;
import java.util.List;

public class RankedAccountPagingResult {
  private List<RankedAccount> results = new ArrayList<>();
  private int total;
  private int page;
  private int pageSize;

  public List<RankedAccount> getResults() {
    return results;
  }

  public void setResults(List<RankedAccount> results) {
    this.results = results;
  }

  public int getTotal() {
    return total;
  }

  public void setTotal(int total) {
    this.total = total;
  }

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

  public boolean isEmpty() {
    return results.isEmpty();
  }
}
