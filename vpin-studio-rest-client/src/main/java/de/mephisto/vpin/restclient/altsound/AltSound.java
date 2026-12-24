package de.mephisto.vpin.restclient.altsound;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.mephisto.vpin.restclient.validation.ValidationState;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public class AltSound {
  private String name;
  private String format;
  private List<AltSoundEntry> entries = new ArrayList<>();
  private List<String> headers = new ArrayList<>();
  private int files;
  private long filesize;
  private OffsetDateTime modificationDate;
  private boolean missingAudioFiles;
  private List<ValidationState> validationStates;

  private int gameId;
  private String folder;

  //altsound2
  private int commandSkipCount;
  private boolean recordSoundCmds;
  private boolean romVolumeControl;

  //both formats, VPX 10.9 / PinMAME 3.7 and later
  private boolean newSoundCommands;
  private boolean useLoopPoints;

  //the comment lines above the header and below the last row of the CSV file
  private List<String> headerComments = new ArrayList<>();
  private List<String> trailingComments = new ArrayList<>();

  private File csvFile;

  private AltSound2Group music;
  private List<AltSound2DuckingProfile> musicDuckingProfiles = new ArrayList<>();

  private AltSound2Group callout;
  private List<AltSound2DuckingProfile> calloutDuckingProfiles = new ArrayList<>();

  private AltSound2Group sfx;
  private List<AltSound2DuckingProfile> sfxDuckingProfiles = new ArrayList<>();

  private AltSound2Group solo;
  private List<AltSound2DuckingProfile> soloDuckingProfiles = new ArrayList<>();

  private AltSound2Group overlay;
  private List<AltSound2DuckingProfile> overlayDuckingProfiles = new ArrayList<>();

  /**
   * new_sound_commands of the altsound.ini: the pack is made for the real sound commands of the game.
   */
  public boolean isNewSoundCommands() {
    return newSoundCommands;
  }

  public void setNewSoundCommands(boolean newSoundCommands) {
    this.newSoundCommands = newSoundCommands;
  }

  /**
   * use_loop_points of the altsound.ini: looping samples repeat only the loop stored in the audio file.
   */
  public boolean isUseLoopPoints() {
    return useLoopPoints;
  }

  public void setUseLoopPoints(boolean useLoopPoints) {
    this.useLoopPoints = useLoopPoints;
  }

  public List<String> getHeaderComments() {
    return headerComments;
  }

  public void setHeaderComments(List<String> headerComments) {
    this.headerComments = headerComments != null ? headerComments : new ArrayList<>();
  }

  public List<String> getTrailingComments() {
    return trailingComments;
  }

  public void setTrailingComments(List<String> trailingComments) {
    this.trailingComments = trailingComments != null ? trailingComments : new ArrayList<>();
  }

  public String getFolder() {
    return folder;
  }

  public void setFolder(String folder) {
    this.folder = folder;
  }

  public int getGameId() {
    return gameId;
  }

  public void setGameId(int gameId) {
    this.gameId = gameId;
  }

  public int getCommandSkipCount() {
    return commandSkipCount;
  }

  public void setCommandSkipCount(int commandSkipCount) {
    this.commandSkipCount = commandSkipCount;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  @JsonIgnore
  @Nullable
  public File getCsvFile() {
    return csvFile;
  }

  public void setCsvFile(File csvFile) {
    this.csvFile = csvFile;
  }

  public boolean isRecordSoundCmds() {
    return recordSoundCmds;
  }

  public void setRecordSoundCmds(boolean recordSoundCmds) {
    this.recordSoundCmds = recordSoundCmds;
  }

  public boolean isRomVolumeControl() {
    return romVolumeControl;
  }

  public void setRomVolumeControl(boolean romVolumeControl) {
    this.romVolumeControl = romVolumeControl;
  }

  public AltSound2Group getMusic() {
    return music;
  }

  public void setMusic(AltSound2Group music) {
    this.music = music;
  }

  public List<AltSound2DuckingProfile> getMusicDuckingProfiles() {
    return musicDuckingProfiles;
  }

  public void setMusicDuckingProfiles(List<AltSound2DuckingProfile> musicDuckingProfiles) {
    this.musicDuckingProfiles = musicDuckingProfiles;
  }

  public AltSound2Group getCallout() {
    return callout;
  }

  public void setCallout(AltSound2Group callout) {
    this.callout = callout;
  }

  public List<AltSound2DuckingProfile> getCalloutDuckingProfiles() {
    return calloutDuckingProfiles;
  }

  public void setCalloutDuckingProfiles(List<AltSound2DuckingProfile> calloutDuckingProfiles) {
    this.calloutDuckingProfiles = calloutDuckingProfiles;
  }

  public AltSound2Group getSfx() {
    return sfx;
  }

  public void setSfx(AltSound2Group sfx) {
    this.sfx = sfx;
  }

  public List<AltSound2DuckingProfile> getSfxDuckingProfiles() {
    return sfxDuckingProfiles;
  }

  public void setSfxDuckingProfiles(List<AltSound2DuckingProfile> sfxDuckingProfiles) {
    this.sfxDuckingProfiles = sfxDuckingProfiles;
  }

  public AltSound2Group getSolo() {
    return solo;
  }

  public void setSolo(AltSound2Group solo) {
    this.solo = solo;
  }

  public List<AltSound2DuckingProfile> getSoloDuckingProfiles() {
    return soloDuckingProfiles;
  }

  public void setSoloDuckingProfiles(List<AltSound2DuckingProfile> soloDuckingProfiles) {
    this.soloDuckingProfiles = soloDuckingProfiles;
  }

  public AltSound2Group getOverlay() {
    return overlay;
  }

  public void setOverlay(AltSound2Group overlay) {
    this.overlay = overlay;
  }

  public List<AltSound2DuckingProfile> getOverlayDuckingProfiles() {
    return overlayDuckingProfiles;
  }

  public void setOverlayDuckingProfiles(List<AltSound2DuckingProfile> overlayDuckingProfiles) {
    this.overlayDuckingProfiles = overlayDuckingProfiles;
  }

  public String getFormat() {
    return format;
  }

  public void setFormat(String format) {
    this.format = format;
  }

  public List<ValidationState> getValidationStates() {
    return validationStates;
  }

  public void setValidationStates(List<ValidationState> validationStates) {
    this.validationStates = validationStates;
  }

  public boolean isMissingAudioFiles() {
    return missingAudioFiles;
  }

  public void setMissingAudioFiles(boolean missingAudioFiles) {
    this.missingAudioFiles = missingAudioFiles;
  }

  public List<String> getHeaders() {
    return headers;
  }

  public void setHeaders(List<String> headers) {
    this.headers = headers;
  }

  public OffsetDateTime getModificationDate() {
    return modificationDate;
  }

  public void setModificationDate(OffsetDateTime modificationDate) {
    this.modificationDate = modificationDate;
  }

  public int getFiles() {
    return files;
  }

  public void setFiles(int files) {
    this.files = files;
  }

  public long getFilesize() {
    return filesize;
  }

  public void setFilesize(long filesize) {
    this.filesize = filesize;
  }

  public List<AltSoundEntry> getEntries() {
    return entries;
  }

  public void setEntries(List<AltSoundEntry> entries) {
    this.entries = entries;
  }

  public String toCSV() {
    StringBuilder builder = new StringBuilder();
    appendLines(builder, headerComments);
    builder.append("\"");
    builder.append(String.join("\",\"", this.headers.isEmpty() ? AltSoundEntry.DEFAULT_HEADERS : this.headers));
    builder.append("\"");
    builder.append("\n");

    for (AltSoundEntry entry : this.entries) {
      appendLines(builder, entry.getComments());
      builder.append(entry.toCSV(this));
      builder.append("\n");
    }
    appendLines(builder, trailingComments);

    return builder.toString();
  }

  public String toGSoundCSV() {
    StringBuilder builder = new StringBuilder();
    appendLines(builder, headerComments);
    builder.append(this.headers.isEmpty() ? "ID,TYPE,GAIN,DUCKING_PROFILE,FNAME" : String.join(",", this.headers));
    builder.append("\n");

    for (AltSoundEntry entry : this.entries) {
      appendLines(builder, entry.getComments());
      builder.append(entry.toGSoundCSV(this));
      builder.append("\n");
    }
    appendLines(builder, trailingComments);

    return builder.toString();
  }

  private static void appendLines(StringBuilder builder, List<String> lines) {
    for (String line : lines) {
      builder.append(line);
      builder.append("\n");
    }
  }

  public List<AltSound2DuckingProfile> getProfiles(AltSound2SampleType sampleType) {
    return switch (sampleType) {
      case sfx -> getSfxDuckingProfiles();
      case music -> getMusicDuckingProfiles();
      case callout -> getCalloutDuckingProfiles();
      case solo -> getSoloDuckingProfiles();
      case overlay -> getOverlayDuckingProfiles();
      default -> throw new UnsupportedOperationException("Invalid sample type");
    };
  }

  public AltSound2DuckingProfile getProfile(AltSound2SampleType sampleType, int id) {
    return switch (sampleType) {
      case sfx -> getSfxDuckingProfiles().stream().filter(p -> p.getId() == id).findFirst().orElse(null);
      case music -> getMusicDuckingProfiles().stream().filter(p -> p.getId() == id).findFirst().orElse(null);
      case callout -> getCalloutDuckingProfiles().stream().filter(p -> p.getId() == id).findFirst().orElse(null);
      case solo -> getSoloDuckingProfiles().stream().filter(p -> p.getId() == id).findFirst().orElse(null);
      case overlay -> getOverlayDuckingProfiles().stream().filter(p -> p.getId() == id).findFirst().orElse(null);
      default -> throw new UnsupportedOperationException("Invalid sample type");
    };
  }

  public void addProfile(AltSound2DuckingProfile profile) {
    switch (profile.getType()) {
      case sfx -> getSfxDuckingProfiles().add(profile);
      case music -> getMusicDuckingProfiles().add(profile);
      case callout -> getCalloutDuckingProfiles().add(profile);
      case solo -> getSoloDuckingProfiles().add(profile);
      case overlay -> getOverlayDuckingProfiles().add(profile);
      default -> throw new UnsupportedOperationException("Invalid sample type");
    }
  }

  /**
   * Deletes the profile, the samples that use it are reset to the default profile. A sample type without any profile
   * must not duck others, the pack would not be loaded anymore.
   */
  public void removeProfile(AltSound2DuckingProfile profile) {
    List<AltSound2DuckingProfile> profiles = getProfiles(profile.getType());
    profiles.remove(profile);
    for (AltSoundEntry entry : entries) {
      if (profile.getType().name().equalsIgnoreCase(entry.getChannel()) && entry.getDuck() == profile.getId()) {
        entry.setDuck(0);
      }
    }
    AltSound2Group group = getGroup(profile.getType());
    if (profiles.isEmpty() && group != null) {
      group.setDucks(new ArrayList<>());
    }
  }

  /**
   * Creates the first profile of a sample type that ducks others but has no profile: the pack would not be loaded.
   */
  public void ensureDuckingProfile(AltSound2SampleType sampleType) {
    AltSound2Group group = getGroup(sampleType);
    List<AltSound2DuckingProfile> profiles = getProfiles(sampleType);
    if (group == null || group.getDucks().isEmpty() || !profiles.isEmpty()) {
      return;
    }
    AltSound2DuckingProfile profile = new AltSound2DuckingProfile();
    profile.setId(1);
    profile.setType(sampleType);
    group.getDucks().forEach(duck -> profile.addProfileValue(duck, AltSound2DuckingProfile.DEFAULT_VOLUME));
    profiles.add(profile);
  }

  public AltSound2Group getGroup(AltSound2SampleType sampleType) {
    return switch (sampleType) {
      case sfx -> sfx;
      case music -> music;
      case callout -> callout;
      case solo -> solo;
      case overlay -> overlay;
      default -> throw new UnsupportedOperationException("Invalid sample type");
    };
  }

  public void removeDuckingProfileValue(AltSound2SampleType profileListType, AltSound2SampleType typeToRemove) {
    switch (profileListType) {
      case sfx -> getSfxDuckingProfiles().forEach(p -> p.removeProfileValue(typeToRemove));
      case callout -> getCalloutDuckingProfiles().forEach(p -> p.removeProfileValue(typeToRemove));
      case overlay -> getOverlayDuckingProfiles().forEach(p -> p.removeProfileValue(typeToRemove));
    }
  }

  public void addDuckingProfileValue(AltSound2SampleType profileListType, AltSound2SampleType typeToAdd) {
    switch (profileListType) {
      case sfx -> getSfxDuckingProfiles().forEach(p -> p.addProfileValue(typeToAdd, AltSound2DuckingProfile.DEFAULT_VOLUME));
      case callout -> getCalloutDuckingProfiles().forEach(p -> p.addProfileValue(typeToAdd, AltSound2DuckingProfile.DEFAULT_VOLUME));
      case overlay -> getOverlayDuckingProfiles().forEach(p -> p.addProfileValue(typeToAdd, AltSound2DuckingProfile.DEFAULT_VOLUME));
    }
  }
}
