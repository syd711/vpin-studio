package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.restclient.altsound.*;
import org.apache.commons.configuration2.INIConfiguration;
import org.apache.commons.configuration2.SubnodeConfiguration;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AltSound2Loader {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final Pattern PROFILE_VALUE = Pattern.compile("\\s*(\\w+)\\s*:\\s*([+-]?\\d+).*");

  private final INIConfiguration iniConfiguration;
  private final File gSoundCsv;

  AltSound2Loader(@NonNull INIConfiguration iniConfiguration, @NonNull File gSoundCsv) {
    this.iniConfiguration = iniConfiguration;
    this.gSoundCsv = gSoundCsv;
  }

  @NonNull
  public AltSound load() {
    AltSound altSound = new AltSound();
    altSound.setCsvFile(gSoundCsv);
    altSound.setName(gSoundCsv.getParentFile().getName());
    altSound.setFormat(AltSoundFormats.gsound);
    altSound.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(gSoundCsv.lastModified()), ZoneId.systemDefault()));

    SubnodeConfiguration systemSection = iniConfiguration.getSection("system");
    altSound.setRecordSoundCmds(isEnabled(systemSection, "record_sound_cmds"));
    altSound.setRomVolumeControl(isEnabled(systemSection, "rom_volume_ctrl"));
    loadSystemOptions(altSound, iniConfiguration);

    if (systemSection.containsKey("cmd_skip_count")) {
      altSound.setCommandSkipCount(AltSoundCsvFile.parseInt(systemSection.getString("cmd_skip_count")));
    }

    altSound.setMusic(loadGroup(iniConfiguration, "music"));
    altSound.setCallout(loadGroup(iniConfiguration, "callout"));
    altSound.setSfx(loadGroup(iniConfiguration, "sfx"));
    altSound.setSolo(loadGroup(iniConfiguration, "solo"));
    altSound.setOverlay(loadGroup(iniConfiguration, "overlay"));

    altSound.setMusicDuckingProfiles(loadGroupProfile(iniConfiguration, "music_ducking_profiles"));
    altSound.setCalloutDuckingProfiles(loadGroupProfile(iniConfiguration, "callout_ducking_profiles"));
    altSound.setSfxDuckingProfiles(loadGroupProfile(iniConfiguration, "sfx_ducking_profiles"));
    altSound.setSoloDuckingProfiles(loadGroupProfile(iniConfiguration, "solo_ducking_profiles"));
    altSound.setOverlayDuckingProfiles(loadGroupProfile(iniConfiguration, "overlay_ducking_profiles"));


    long size = gSoundCsv.length();
    Map<String, String> audioFiles = new HashMap<>();
    try {
      AltSoundCsvFile csv = AltSoundCsvFile.read(gSoundCsv);
      altSound.setHeaders(new ArrayList<>(csv.getHeaders()));
      altSound.setHeaderComments(csv.getHeaderComments());
      altSound.setTrailingComments(csv.getTrailingComments());

      for (AltSoundCsvFile.Row record : csv.getRows()) {
        if (StringUtils.isEmpty(record.get(4))) {
          LOG.warn("Skipped invalid ALT Sound entry {}", record.values());
          continue;
        }

        AltSoundEntry entry = new AltSoundEntry();
        entry.setId(record.get(0));
        entry.setChannel(record.get(1));
        entry.setGain(AltSoundCsvFile.parseInt(record.get(2)));
        entry.setDuck(AltSoundCsvFile.parseInt(record.get(3)));
        entry.setFilename(record.get(4));
        entry.setComments(new ArrayList<>(record.comments()));
        for (int i = 5; i < csv.getHeaders().size(); i++) {
          entry.getAdditionalValues().put(csv.getHeaders().get(i).toUpperCase(), record.get(i));
        }

        File audioFile = new File(gSoundCsv.getParentFile(), entry.getFilename());
        entry.setExists(audioFile.isFile());
        if (entry.isExists()) {
          entry.setSize(audioFile.length());
          if (audioFiles.put(entry.getFilename(), entry.getFilename()) == null) {
            size += audioFile.length();
          }
        }
        else {
          altSound.setMissingAudioFiles(true);
        }

        altSound.getEntries().add(entry);
      }

      altSound.setFilesize(size);
      altSound.setFiles(audioFiles.size());
    }
    catch (Exception e) {
      LOG.error("Failed to read g-sound CSV {}: {}", gSoundCsv.getAbsolutePath(), e.getMessage(), e);
    }

    return altSound;
  }

  /**
   * The options of the altsound.ini that apply to all formats.
   */
  static void loadSystemOptions(@NonNull AltSound altSound, @NonNull INIConfiguration iniConfiguration) {
    SubnodeConfiguration systemSection = iniConfiguration.getSection("system");
    altSound.setNewSoundCommands(isEnabled(systemSection, "new_sound_commands"));
    altSound.setUseLoopPoints(isEnabled(systemSection, "use_loop_points"));
  }

  /**
   * The ALT sound processor only accepts "1".
   */
  private static boolean isEnabled(@NonNull SubnodeConfiguration section, @NonNull String key) {
    return "1".equals(StringUtils.trim(section.getString(key)));
  }

  @NonNull
  private List<AltSound2DuckingProfile> loadGroupProfile(INIConfiguration iniConfiguration, String profileName) {
    List<AltSound2DuckingProfile> profiles = new ArrayList<>();

    if (!iniConfiguration.getSections().contains(profileName)) {
      return profiles;
    }

    AltSound2SampleType sampleType = AltSound2SampleType.valueOf(profileName.substring(0, profileName.indexOf("_")));

    SubnodeConfiguration section = iniConfiguration.getSection(profileName);
    Iterator<String> keys = section.getKeys();
    while (keys.hasNext()) {
      String key = keys.next();
      int id = AltSound2Writer.getDuckingProfileId(key);
      if (id <= 0) {
        continue;
      }

      AltSound2DuckingProfile profile = new AltSound2DuckingProfile();
      profile.setId(id);
      profile.setType(sampleType);
      profile.setValues(toDuckingProfileValues(section.getString(key)));
      profiles.add(profile);
    }
    profiles.sort(Comparator.comparingInt(AltSound2DuckingProfile::getId));

    return profiles;
  }

  private List<AltSoundDuckingProfileValue> toDuckingProfileValues(String profileValue) {
    List<AltSoundDuckingProfileValue> values = new ArrayList<>();
    for (String s : StringUtils.defaultString(profileValue).split(",")) {
      if (StringUtils.isBlank(s)) {
        continue;
      }
      // same as the ALT sound library: blanks and the case are ignored
      Matcher matcher = PROFILE_VALUE.matcher(s);
      AltSound2SampleType sampleType = matcher.matches() ? toSampleType(matcher.group(1)) : null;
      if (sampleType == null) {
        LOG.warn("Skipped invalid ducking value \"{}\" of \"{}\"", s, profileValue);
        continue;
      }
      AltSoundDuckingProfileValue value = new AltSoundDuckingProfileValue();
      value.setSampleType(sampleType);
      value.setVolume(Math.max(0, Math.min(100, AltSoundCsvFile.parseInt(matcher.group(2)))));
      values.add(value);
    }
    return values;
  }

  @Nullable
  private AltSound2Group loadGroup(INIConfiguration iniConfiguration, String name) {
    if (!iniConfiguration.getSections().contains(name)) {
      return null;
    }

    SubnodeConfiguration section = iniConfiguration.getSection(name);
    AltSound2Group group = new AltSound2Group();
    try {
      group.setName(AltSound2SampleType.valueOf(name));
    }
    catch (Exception e) {
      //ignore
    }

    if (!StringUtils.isBlank(section.getString("group_vol"))) {
      group.setGroupVol(AltSoundCsvFile.parseInt(section.getString("group_vol")));
    }
    if (section.containsKey("ducks")) {
      group.setDucks(toSampleTypes(section.getString("ducks")));
    }
    if (section.containsKey("stops")) {
      group.setStops(toSampleTypes(section.getString("stops")));
    }
    if (section.containsKey("pauses")) {
      group.setPauses(toSampleTypes(section.getString("pauses")));
    }
    return group;
  }

  private List<AltSound2SampleType> toSampleTypes(String value) {
    List<AltSound2SampleType> altSound2SampleTypes = new ArrayList<>();
    for (String s : StringUtils.defaultString(value).split(",")) {
      AltSound2SampleType sampleType = toSampleType(s);
      if (sampleType != null) {
        altSound2SampleTypes.add(sampleType);
      }
    }

    return altSound2SampleTypes;
  }

  @Nullable
  private static AltSound2SampleType toSampleType(String name) {
    for (AltSound2SampleType sampleType : AltSound2SampleType.values()) {
      if (sampleType.name().equalsIgnoreCase(StringUtils.trim(name))) {
        return sampleType;
      }
    }
    return null;
  }
}
