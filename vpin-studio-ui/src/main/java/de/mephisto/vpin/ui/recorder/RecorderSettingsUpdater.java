package de.mephisto.vpin.ui.recorder;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.recorder.RecorderSettings;
import de.mephisto.vpin.restclient.recorder.RecordingScreenOptions;
import org.jspecify.annotations.NonNull;

import java.util.function.Consumer;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Updates the recorder settings with a read-modify-write cycle on the latest stored settings.
 * The cycles are serialized, as the settings are changed from the FX thread and from debounced background tasks,
 * which would otherwise overwrite each other's changes.
 */
public final class RecorderSettingsUpdater {
  private static final Object LOCK = new Object();

  private RecorderSettingsUpdater() {
  }

  public static void update(@NonNull Consumer<RecorderSettings> change) {
    synchronized (LOCK) {
      RecorderSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.RECORDER_SETTINGS, RecorderSettings.class);
      if (settings == null) {
        settings = new RecorderSettings();
      }
      change.accept(settings);
      client.getPreferenceService().setJsonPreference(settings);
    }
  }

  public static void updateScreenOption(@NonNull VPinScreen screen, @NonNull Consumer<RecordingScreenOptions> change) {
    update(settings -> change.accept(settings.getRecordingScreenOption(screen)));
  }
}
