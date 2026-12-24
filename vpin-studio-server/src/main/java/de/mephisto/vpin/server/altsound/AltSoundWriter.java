package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.restclient.altsound.AltSound;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;

public class AltSoundWriter {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final String SYSTEM = "system";

  private final File gameAltSoundFolder;

  public AltSoundWriter(@NonNull File gameAltSoundFolder) {
    this.gameAltSoundFolder = gameAltSoundFolder;
  }

  public void write(@NonNull AltSound altSound) throws IOException {
    File altSoundCsv = new File(gameAltSoundFolder, "altsound.csv");
    org.apache.commons.io.FileUtils.writeStringToFile(altSoundCsv, altSound.toCSV(), StandardCharsets.UTF_8);

    File ini = new File(gameAltSoundFolder, "altsound.ini");
    if (ini.exists()) {
      AltSoundIniFile iniFile = new AltSoundIniFile(ini);
      writeSystemOptions(iniFile, altSound);
      iniFile.write();
    }
    else if (altSound.isNewSoundCommands() || altSound.isUseLoopPoints()) {
      // not played yet: the ALT sound processor only creates a missing file, so it needs all relevant values
      String content = "[system]\nrecord_sound_cmds = 0\nnew_sound_commands = " + toValue(altSound.isNewSoundCommands())
          + "\nrom_volume_ctrl = 1\ncmd_skip_count = 0\nuse_loop_points = " + toValue(altSound.isUseLoopPoints())
          + "\n\n[format]\nformat = altsound\n\n[logging]\nlogging_level = Error\n";
      org.apache.commons.io.FileUtils.writeStringToFile(ini, content, StandardCharsets.UTF_8);
    }
    LOG.info("Written ALTSound {}", altSoundCsv.getAbsolutePath());
  }

  /**
   * The options of VPX 10.9 / PinMAME 3.7 for all formats, a missing key means that the option is off.
   */
  static void writeSystemOptions(@NonNull AltSoundIniFile iniFile, @NonNull AltSound altSound) {
    writeOption(iniFile, "new_sound_commands", altSound.isNewSoundCommands());
    writeOption(iniFile, "use_loop_points", altSound.isUseLoopPoints());
  }

  private static void writeOption(@NonNull AltSoundIniFile iniFile, @NonNull String key, boolean value) {
    if (value || iniFile.contains(SYSTEM, key)) {
      iniFile.set(SYSTEM, key, toValue(value));
    }
  }

  @NonNull
  static String toValue(boolean value) {
    return value ? "1" : "0";
  }
}
