package de.mephisto.vpin.server.players;

import de.mephisto.vpin.commons.fx.notifications.Notification;
import de.mephisto.vpin.commons.fx.notifications.NotificationFactory;
import de.mephisto.vpin.commons.utils.CommonImageUtil;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.server.assets.Asset;
import de.mephisto.vpin.server.frontend.FrontendStatusChangeListener;
import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import de.mephisto.vpin.server.notifications.NotificationService;
import javafx.scene.image.Image;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.awt.GraphicsEnvironment;
import java.util.Locale;

/**
 * Shows a notification on the cabinet when the active player is switched on the cabinet (key, pause menu) or by MCP and resets the active player when the
 * frontend starts, unless it should be remembered.
 * Kept out of the {@link ActivePlayerService}, which must not depend on the notification and frontend services.
 */
@Component
public class ActivePlayerStatusListener implements InitializingBean, ActivePlayerChangeListener, FrontendStatusChangeListener, TableStatusChangeListener {
  private final static Logger LOG = LoggerFactory.getLogger(ActivePlayerStatusListener.class);

  @Autowired
  private ActivePlayerService activePlayerService;

  @Autowired
  private NotificationService notificationService;

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Override
  public void activePlayerChanged(@Nullable Player previous, @NonNull Player active, boolean showNotification) {
    if (!showNotification || GraphicsEnvironment.isHeadless()) {
      return;
    }
    try {
      Locale locale = ServerMessages.resolveLocalLocale();
      String name = StringUtils.defaultIfBlank(active.getName(), active.getInitials());
      Notification notification = NotificationFactory.createNotification(null,
          ServerMessages.get("player.notification.title", locale),
          ServerMessages.get("player.notification.text", locale, name));
      notification.setImage(avatarOf(active));
      // there is no other feedback on the cabinet, so it is shown during a game too
      notificationService.showNotificationNow(notification);
    }
    catch (Exception e) {
      LOG.warn("Failed to show the active player notification: {}", e.getMessage());
    }
  }

  @Nullable
  private static Image avatarOf(@NonNull Player player) {
    Asset avatar = player.getAvatar();
    if (avatar != null && avatar.getData() != null && avatar.getData().length > 0) {
      Image image = CommonImageUtil.createAvatarFromBytes(avatar.getData());
      if (image != null) {
        return image;
      }
    }
    return CommonImageUtil.createAvatar(StringUtils.defaultString(player.getInitials()));
  }

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    activePlayerService.gameStarted(event.getGame().getId());
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    activePlayerService.gameEnded(event.getGame().getId());
  }

  /**
   * Before all listeners that read scores or achievements.
   */
  @Override
  public int getPriority() {
    return 5000;
  }

  @Override
  public void frontendLaunched() {
    activePlayerService.gameEnded();
    activePlayerService.resetIfNotRemembered("frontend start");
  }

  @Override
  public void frontendExited() {
    activePlayerService.gameEnded();
  }

  @Override
  public void frontendRestarted() {
    activePlayerService.gameEnded();
    activePlayerService.resetIfNotRemembered("frontend restart");
  }

  @Override
  public void afterPropertiesSet() {
    activePlayerService.addActivePlayerChangeListener(this);
    frontendStatusService.addFrontendStatusChangeListener(this);
    frontendStatusService.addTableStatusChangeListener(this);
  }
}
