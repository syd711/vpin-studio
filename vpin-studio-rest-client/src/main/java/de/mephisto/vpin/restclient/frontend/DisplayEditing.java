package de.mephisto.vpin.restclient.frontend;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.ArrayList;
import java.util.List;

/**
 * How the size and position of a {@link FrontendPlayerDisplay} can be changed, see {@link DisplayUpdate}.
 */
public class DisplayEditing {
  private DisplayUpdate.Target target;
  private int emulatorId;

  /**
   * The id of the {@link DisplayArea} the display is placed in
   */
  private int areaId;
  private List<DisplayArea> areas = new ArrayList<>();

  /**
   * True if only the size is configurable
   */
  private boolean sizeOnly;

  /**
   * True if the display must be completely inside of its area
   */
  private boolean insideArea;

  /**
   * True if the display can be switched to fullscreen
   */
  private boolean fullscreenSupported;
  private boolean fullscreen;

  public static DisplayEditing withFullscreen(boolean fullscreen) {
    DisplayEditing editing = new DisplayEditing();
    editing.setFullscreenSupported(true);
    editing.setFullscreen(fullscreen);
    return editing;
  }

  @JsonIgnore
  public DisplayArea getArea(int id) {
    return areas.stream().filter(a -> a.getId() == id).findFirst().orElse(null);
  }

  public DisplayUpdate.Target getTarget() {
    return target;
  }

  public void setTarget(DisplayUpdate.Target target) {
    this.target = target;
  }

  public int getEmulatorId() {
    return emulatorId;
  }

  public void setEmulatorId(int emulatorId) {
    this.emulatorId = emulatorId;
  }

  public int getAreaId() {
    return areaId;
  }

  public void setAreaId(int areaId) {
    this.areaId = areaId;
  }

  public List<DisplayArea> getAreas() {
    return areas;
  }

  public void setAreas(List<DisplayArea> areas) {
    this.areas = areas;
  }

  public boolean isSizeOnly() {
    return sizeOnly;
  }

  public void setSizeOnly(boolean sizeOnly) {
    this.sizeOnly = sizeOnly;
  }

  public boolean isInsideArea() {
    return insideArea;
  }

  public void setInsideArea(boolean insideArea) {
    this.insideArea = insideArea;
  }

  public boolean isFullscreenSupported() {
    return fullscreenSupported;
  }

  public void setFullscreenSupported(boolean fullscreenSupported) {
    this.fullscreenSupported = fullscreenSupported;
  }

  public boolean isFullscreen() {
    return fullscreen;
  }

  public void setFullscreen(boolean fullscreen) {
    this.fullscreen = fullscreen;
  }
}
