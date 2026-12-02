package de.mephisto.vpin.ui;

/**
 * Update hook if something must be updated or migrated from the client.
 */
public class ClientUpdatePostProcessing {

  public static void executePostProcessing() {
    // nothing to migrate at the moment: the media cache is no longer regenerated eagerly,
    // the server extracts missing default pictures on demand
  }
}
