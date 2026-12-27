package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.server.VPinStudioException;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The backglass server settings of the Standalone mode are stored in the VPinballX.ini, which may be a different one for
 * every VPX installation.
 */
class StandaloneB2SServerSettings {

  /**
   * @param ini           the existing VPinballX.ini of an emulator
   * @param pluginSection the section of the plugin that shows the backglasses in VPX 10.9, see {@link B2SPluginSettings},
   *                      null for older versions
   */
  record Target(@NonNull File ini, @Nullable String pluginSection) {
  }

  private StandaloneB2SServerSettings() {
  }

  @NonNull
  static DirectB2ServerSettings read(@NonNull Target target) {
    DirectB2ServerSettings settings = new B2STableSettingsParser().parseServerSettingsIni(target.ini());
    if (target.pluginSection() != null) {
      B2SPluginSettings.read(target.ini(), target.pluginSection(), settings, true);
    }
    return settings;
  }

  /**
   * Saves the settings of the first target. The other ones only get the values that have been changed, so that settings
   * that differ between the installations on purpose are kept.
   */
  static void save(@NonNull List<Target> targets, @NonNull DirectB2ServerSettings settings) throws VPinStudioException {
    if (targets.isEmpty()) {
      return;
    }
    // everything is read before the first file is written, the installations may share one
    DirectB2ServerSettings previous = read(targets.getFirst());
    List<DirectB2ServerSettings> values = new ArrayList<>();
    for (Target target : targets) {
      if (values.isEmpty()) {
        values.add(settings);
      }
      else {
        DirectB2ServerSettings other = read(target);
        applyChanges(previous, settings, other);
        values.add(other);
      }
    }

    Set<File> written = new HashSet<>();
    Set<File> pluginWritten = new HashSet<>();
    for (int i = 0; i < targets.size(); i++) {
      Target target = targets.get(i);
      if (written.add(target.ini())) {
        new B2STableSettingsSerializer().serializeIni(values.get(i), new DirectB2ServerSettings(), target.ini());
      }
      if (target.pluginSection() != null && pluginWritten.add(target.ini())) {
        try {
          B2SPluginSettings.write(target.ini(), target.pluginSection(), values.get(i), true);
        }
        catch (IOException e) {
          throw new VPinStudioException("Cannot write the B2S plugin settings to " + target.ini().getAbsolutePath() + ": " + e.getMessage(), e);
        }
      }
    }
  }

  /**
   * By field, as the getters and setters of the settings have different types, e.g. isHideGrill() and setHideGrill(int).
   */
  private static void applyChanges(DirectB2ServerSettings previous, DirectB2ServerSettings current, DirectB2ServerSettings target) throws VPinStudioException {
    try {
      for (Class<?> c = DirectB2ServerSettings.class; c != Object.class; c = c.getSuperclass()) {
        for (Field field : c.getDeclaredFields()) {
          if (Modifier.isStatic(field.getModifiers())) {
            continue;
          }
          field.setAccessible(true);
          Object value = field.get(current);
          if (!Objects.equals(field.get(previous), value)) {
            field.set(target, value);
          }
        }
      }
    }
    catch (IllegalAccessException e) {
      throw new VPinStudioException("Failed to merge the backglass server settings: " + e.getMessage(), e);
    }
  }
}
