package de.mephisto.vpin.ui.tables;

import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Upload finalizer that needs to know the table that was created or replaced by a table upload.
 * {@link #run()} is called for all other uploads.
 */
public interface UploadFinalizer extends Runnable {

  void tableUploaded(@NonNull UploadDescriptor uploadDescriptor);

  static void run(@Nullable Runnable finalizer, @NonNull UploadDescriptor uploadDescriptor) {
    if (finalizer instanceof UploadFinalizer uploadFinalizer) {
      uploadFinalizer.tableUploaded(uploadDescriptor);
    }
    else if (finalizer != null) {
      finalizer.run();
    }
  }
}
