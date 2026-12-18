package de.mephisto.vpin.connectors.mania.model;

import java.util.List;

public class PaginatedTableScoreDetails {

  private long total;
  private Integer page;
  private Integer pageSize;
  private List<TableScoreDetails> data;

  public long getTotal() {
    return total;
  }

  public void setTotal(long total) {
    this.total = total;
  }

  public Integer getPage() {
    return page;
  }

  public void setPage(Integer page) {
    this.page = page;
  }

  public Integer getPageSize() {
    return pageSize;
  }

  public void setPageSize(Integer pageSize) {
    this.pageSize = pageSize;
  }

  public List<TableScoreDetails> getData() {
    return data;
  }

  public void setData(List<TableScoreDetails> data) {
    this.data = data;
  }

  public boolean isEmpty() {
    return this.data == null || this.data.isEmpty();
  }

  public TableScoreDetails get(int i) {
    if (this.data != null) {
      return this.data.get(i);
    }
    return null;
  }
}
