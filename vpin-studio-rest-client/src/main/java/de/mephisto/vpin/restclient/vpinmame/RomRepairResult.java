package de.mephisto.vpin.restclient.vpinmame;

import java.util.ArrayList;
import java.util.List;

/**
 * The result of the search for the missing files of a ROM.
 */
public class RomRepairResult {

  public enum Status {
    /** the files have been copied, see {@link #getSources()} */
    REPAIRED,
    /** the ROM has all files already */
    COMPLETE,
    /** no other ROM file has the missing files, nothing has been changed */
    NOT_FOUND,
    /** PinMAME does not know the ROM */
    UNKNOWN_ROM
  }

  private Status status;
  private String rom;
  private List<String> sources = new ArrayList<>();
  private List<String> targets = new ArrayList<>();
  private List<String> missingFiles = new ArrayList<>();

  public Status getStatus() {
    return status;
  }

  public void setStatus(Status status) {
    this.status = status;
  }

  public String getRom() {
    return rom;
  }

  public void setRom(String rom) {
    this.rom = rom;
  }

  /** the absolute paths of the copied files */
  public List<String> getSources() {
    return sources;
  }

  public void setSources(List<String> sources) {
    this.sources = sources;
  }

  /** the absolute paths of the new files, in the order of the sources */
  public List<String> getTargets() {
    return targets;
  }

  public void setTargets(List<String> targets) {
    this.targets = targets;
  }

  public List<String> getMissingFiles() {
    return missingFiles;
  }

  public void setMissingFiles(List<String> missingFiles) {
    this.missingFiles = missingFiles;
  }
}
