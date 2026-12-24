package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.restclient.altsound.*;
import org.apache.commons.configuration2.INIConfiguration;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public class AltSound2Writer {
  private static final String SYSTEM = "system";
  private static final String DUCKING_PROFILE = "ducking_profile";

  private final File altSoundFolder;

  public AltSound2Writer(@NonNull File altSoundFolder) {
    this.altSoundFolder = altSoundFolder;
  }

  /**
   * Returns the numeric id of a "ducking_profile[n]" key or -1 if the key is not a ducking profile.
   */
  static int getDuckingProfileId(String key) {
    if (key != null && key.toLowerCase(Locale.ROOT).startsWith(DUCKING_PROFILE)) {
      try {
        return Integer.parseInt(key.substring(DUCKING_PROFILE.length()).trim());
      }
      catch (NumberFormatException e) {
        //ignore
      }
    }
    return -1;
  }

  public void write(@NonNull AltSound altSound) throws Exception {
    File ini = new File(altSoundFolder, "altsound.ini");
    File gSoundCsv = new File(altSoundFolder, "g-sound.csv");
    File altSoundCsv = new File(altSoundFolder, "altsound.csv");

    if (ini.exists() && gSoundCsv.exists() && AltSoundFormats.gsound.equalsIgnoreCase(readFormat(ini))) {
      AltSoundIniFile iniFile = new AltSoundIniFile(ini);
      iniFile.set(SYSTEM, "record_sound_cmds", AltSoundWriter.toValue(altSound.isRecordSoundCmds()));
      iniFile.set(SYSTEM, "rom_volume_ctrl", AltSoundWriter.toValue(altSound.isRomVolumeControl()));
      iniFile.set(SYSTEM, "cmd_skip_count", String.valueOf(altSound.getCommandSkipCount()));
      AltSoundWriter.writeSystemOptions(iniFile, altSound);

      for (AltSound2SampleType sampleType : AltSound2SampleType.values()) {
        saveSampleType(iniFile, sampleType, altSound.getGroup(sampleType), altSound.getProfiles(sampleType));
      }

      org.apache.commons.io.FileUtils.writeStringToFile(gSoundCsv, altSound.toGSoundCSV(), StandardCharsets.UTF_8);
      iniFile.write();
    }
    else if (altSoundCsv.exists()) {
      new AltSoundWriter(altSoundFolder).write(altSound);
    }
    else {
      throw new IllegalStateException("No matching ALT sound CSV file found in " + altSoundFolder.getAbsolutePath());
    }
  }

  @Nullable
  private static String readFormat(@NonNull File ini) throws Exception {
    INIConfiguration iniConfiguration = new INIConfiguration();
    iniConfiguration.setCommentLeadingCharsUsedInInput(";");
    iniConfiguration.setSeparatorUsedInInput("=");
    try (FileReader fileReader = new FileReader(ini)) {
      iniConfiguration.read(fileReader);
    }
    return StringUtils.trim(iniConfiguration.getSection("format").getString("format"));
  }

  private static void saveSampleType(@NonNull AltSoundIniFile iniFile, @NonNull AltSound2SampleType sampleType, @Nullable AltSound2Group group,
                                     @NonNull List<AltSound2DuckingProfile> profiles) {
    // music and solos cannot duck other samples
    boolean canDuck = sampleType != AltSound2SampleType.music && sampleType != AltSound2SampleType.solo;
    String section = sampleType.name();
    if (group != null) {
      if (group.getGroupVol() != null) {
        iniFile.set(section, "group_vol", String.valueOf(group.getGroupVol()));
      }
      saveSampleTypes(iniFile, section, "pauses", group.getPauses());
      saveSampleTypes(iniFile, section, "stops", group.getStops());
      if (canDuck) {
        // the ALT sound processor does not load packs with "ducks", but without a ducking profile
        saveSampleTypes(iniFile, section, "ducks", profiles.isEmpty() ? List.of() : group.getDucks());
      }
    }

    if (canDuck) {
      String profilesSection = section + "_ducking_profiles";
      iniFile.removeKeys(profilesSection, key -> {
        int id = getDuckingProfileId(key);
        return id > 0 && profiles.stream().noneMatch(p -> p.getId() == id);
      });
      for (AltSound2DuckingProfile profile : profiles) {
        iniFile.set(profilesSection, DUCKING_PROFILE + profile.getId(),
            profile.getValues().stream().map(AltSoundDuckingProfileValue::toString).collect(Collectors.joining(", ")));
      }
    }
  }

  private static void saveSampleTypes(@NonNull AltSoundIniFile iniFile, @NonNull String section, @NonNull String key, @NonNull List<AltSound2SampleType> sampleTypes) {
    if (!sampleTypes.isEmpty() || iniFile.contains(section, key)) {
      iniFile.set(section, key, sampleTypes.stream().map(Enum::name).collect(Collectors.joining(", ")));
    }
  }
}
