package de.mephisto.vpin.ui.players.dialogs;

import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.AccountVisibility;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.restclient.assets.AssetRepresentation;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import javafx.application.Platform;
import javafx.scene.layout.Pane;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.FutureTask;

import static de.mephisto.vpin.ui.Studio.*;

/**
 * Saves the player edited in the {@link PlayerDialogController}.
 * <p>
 * Results: the saved {@link PlayerRepresentation} on success, followed by a warning String if the VPin Mania account
 * could not be updated. Only an error String if the player itself could not be saved.
 */
public class PlayerSaveProgressModel extends ProgressModel<PlayerRepresentation> {
  private final static Logger LOG = LoggerFactory.getLogger(PlayerSaveProgressModel.class);

  private final List<PlayerRepresentation> players;
  private final Iterator<PlayerRepresentation> playerIterator;

  private final boolean syncMania;
  private final boolean maniaPlayer;
  private final String maniaName;
  private final AccountVisibility visibility;
  private final long avatarAssetId;
  private final Pane avatarStack;
  private File avatarFile;

  /**
   * @param syncMania     false to leave the VPin Mania account untouched (Mania disabled, no cabinet or the account
   *                      could not be loaded)
   * @param avatarFile    the new avatar image, null if the avatar has not been changed
   * @param avatarAssetId the id of the avatar asset to overwrite, -1 to create a new asset
   */
  public PlayerSaveProgressModel(@NonNull PlayerRepresentation player, boolean syncMania, boolean maniaPlayer, String maniaName,
                                 AccountVisibility visibility, @Nullable File avatarFile, long avatarAssetId, Pane avatarStack) {
    super(Messages.get("players.players.saving_player"));
    this.players = List.of(player);
    this.playerIterator = players.iterator();
    this.syncMania = syncMania;
    this.maniaPlayer = maniaPlayer;
    this.maniaName = maniaName;
    this.visibility = visibility;
    this.avatarFile = avatarFile;
    this.avatarAssetId = avatarAssetId;
    this.avatarStack = avatarStack;
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return players.size();
  }

  @Override
  public boolean isIndeterminate() {
    return true;
  }

  @Override
  public boolean hasNext() {
    return this.playerIterator.hasNext();
  }

  @Override
  public PlayerRepresentation getNext() {
    return playerIterator.next();
  }

  @Override
  public String nextToString(PlayerRepresentation player) {
    return "";
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, PlayerRepresentation player) {
    PlayerRepresentation saved;
    try {
      if (player.getAvatar() == null && this.avatarFile == null) {
        // no image selected: the initials preview becomes the avatar
        this.avatarFile = generateAvatarFile();
      }
      if (this.avatarFile != null) {
        uploadAvatar(player, this.avatarFile);
      }
      saved = client.getPlayerService().savePlayer(player);
    }
    catch (Exception ex) {
      LOG.error("Failed to save player: {}", ex.getMessage(), ex);
      progressResultModel.getResults().add(Messages.get("players.player_edit.save_failed", String.valueOf(ex.getMessage())));
      return;
    }

    String maniaError = null;
    if (syncMania) {
      try {
        String uuid = saved.getManiaAccountUuid();
        updateManiaAccount(saved);
        if (!Objects.equals(uuid, saved.getManiaAccountUuid())) {
          saved = client.getPlayerService().savePlayer(saved);
        }
      }
      catch (Exception e) {
        LOG.error("Failed to update VPin Mania account of {}: {}", saved.getName(), e.getMessage(), e);
        maniaError = Messages.get("players.player_edit.mania_failed", String.valueOf(e.getMessage()));
      }
    }
    if (Features.MANIA_ENABLED) {
      client.getManiaService().clearCache();
    }

    client.getDiscordService().clearCache();
    client.getImageCache().clearCache();
    client.getGameService().clearCache();
    client.getFrontendService().clearCache();

    progressResultModel.getResults().add(saved);
    EventManager.getInstance().notifyPlayersChanged();
    if (maniaError != null) {
      progressResultModel.getResults().add(maniaError);
    }
  }

  /**
   * Takes a snapshot of the avatar preview, must not be called on the FX thread.
   */
  @Nullable
  private File generateAvatarFile() throws Exception {
    FutureTask<File> futureTask = new FutureTask<>(() -> WidgetFactory.snapshot(avatarStack));
    Platform.runLater(futureTask);
    try {
      return futureTask.get();
    }
    catch (Exception e) {
      LOG.error("Failed to create avatar snapshot: {}", e.getMessage(), e);
      return null;
    }
  }

  /**
   * Updates, creates or deletes the VPin Mania account and sets the resulting account uuid on the player.
   */
  private void updateManiaAccount(@NonNull PlayerRepresentation player) throws Exception {
    Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
    if (cabinet == null) {
      throw new IllegalStateException(Messages.get("players.player_edit.mania_no_cabinet"));
    }

    String uuid = player.getManiaAccountUuid();
    Account maniaAccount = StringUtils.isEmpty(uuid) ? null : findManiaAccount(uuid);

    if (!maniaPlayer) {
      if (maniaAccount != null) {
        // fail before the uuid is reset, so the link is kept and the deletion can be retried
        if (!maniaClient.getAccountClient().deleteAccount(cabinet.getId(), maniaAccount.getId())) {
          throw new IllegalStateException(Messages.get("players.player_edit.mania_delete_failed"));
        }
        LOG.info("Deleted VPin Mania account {} of {}", uuid, player.getName());
      }
      player.setManiaAccountUuid(null);
      return;
    }

    String displayName = StringUtils.isEmpty(maniaName) ? player.getName() : maniaName;
    if (maniaAccount != null) {
      maniaAccount.setVisibility(visibility);
      maniaAccount.setDisplayName(displayName);
      maniaAccount.setInitials(player.getInitials());

      Account update = maniaClient.getAccountClient().update(cabinet.getId(), maniaAccount);
      if (update != null) {
        if (this.avatarFile != null) {
          maniaClient.getAccountClient().updateAvatar(cabinet.getId(), maniaAccount, this.avatarFile, null);
        }
        return;
      }
      LOG.warn("Update of VPin Mania account {} failed, registering a new one.", uuid);
    }

    Account account = player.toManiaAccount();
    account.setUuid(maniaAccount != null ? maniaAccount.getUuid() : null);
    account.setDisplayName(displayName);
    account.setVisibility(visibility);
    File accountAvatar = this.avatarFile != null ? this.avatarFile : generateAvatarFile();
    Account registered = maniaClient.getAccountClient().create(cabinet.getId(), account, accountAvatar, null);
    if (registered == null) {
      throw new IllegalStateException(Messages.get("players.player_edit.mania_register_failed"));
    }
    player.setManiaAccountUuid(registered.getUuid());
  }

  /**
   * Unlike AccountClient#getAccountByUuid this throws if VPin Mania can not be reached, so an outage is never mistaken
   * for a deleted account.
   *
   * @return the account or null if it does not exist (anymore)
   */
  @Nullable
  public static Account findManiaAccount(@NonNull String uuid) {
    return maniaClient.getAccountClient().searchAccounts(uuid).stream()
        .filter(a -> uuid.equals(a.getUuid()))
        .findFirst().orElse(null);
  }

  private void uploadAvatar(PlayerRepresentation player, File file) throws Exception {
    AssetRepresentation asset = client.getAssetService().uploadAsset(file, avatarAssetId, 300, AssetType.AVATAR, null);
    player.setAvatar(asset);
  }
}
