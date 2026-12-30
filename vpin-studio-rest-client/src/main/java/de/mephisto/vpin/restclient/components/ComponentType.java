package de.mephisto.vpin.restclient.components;

import de.mephisto.vpin.restclient.system.FeaturesInfo;

import java.util.Arrays;

public enum ComponentType {
  //do not change order of declaration, ordinal is used in DB
  vpinmame(1), vpinball(0), b2sbackglass(2), freezy(3), flexdmd(4), serum(5), doflinx(6), dof(7), vpmu(8), rom2altsound(9);

  /**
   * The order for display
   */
  private int order;

  ComponentType(int order) {
    this.order = order;
  }

  public int getOrder() {
    return order;
  }

  public static ComponentType[] getValues() {
    return new ComponentType[]{vpinmame, vpinball, b2sbackglass, freezy, flexdmd, doflinx, dof, vpmu, rom2altsound};
  }

  /**
   * @return the components that are not turned off by a feature flag
   */
  public static ComponentType[] getValues(FeaturesInfo features) {
    return Arrays.stream(getValues()).filter(type -> type.isEnabled(features)).toArray(ComponentType[]::new);
  }

  public boolean isEnabled(FeaturesInfo features) {
    return switch (this) {
      case vpinball -> true;
      case vpmu -> features.VPMU_ENABLED;
      case rom2altsound -> features.ROM2ALTSOUND_ENABLED;
      case vpinmame, b2sbackglass, freezy, flexdmd, serum, doflinx, dof -> features.WINDOWS_COMPONENTS_ENABLED;
    };
  }

  @Override
  public String toString() {
      return switch (this) {
          case vpinmame -> "VPin MAME";
          case vpinball -> "Visual Pinball";
          case b2sbackglass -> "Backglass Server";
          case freezy -> "Freezy";
          case flexdmd -> "FlexDMD";
          case serum -> "Serum";
          case dof -> "DOF";
          case doflinx -> "DOFLinx";
          case vpmu -> "VPMU";
          case rom2altsound -> "rom2altsound";
          default -> throw new UnsupportedOperationException("Invalid component type " + this);
      };
  }
}
