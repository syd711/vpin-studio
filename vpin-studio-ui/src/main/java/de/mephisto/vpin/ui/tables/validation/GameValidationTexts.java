package de.mephisto.vpin.ui.tables.validation;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.LegacyAssetType;
import de.mephisto.vpin.restclient.validation.AltColorIssue;
import de.mephisto.vpin.restclient.validation.AltSoundIssue;
import de.mephisto.vpin.restclient.validation.AltSoundRowIssue;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.restclient.validation.Vpx109Issue;
import de.mephisto.vpin.ui.components.VpxPluginsSection;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.FrontendUtil;
import de.mephisto.vpin.ui.util.LocalizedValidation;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static de.mephisto.vpin.restclient.validation.GameValidationCode.*;
import static de.mephisto.vpin.ui.Studio.Features;

/**
 * See GameValidator
 */
public class GameValidationTexts {

  public static LocalizedValidation validate(@NonNull GameRepresentation game) {
    String label = null;
    String text = null;

    ValidationState state = game.getValidationState();
    return getValidationResult(game, state);
  }

  /**
   * The options are the ROM, the reason and the names of the missing ROMs or files. There are none if only the ROM
   * check of VPinMAME failed.
   */
  private static String getRomInvalidText(ValidationState state) {
    List<String> options = state.getOptions();
    if (options == null || options.size() < 2) {
      return Messages.get("validation.game.rom_invalid.text");
    }
    List<String> names = options.subList(2, options.size());
    String list = "\"" + String.join("\", \"", names.subList(0, Math.min(names.size(), 5))) + "\"" + (names.size() > 5 ? ", …" : "");
    return switch (options.get(1)) {
      case "damaged" -> Messages.get("validation.game.rom_invalid.damaged", options.getFirst());
      case "parent" -> Messages.get("validation.game.rom_invalid.parent", options.getFirst(), list);
      default -> Messages.get("validation.game.rom_invalid.files", options.getFirst(), list);
    };
  }

  @NonNull
  public static LocalizedValidation getValidationResult(@NonNull GameRepresentation game, ValidationState state) {
    Frontend frontend = Studio.client.getFrontendService().getFrontendCached();

    String text;
    String label;
    int code = state.getCode();
    switch (code) {
      case CODE_VPX_NOT_EXISTS: {
        label = Messages.get("validation.game.vpx_not_exists.label", game.getGameFileName());
        text = FrontendUtil.replaceName(Messages.get("validation.game.vpx_not_exists.text"), frontend);
        break;
      }
      case CODE_NO_ROM: {
        label = Messages.get("validation.game.no_rom.label");
        text = FrontendUtil.replaceName(Messages.get("validation.game.no_rom.text"), frontend);
        break;
      }
      case CODE_ROM_NOT_EXISTS: {
        label = Messages.get("validation.game.rom_not_exists.label");
        text = Messages.get("validation.game.rom_not_exists.text");
        break;
      }
      case CODE_ROM_INVALID: {
        label = Messages.get("validation.game.rom_invalid.label");
        text = getRomInvalidText(state);
        break;
      }
      case CODE_SCREEN_SIZE_ISSUE: {
        label = Messages.get("validation.game.screen_size_issue.label");
        text = Messages.get("validation.game.screen_size_issue.text");
        break;
      }
      case CODE_VR_DISABLED: {
        label = Messages.get("validation.game.vr_disabled.label");
        text = Messages.get("validation.game.vr_disabled.text");
        break;
      }
      case CODE_NVOFFSET_MISMATCH: {
        label = Messages.get("validation.game.nvoffset_mismatch.label");
        text = Messages.get("validation.game.nvoffset_mismatch.text",
            state.getOptions().get(1), state.getOptions().getFirst(), state.getOptions().get(2));
        break;
      }
      case CODE_NO_DIRECTB2S_OR_PUPPACK: {
        label = Messages.get("validation.game.no_directb2s_or_puppack.label");
        if (Features.PUPPACKS_ENABLED) {
          label = Messages.get("validation.game.no_directb2s_or_puppack.label_puppacks");
        }
        text = Messages.get("validation.game.no_directb2s_or_puppack.text");
        break;
      }
      case CODE_BACKGLASS_AND_BACKGLASSES_DISABLED: {
        label = Messages.get("validation.game.backglass_and_backglasses_disabled.label");
        text = Messages.get("validation.game.backglass_and_backglasses_disabled.text");
        break;
      }
      case CODE_NO_DIRECTB2S_AND_PUPPACK_DISABLED: {
        label = Messages.get("validation.game.no_directb2s_and_puppack_disabled.label");
        text = Messages.get("validation.game.no_directb2s_and_puppack_disabled.text");
        break;
      }
      case CODE_NO_DMDFOLDER: {
        label = Messages.get("validation.game.no_dmdfolder.label");
        text = Messages.get("validation.game.no_dmdfolder.text", state.getOption());
        break;
      }
      case CODE_NO_AUDIO, CODE_NO_AUDIO_LAUNCH, CODE_NO_APRON, CODE_NO_INFO, CODE_NO_HELP, CODE_NO_TOPPER,
           CODE_NO_BACKGLASS, CODE_NO_DMD, CODE_NO_LOADING, CODE_NO_PLAYFIELD, CODE_NO_OTHER2, CODE_NO_LOGO,
           CODE_NO_WHEEL_IMAGE: {
        label = invalidAssetMessage(getScreenName(code));
        text = Messages.get("validation.game.no_media_text");
        break;
      }
      case CODE_ALT_SOUND_NOT_ENABLED: {
        label = Messages.get("validation.game.alt_sound_not_enabled.label");
        text = Messages.get("validation.game.alt_sound_not_enabled.text");
        break;
      }
      case CODE_ALT_SOUND_FILE_MISSING: {
        label = Messages.get("validation.game.alt_sound_file_missing.label");
        text = Messages.get("validation.game.alt_sound_file_missing.text");
        break;
      }
      case CODE_ALT_SOUND_VPX109_UNUSED: {
        label = Messages.get("validation.game.alt_sound_vpx109_unused.label");
        String folder = state.getOptions().size() > 1 ? state.getOptions().get(1) : "";
        AltSoundIssue issue = AltSoundIssue.fromOption(state.getOption());
        text = issue == null ? label : switch (issue) {
          case SHARED_FOLDER -> Messages.get("validation.game.alt_sound_vpx109_unused.shared_folder", folder);
          case PLUGIN_DISABLED -> Messages.get("validation.game.alt_sound_vpx109_unused.plugin_disabled");
          case FOLDER_NAME -> Messages.get("validation.game.alt_sound_vpx109_unused.folder_name", folder);
        };
        break;
      }
      case CODE_ALT_SOUND_INVALID_ROWS: {
        label = Messages.get("validation.game.alt_sound_invalid_rows.label");
        AltSoundRowIssue issue = AltSoundRowIssue.fromOption(state.getOption());
        List<String> options = state.getOptions();
        if (issue == null || options.size() < 5) {
          text = label;
          break;
        }
        text = Messages.get("validation.game.alt_sound_invalid_rows.line", options.get(2), options.get(1), options.get(3), options.get(4))
            + " " + switch (issue) {
          case UNKNOWN_TYPE -> Messages.get("validation.game.alt_sound_invalid_rows.unknown_type");
          case ROWS_IGNORED -> Messages.get("validation.game.alt_sound_invalid_rows.rows_ignored");
          case PACK_IGNORED -> Messages.get("validation.game.alt_sound_invalid_rows.pack_ignored");
        };
        break;
      }
      case CODE_FORCE_STEREO: {
        label = Messages.get("validation.game.force_stereo.label");
        text = Messages.get("validation.game.force_stereo.text");
        break;
      }
      case CODE_PUP_PACK_FILE_MISSING: {
        label = Messages.get("validation.game.pup_pack_file_missing.label_single");
        if (state.getOptions().size() > 1) {
          label = Messages.get("validation.game.pup_pack_file_missing.label_plural");
        }
        if (state.getOptions().size() > 2) {
          List<String> entries = state.getOptions().subList(0, 2);
          text = Messages.get("validation.game.pup_pack_file_missing.text_more",
              String.join("\", \"", entries), state.getOptions().size() - 2);
        }
        else {
          text = Messages.get("validation.game.pup_pack_file_missing.text", String.join("\", \"", state.getOptions()));
        }
        break;
      }
      case CODE_MUSIC_FILE_MISSING: {
        label = Messages.get("validation.game.music_file_missing.label_single");
        if (state.getOptions().size() > 1) {
          label = Messages.get("validation.game.music_file_missing.label_plural");
        }
        if (state.getOptions().size() > 2) {
          List<String> entries = state.getOptions().subList(0, 2);
          text = Messages.get("validation.game.music_file_missing.text_more",
              String.join("\", \"", entries), state.getOptions().size() - 2);
        }
        else {
          text = Messages.get("validation.game.music_file_missing.text", String.join("\", \"", state.getOptions()));
        }
        break;
      }
      case CODE_VPS_MAPPING_MISSING: {
        label = Messages.get("validation.game.vps_mapping_missing.label");
        text = Messages.get("validation.game.vps_mapping_missing.text");
        break;
      }
      case CODE_VPS_ALTCOLOR_MISSING: {
        label = Messages.get("validation.game.vps_altcolor_missing.label");
        text = Messages.get("validation.game.vps_altcolor_missing.text");
        break;
      }
      case CODE_VPS_ALTSOUND_MISSING: {
        label = Messages.get("validation.game.vps_altsound_missing.label");
        text = Messages.get("validation.game.vps_altsound_missing.text");
        break;
      }
      case CODE_VPS_PUPPACK_MISSING: {
        label = Messages.get("validation.game.vps_puppack_missing.label");
        text = Messages.get("validation.game.vps_puppack_missing.text");
        break;
      }
      case CODE_ALT_COLOR_FILES_MISSING: {
        label = Messages.get("validation.game.alt_color_files_missing.label");
        text = Messages.get("validation.game.alt_color_files_missing.text", state.getOption());
        break;
      }
      case CODE_ALT_COLOR_SERUM_CROMC_REQUIRED: {
        label = Messages.get("validation.game.alt_color_serum_cromc_required.label");
        text = Messages.get("validation.game.alt_color_serum_cromc_required.text", state.getOption());
        break;
      }
      case CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED: {
        label = Messages.get("validation.game.alt_color_serum_v1_unsupported.label");
        text = Messages.get("validation.game.alt_color_serum_v1_unsupported.text", state.getOption());
        break;
      }
      case CODE_ALT_COLOR_VPX109_UNUSED: {
        label = Messages.get("validation.game.alt_color_vpx109_unused.label");
        String option = state.getOptions().size() > 1 ? state.getOptions().get(1) : "";
        String expected = state.getOptions().size() > 2 ? state.getOptions().get(2) : "";
        AltColorIssue issue = AltColorIssue.fromOption(state.getOption());
        text = issue == null ? label : switch (issue) {
          case SHARED_FOLDER -> Messages.get("validation.game.alt_color_vpx109_unused.shared_folder", option);
          case PLUGIN_DISABLED -> Messages.get("validation.game.alt_color_vpx109_unused.plugin_disabled", option);
          case FOLDER_NAME -> Messages.get("validation.game.alt_color_vpx109_unused.folder_name", option, expected);
        };
        break;
      }
      case CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED: {
        label = Messages.get("validation.game.alt_color_external_dmd_not_enabled.label");
        text = Messages.get("validation.game.alt_color_external_dmd_not_enabled.text");
        break;
      }
      case CODE_ALT_COLOR_COLORIZE_DMD_ENABLED: {
        label = Messages.get("validation.game.alt_color_colorize_dmd_enabled.label");
        text = Messages.get("validation.game.alt_color_colorize_dmd_enabled.text");
        break;
      }
      case CODE_ALT_COLOR_DMDDEVICE_FILES_MISSING: {
        label = Messages.get("validation.game.alt_color_dmddevice_files_missing.label");
        text = Messages.get("validation.game.alt_color_dmddevice_files_missing.text", state.getOption());
        break;
      }
      case CODE_SCRIPT_CONTROLLER_STOP_MISSING: {
        label = Messages.get("validation.game.script_controller_stop_missing.label");
        text = Messages.get("validation.game.script_controller_stop_missing.text");
        break;
      }
      case CODE_SCRIPT_FILES_MISSING: {
        label = Messages.get("validation.game.script_files_missing.label");
        text = Messages.get("validation.game.script_files_missing.text", state.getOption());
        break;
      }
      case CODE_VPX109_UNSUPPORTED: {
        label = Messages.get("validation.game.vpx109_unsupported.label");
        text = getVpx109Text(state.getOptions());
        break;
      }
      case CODE_VPX109_ASSETS_REMAINING: {
        label = Messages.get("validation.game.vpx109_assets_remaining.label");
        text = Messages.get("validation.game.vpx109_assets_remaining.text", state.getOptions().stream()
            .map(option -> getLegacyAssetName(LegacyAssetType.fromOption(option), option)).collect(Collectors.joining(", ")));
        break;
      }
      default: {
        throw new UnsupportedOperationException("unmapped validation state");
      }
    }

    return new LocalizedValidation(label, text);
  }

  /**
   * @return one sentence per issue, see {@link Vpx109Issue}
   */
  private static String getVpx109Text(@NonNull List<String> options) {
    List<String> texts = new ArrayList<>();
    for (String option : options) {
      Vpx109Issue issue = Vpx109Issue.fromOption(option);
      texts.add(issue == null ? option : switch (issue) {
        case PAC -> Messages.get("validation.vpx109.pac");
        case B2SPRO -> Messages.get("validation.vpx109.b2spro");
        case BACKGLASS_PLUGIN_CONFLICT -> Messages.get("validation.vpx109.backglass_plugin_conflict");
        case BACKGLASS_PLUGIN_MISSING -> Messages.get("validation.vpx109.backglass_plugin_missing",
            VpxPluginsSection.getBackglassPluginName(Vpx109Issue.getDetail(option)));
        case PINSOUND -> Messages.get("validation.vpx109.pinsound");
        case NVOFFSET -> Messages.get("validation.vpx109.nvoffset", Vpx109Issue.getDetail(option));
        case PUP_CUSTOMPOS_LOOP -> Messages.get("validation.vpx109.pup_custompos_loop", Vpx109Issue.getDetail(option));
        case VPINSPA -> Messages.get("validation.vpx109.vpinspa");
        case RES_FILE -> Messages.get("validation.vpx109.res_file");
        case PUP_DMD -> Messages.get("validation.vpx109.pup_dmd");
        case PUP_DMD_UNCERTAIN -> Messages.get("validation.vpx109.pup_dmd_uncertain");
        case NIX_INVALID -> "0".equals(Vpx109Issue.getDetail(option)) ? Messages.get("validation.vpx109.nix_empty")
            : Messages.get("validation.vpx109.nix_invalid", Vpx109Issue.getDetail(option));
        case VPMU_PLUGIN_MISSING -> Messages.get("validation.vpx109.vpmu_plugin_missing");
        case VPMU_PLUGIN_DISABLED -> Messages.get("validation.vpx109.vpmu_plugin_disabled");
        case VPMU_OLD_SCRIPT -> Messages.get("validation.vpx109.vpmu_old_script", Vpx109Issue.getDetail(option));
        case VPMU_NO_LAYOUT -> Messages.get("validation.vpx109.vpmu_no_layout", Vpx109Issue.getDetail(option));
      });
    }
    return String.join("\n", texts);
  }

  /**
   * @param option the name of the type, returned if the type is unknown (newer server)
   */
  public static String getLegacyAssetName(@Nullable LegacyAssetType type, @Nullable String option) {
    if (type == null) {
      return option;
    }
    return switch (type) {
      case ROM -> Messages.get("backups.backup_restore.rom");
      case NVRAM -> Messages.get("tables.legacy_assets.type_nvram");
      case CFG -> Messages.get("tables.legacy_assets.type_cfg");
      case SAMPLES -> Messages.get("tables.legacy_assets.type_samples");
      case ALT_SOUND -> Messages.get("backups.backup_restore.alt_sound");
      case ALT_COLOR -> Messages.get("backups.backup_restore.alt_color");
      case PUP_PACK -> Messages.get("backups.backup_restore.pup_pack");
      case MUSIC -> Messages.get("backups.backup_restore.music");
      case MEDIA -> Messages.get("tables.legacy_assets.type_media");
    };
  }

  /**
   * @return true for the screen asset validations (CODE_NO_AUDIO … CODE_NO_LOGO)
   */
  public static boolean isScreenAssetCode(int code) {
    return code >= CODE_NO_AUDIO && code <= CODE_NO_LOGO;
  }

  /**
   * @return the localized name of the screen of a screen asset validation code
   */
  public static String getScreenName(int code) {
    return switch (code) {
      case CODE_NO_AUDIO -> Messages.get("dialog.screen_audio");
      case CODE_NO_AUDIO_LAUNCH -> Messages.get("dialog.screen_audio_launch");
      case CODE_NO_APRON -> Messages.get("dialog.screen_full_dmd");
      case CODE_NO_INFO -> Messages.get("dialog.screen_info");
      case CODE_NO_HELP -> Messages.get("dialog.screen_help");
      case CODE_NO_TOPPER -> Messages.get("dialog.screen_topper");
      case CODE_NO_BACKGLASS -> Messages.get("dialog.screen_backglass");
      case CODE_NO_DMD -> "DMD";
      case CODE_NO_LOADING -> Messages.get("dialog.screen_loading");
      case CODE_NO_PLAYFIELD -> Messages.get("dialog.screen_playfield");
      case CODE_NO_OTHER2 -> "Other2";
      case CODE_NO_LOGO -> Messages.get("dialog.screen_logo");
      case CODE_NO_WHEEL_IMAGE -> Messages.get("dialog.screen_wheel");
      default -> String.valueOf(code);
    };
  }

  private static String invalidAssetMessage(String name) {
    return Messages.get("validation.game.invalid_asset.label", name);
  }
}
