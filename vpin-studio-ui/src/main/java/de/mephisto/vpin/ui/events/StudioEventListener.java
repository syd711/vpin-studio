package de.mephisto.vpin.ui.events;

import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.ui.preferences.PreferenceType;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;

public interface StudioEventListener {
  default void jobFinished(@NonNull JobFinishedEvent event) {

  }

  default void tableChanged(int id, @Nullable String rom, @Nullable String gameName) {

  }

  default void backglassChanged(int emulatorId, String b2sFileName) {

  }

  default void vpsTableChanged(@NonNull String vpsTableId) {

  }

  default void tablesChanged() {

  }

  default void tablesSelected(List<GameRepresentation> games) {

  }

  default void tableUploaded(UploadDescriptor uploadDescriptor) {

  }

  default void repositoryUpdated() {

  }

  default void preferencesChanged(PreferenceType preferenceType) {

  }

  default void thirdPartyVersionUpdated(@NonNull ComponentType type) {

  }

  /**
   * An emulator has been created, in the "Emulators" view or by a side by side installation of VPX.
   */
  default void emulatorCreated(int emulatorId) {

  }

  /**
   * The configuration of an emulator or its VPinballX.ini has been changed in the "Emulators" view, called on the
   * JavaFX thread.
   */
  default void emulatorChanged(@NonNull GameEmulatorRepresentation emulator) {

  }

  /**
   * An emulator and its tables have been deleted, called on the JavaFX thread.
   */
  default void emulatorDeleted(int emulatorId) {

  }

  default void alxDataUpdated(@Nullable GameRepresentation game) {

  }

  default void maintenanceEnabled(boolean b) {

  }

  default void vrModeEnabled(boolean b) {

  }

  /**
   * A built-in player has been created, updated or deleted. Called on the JavaFX thread.
   */
  default void playersChanged() {

  }

  /**
   * The active player of the cabinet has changed (by the Studio or on the cabinet), called on the FX thread.
   */
  default void activePlayerChanged(@Nullable PlayerRepresentation activePlayer) {

  }
}
