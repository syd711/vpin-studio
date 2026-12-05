package de.mephisto.vpin.commons.utils;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import javafx.scene.image.Image;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;

/**
 * Avatar images of built-in players for the cabinet views (pause menu, notifications).
 */
public class PlayerAvatars {
  private final static Logger LOG = LoggerFactory.getLogger(PlayerAvatars.class);

  /**
   * @return the raw avatar bytes of the player, null if the player has no avatar
   */
  @Nullable
  public static byte[] loadAvatarBytes(@NonNull VPinStudioClient client, @NonNull PlayerRepresentation player) {
    try {
      if (player.getAvatar() != null && player.getAvatar().getUuid() != null) {
        ByteArrayInputStream in = client.getAssetService().getAsset(AssetType.AVATAR, player.getAvatar().getUuid());
        if (in != null) {
          return in.readAllBytes();
        }
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to load the avatar of {}: {}", player.getName(), e.getMessage());
    }
    return null;
  }

  /**
   * @return a round avatar badge: the avatar image, or the initials if the player has no avatar
   */
  @Nullable
  public static Image createBadge(@NonNull VPinStudioClient client, @NonNull PlayerRepresentation player) {
    byte[] bytes = loadAvatarBytes(client, player);
    if (bytes != null) {
      Image image = CommonImageUtil.createAvatarFromBytes(bytes);
      if (image != null) {
        return image;
      }
    }
    return CommonImageUtil.createAvatar(StringUtils.defaultString(player.getInitials()));
  }
}
