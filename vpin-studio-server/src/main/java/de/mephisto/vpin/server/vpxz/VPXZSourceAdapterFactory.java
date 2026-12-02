package de.mephisto.vpin.server.vpxz;

import de.mephisto.vpin.restclient.vpxz.VPXZSourceType;

public class VPXZSourceAdapterFactory {

  public static boolean isSupported(VPXZSource source) {
    return VPXZSourceType.Folder.name().equals(source.getType());
  }

  public static VPXZSourceAdapter create(VPXZSource source) {
    if (!isSupported(source)) {
      throw new UnsupportedOperationException("Invalid source type: " + source.getType());
    }
    return new VPXZSourceAdapterFolder(source);
  }
}
