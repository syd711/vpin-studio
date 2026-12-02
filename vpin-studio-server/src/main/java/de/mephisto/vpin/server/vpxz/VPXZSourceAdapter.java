package de.mephisto.vpin.server.vpxz;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;

public interface VPXZSourceAdapter {

  /**
   * @return a snapshot of the .vpxz files of this source
   */
  Collection<VPXZDescriptor> getVPXZDescriptors();

  boolean delete(VPXZDescriptor descriptor);

  void invalidate();

  /**
   * Updates the cached descriptor of a single file that has been added, replaced or removed, without rescanning the source.
   */
  void refresh(@NonNull String filename);

  InputStream getVPXMobileInputStream(VPXZDescriptor vpxzDescriptor) throws IOException;

  VPXZSource getVPXZSource();

  /**
   * @return the file of the source with the given name, null for an invalid name (e.g. containing a path)
   */
  @Nullable
  File getFile(@Nullable String filename);
}
