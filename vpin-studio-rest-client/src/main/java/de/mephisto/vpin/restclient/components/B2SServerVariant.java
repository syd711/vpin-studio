package de.mephisto.vpin.restclient.components;

/**
 * The B2S servers, both use the same file names, so only one of them can be installed.
 */
public enum B2SServerVariant {
  /** github.com/vpinball/b2s-backglass, loads .directb2s files */
  STANDARD,
  /** github.com/KWildman69/B2S-Pro, loads .B2SPro and .directb2s files */
  PRO
}
