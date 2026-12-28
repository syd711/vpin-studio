package de.mephisto.vpin.restclient.vpx;

import java.util.ArrayList;
import java.util.List;

/**
 * The result of the read-only check of the games folder of a VPX emulator.
 */
public class TablesFolderCheck {

  /** in the order they are shown */
  public enum Type {
    /** a .vpx file that is empty or not a VPX table */
    DAMAGED_TABLE,
    /** the same table file name in several folders */
    DUPLICATE_TABLE,
    FOLDER_WITHOUT_TABLE,
    EMPTY_FOLDER,
    /** a backglass, .ini, .vbs, .info or media file that belongs to none of the tables in its folder */
    STRAY_FILE
  }

  public static class Entry {
    private Type type;
    private List<String> paths = new ArrayList<>();
    private int files;
    private long size;

    public Entry() {
    }

    public Entry(Type type, List<String> paths, int files, long size) {
      this.type = type;
      this.paths = new ArrayList<>(paths);
      this.files = files;
      this.size = size;
    }

    public Type getType() {
      return type;
    }

    public void setType(Type type) {
      this.type = type;
    }

    /** relative to the games folder, only a duplicate table has more than one */
    public List<String> getPaths() {
      return paths;
    }

    public void setPaths(List<String> paths) {
      this.paths = paths;
    }

    /** the number of files in a folder without a table */
    public int getFiles() {
      return files;
    }

    public void setFiles(int files) {
      this.files = files;
    }

    /** the size of the file or folder in bytes */
    public long getSize() {
      return size;
    }

    public void setSize(long size) {
      this.size = size;
    }
  }

  private String folder;
  private int tables;
  private List<Entry> entries = new ArrayList<>();

  /** the absolute path of the games folder */
  public String getFolder() {
    return folder;
  }

  public void setFolder(String folder) {
    this.folder = folder;
  }

  /** the number of table files */
  public int getTables() {
    return tables;
  }

  public void setTables(int tables) {
    this.tables = tables;
  }

  public List<Entry> getEntries() {
    return entries;
  }

  public void setEntries(List<Entry> entries) {
    this.entries = entries;
  }
}
