package de.mephisto.vpin.server.frontend.standalone;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;

/**
 * The configuration of a VPX installation of the Standalone mode, see {@link StandaloneEmulatorStore}.
 * Empty values are null, the defaults are resolved by the {@link StandaloneConnector}.
 */
@Entity
@Table(name = "Emulators")
public class StandaloneEmulator {
  @Id
  @Column(name = "id", nullable = false, unique = true)
  private int id;

  private String name;

  private String description;

  private String installationDir;

  /**
   * null for the "Tables" folder of the installation folder
   */
  private String tablesDir;

  /**
   * absolute or relative to the installation folder, null to detect it
   */
  private String executable;

  @Column(nullable = false)
  private boolean enabled = true;

  /**
   * Deleted emulators are kept, so that their id is not used again: the ids of games, and with them highscores and
   * competitions, are derived from it.
   */
  @Column(nullable = false)
  private boolean deleted;

  public StandaloneEmulator() {
  }

  public StandaloneEmulator(int id) {
    this.id = id;
  }

  public int getId() {
    return id;
  }

  public void setId(int id) {
    this.id = id;
  }

  @Nullable
  public String getName() {
    return name;
  }

  public void setName(@Nullable String name) {
    this.name = name;
  }

  @Nullable
  public String getDescription() {
    return description;
  }

  public void setDescription(@Nullable String description) {
    this.description = description;
  }

  @Nullable
  public String getInstallationDir() {
    return installationDir;
  }

  public void setInstallationDir(@Nullable String installationDir) {
    this.installationDir = installationDir;
  }

  @Nullable
  public String getTablesDir() {
    return tablesDir;
  }

  public void setTablesDir(@Nullable String tablesDir) {
    this.tablesDir = tablesDir;
  }

  @Nullable
  public String getExecutable() {
    return executable;
  }

  public void setExecutable(@Nullable String executable) {
    this.executable = executable;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public boolean isDeleted() {
    return deleted;
  }

  public void setDeleted(boolean deleted) {
    this.deleted = deleted;
  }
}
