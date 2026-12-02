package de.mephisto.vpin.server.vpinmame;

import de.mephisto.vpin.server.frontend.FrontendStatusService;
import de.mephisto.vpin.server.frontend.TableStatusChangeListener;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.games.TableStatusChangedEvent;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The VPinMAME options of a ROM can be changed while the table is running (F1 dialog), without Studio
 * being notified. The cached validation results (e.g. "ALT sound not enabled") would then stay outdated.
 * The registry values of the ROM are therefore stored on table launch and compared on table exit:
 * when they changed, the games using that ROM are refreshed.
 */
@Service
public class VPinMameOptionsChangeDetector implements TableStatusChangeListener, InitializingBean {
  private final static Logger LOG = LoggerFactory.getLogger(VPinMameOptionsChangeDetector.class);

  @Autowired
  private FrontendStatusService frontendStatusService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private GameCachingService gameCachingService;

  /**
   * ROM key (lower case) to the registry values at table launch
   */
  private final Map<String, Map<String, Object>> snapshots = new ConcurrentHashMap<>();

  @Override
  public void tableLaunched(TableStatusChangedEvent event) {
    String rom = getRom(event.getGame());
    if (rom != null) {
      snapshots.put(rom.toLowerCase(), vPinMameService.getRegistryValues(rom));
    }
  }

  @Override
  public void tableExited(TableStatusChangedEvent event) {
    Game game = event.getGame();
    String rom = getRom(game);
    if (rom == null) {
      return;
    }

    Map<String, Object> before = snapshots.remove(rom.toLowerCase());
    Map<String, Object> after = vPinMameService.getRegistryValues(rom);
    //no snapshot when the server was started while the table was running, refresh to be on the safe side
    if (before == null || !isEqual(before, after)) {
      LOG.info("VPinMAME options of ROM '{}' changed while playing '{}', refreshing the games of this ROM.", rom, game.getGameDisplayName());
      gameCachingService.invalidateByRom(game.getEmulatorId(), rom);
    }
  }

  @Nullable
  private static String getRom(@Nullable Game game) {
    if (game == null || !game.isVpxGame() || StringUtils.isEmpty(game.getRom())) {
      return null;
    }
    return game.getRom();
  }

  /**
   * Map.equals compares binary registry values (byte[]) by identity, so compare them by content.
   */
  static boolean isEqual(@NonNull Map<String, Object> a, @NonNull Map<String, Object> b) {
    if (a.size() != b.size()) {
      return false;
    }
    for (Map.Entry<String, Object> entry : a.entrySet()) {
      if (!b.containsKey(entry.getKey())) {
        return false;
      }
      Object v1 = entry.getValue();
      Object v2 = b.get(entry.getKey());
      if (v1 instanceof byte[] b1 && v2 instanceof byte[] b2) {
        if (!Arrays.equals(b1, b2)) {
          return false;
        }
      }
      else if (v1 instanceof Object[] o1 && v2 instanceof Object[] o2) {
        if (!Arrays.equals(o1, o2)) {
          return false;
        }
      }
      else if (!Objects.equals(v1, v2)) {
        return false;
      }
    }
    return true;
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    frontendStatusService.addTableStatusChangeListener(this);
  }
}
