package de.mephisto.vpin.connectors.mania.model;

import java.util.Date;

/**
 * An unlocked achievement of an account. The key is sha1(title)[:12].
 */
public class AchievementUnlock {
  public String achKey;
  public String title;
  /** null for global achievements */
  public String rom;
  /** "global" or "rom" */
  public String scope;
  public String vpsTableId;
  public String vpsVersionId;
  public Date unlockedAt;
  /** "studio" or "firebase" */
  public String source;
}
