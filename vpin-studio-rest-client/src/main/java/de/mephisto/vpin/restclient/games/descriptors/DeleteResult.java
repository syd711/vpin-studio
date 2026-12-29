package de.mephisto.vpin.restclient.games.descriptors;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The result of a table deletion: the parts that could not be deleted. The files of a {@link DeleteOption} are collected in
 * one entry, a failed entry without files (e.g. of the frontend) is kept apart from them.
 */
public class DeleteResult {
  private List<DeleteFailure> failures = new ArrayList<>();

  public List<DeleteFailure> getFailures() {
    return failures;
  }

  public void setFailures(List<DeleteFailure> failures) {
    this.failures = failures;
  }

  /**
   * @return true if every selected part has been deleted
   */
  @JsonIgnore
  public boolean isSuccess() {
    return failures.isEmpty();
  }

  /**
   * @param option the part that failed, null for the whole table
   * @param files  the files and folders that are still there
   */
  public void addFailure(@Nullable DeleteOption option, @NonNull List<File> files) {
    DeleteFailure failure = failures.stream()
        .filter(f -> Objects.equals(f.getOption(), option) && f.getFiles().isEmpty() == files.isEmpty())
        .findFirst().orElse(null);
    if (failure == null) {
      failure = new DeleteFailure(option);
      failures.add(failure);
    }
    for (File file : files) {
      if (!failure.getFiles().contains(file.getAbsolutePath())) {
        failure.getFiles().add(file.getAbsolutePath());
      }
    }
  }

  /**
   * Drops the files that are gone in the meantime, e.g. because the whole table folder has been deleted afterwards.
   */
  public void removeDeletedFiles() {
    failures.removeIf(failure -> {
      if (failure.getFiles().isEmpty()) {
        return false;
      }
      failure.getFiles().removeIf(file -> !new File(file).exists());
      return failure.getFiles().isEmpty();
    });
  }
}
