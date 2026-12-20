package de.mephisto.vpin.server.backups.adapters;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.preferences.BackupSettings;
import de.mephisto.vpin.server.backups.BackupSourceAdapter;
import de.mephisto.vpin.server.backups.adapters.vpa.TableBackupAdapterVpa;
import de.mephisto.vpin.server.backups.adapters.vpa.VpaService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class TableBackupAdapterFactory {
  private final static Logger LOG = LoggerFactory.getLogger(TableBackupAdapterFactory.class);

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private VpaService vpaService;

  @Autowired
  private PreferencesService preferencesService;

  /**
   * @return true if the table a backup manifest was made of is still installed (its emulator and game file name)
   */
  public boolean isSourceTableInstalled(@Nullable TableDetails manifest) {
    if (manifest == null || manifest.getEmulatorId() <= 0 || manifest.getGameFileName() == null) {
      return false;
    }
    String fileName = manifest.getGameFileName();
    return frontendService.getGameByFilename(manifest.getEmulatorId(), fileName) != null
        || (fileName.contains("/") && frontendService.getGameByFilename(manifest.getEmulatorId(), fileName.replace('/', '\\')) != null);
  }

  /**
   * @param locale the locale of the job messages, resolved by the caller since the backup runs on a worker thread
   */
  @Nullable
  public TableBackupAdapter createAdapter(@NonNull Game game, @NonNull BackupSourceAdapter sourceAdapter, @NonNull Locale locale) {
    try {
      TableDetails tableDetails = frontendService.getTableDetails(game.getId());
      if (tableDetails == null) {
        // filled with the game data when the manifest is written
        tableDetails = new TableDetails();
      }
      BackupSettings backupSettings = preferencesService.getJsonPreference(PreferenceNames.BACKUP_SETTINGS, BackupSettings.class);
      return new TableBackupAdapterVpa(vpaService, sourceAdapter, game, tableDetails, backupSettings, locale, this::isSourceTableInstalled);
    }
    catch (Exception e) {
      LOG.error("Failed to create backup adapter: {}", e.getMessage(), e);
      return null;
    }
  }
}
