package de.mephisto.vpin.ui.tables.validation;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.LocalizedValidation;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;

import static de.mephisto.vpin.restclient.validation.GameEmulatorValidationCode.*;

/**
 * See GameEmulatorValidator
 */
public class GameEmulatorValidationTexts {

  @Nullable
  public static LocalizedValidation validate(@NonNull GameEmulatorRepresentation emulator) {
    String label = null;
    String text = null;

    List<ValidationState> states = emulator.getValidationStates();
    if (states.isEmpty()) {
      return null;
    }
    return getValidationResult(emulator, states.getFirst());
  }

  @NonNull
  public static LocalizedValidation getValidationResult(@NonNull GameEmulatorRepresentation emulator, ValidationState state) {
    Frontend frontend = Studio.client.getFrontendService().getFrontendCached();

    String text;
    String label;
    int code = state.getCode();
    switch (code) {
      case CODE_NO_INSTALLATION_DIRECTORY: {
        label = Messages.get("validation.emulator.no_installation_directory.label");
        text = Messages.get("validation.emulator.no_installation_directory.text");
        break;
      }
      case CODE_NO_GAMES_FOLDER: {
        label = Messages.get("validation.emulator.no_games_folder.label");
        text = Messages.get("validation.emulator.no_games_folder.text");
        break;
      }
      case CODE_NO_GAME_EXTENSION: {
        label = Messages.get("validation.emulator.no_game_extension.label");
        text = Messages.get("validation.emulator.no_game_extension.text");
        break;
      }
      case CODE_INVALID_ROMS_FOLDER: {
        label = Messages.get("validation.emulator.invalid_roms_folder.label");
        text = Messages.get("validation.emulator.invalid_roms_folder.text");
        break;
      }
      case CODE_INVALID_MEDIA_FOLDER: {
        label = Messages.get("validation.emulator.invalid_media_folder.label");
        text = Messages.get("validation.emulator.invalid_media_folder.text");
        break;
      }
      case CODE_NO_GAMES_FOUND: {
        label = Messages.get("validation.emulator.no_games_found.label");
        text = Messages.get("validation.emulator.no_games_found.text");
        break;
      }
      // VPinballX.ini check, see components/VpxSettingsCheckController
      case CODE_VPX_LAUNCH_OPTION_UNRESOLVED: {
        label = Messages.get("validation.emulator.vpx_launch_option_unresolved.label");
        text = Messages.get("validation.emulator.vpx_launch_option_unresolved.text", options(state, 1));
        break;
      }
      case CODE_VPX_PINMAME_PATH_MISSING: {
        label = Messages.get("validation.emulator.vpx_pinmame_path_missing.label");
        boolean fixable = state.getOptions() != null && state.getOptions().size() > 1;
        text = fixable ? Messages.get("validation.emulator.vpx_pinmame_path_missing.text_fix", options(state, 2))
            : Messages.get("validation.emulator.vpx_pinmame_path_missing.text", options(state, 1));
        break;
      }
      case CODE_VPX_PUP_FOLDER_MISMATCH: {
        label = Messages.get("validation.emulator.vpx_pup_folder_mismatch.label");
        text = Messages.get("validation.emulator.vpx_pup_folder_mismatch.text", options(state, 2));
        break;
      }
      case CODE_VPX_PUP_FOLDER_UNSET: {
        label = Messages.get("validation.emulator.vpx_pup_folder_unset.label");
        text = Messages.get("validation.emulator.vpx_pup_folder_unset.text", options(state, 1));
        break;
      }
      case CODE_VR_NOT_SUPPORTED: {
        label = Messages.get("validation.emulator.vr_not_supported.label");
        text = Messages.get("validation.emulator.vr_not_supported.text", options(state, 1));
        break;
      }
      default: {
        throw new UnsupportedOperationException("unmapped validation state");
      }
    }


    return new LocalizedValidation(label, text);
  }

  /**
   * The options of the state as message arguments, missing ones are empty.
   */
  private static Object[] options(ValidationState state, int count) {
    Object[] args = new Object[count];
    List<String> options = state.getOptions();
    for (int i = 0; i < count; i++) {
      args[i] = options != null && i < options.size() ? options.get(i) : "";
    }
    return args;
  }
}
