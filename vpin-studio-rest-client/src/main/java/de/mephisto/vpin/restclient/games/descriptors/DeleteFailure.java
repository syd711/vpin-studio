package de.mephisto.vpin.restclient.games.descriptors;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A part of a table that could not be deleted.
 */
public class DeleteFailure {
  /**
   * The part, null if the deletion of the table failed as a whole, e.g. because it does not exist anymore.
   */
  private DeleteOption option;

  /**
   * The paths of the files and folders that are still there. Empty if the part is an entry in a file or database.
   */
  private List<String> files = new ArrayList<>();

  public DeleteFailure() {
  }

  public DeleteFailure(@Nullable DeleteOption option) {
    this.option = option;
  }

  @Nullable
  public DeleteOption getOption() {
    return option;
  }

  public void setOption(@Nullable DeleteOption option) {
    this.option = option;
  }

  public List<String> getFiles() {
    return files;
  }

  public void setFiles(List<String> files) {
    this.files = files;
  }
}
