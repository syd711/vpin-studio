package de.mephisto.vpin.commons.utils;

import org.apache.commons.text.similarity.JaroWinklerDistance;

public class StringSimilarity {
  public static double getSimilarity(String s1, String s2) {
    JaroWinklerDistance jwd = new JaroWinklerDistance();
    return jwd.apply(s1, s2);
  }
}
