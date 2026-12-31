package de.mephisto.vpin.server;

import com.zaxxer.hikari.HikariDataSource;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.server.achievements.AchievementGameIndex;
import de.mephisto.vpin.server.assets.Asset;
import de.mephisto.vpin.server.games.GameCachingService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Requests must not keep a database connection while they wait, e.g. for the game list: the thread that loads the games
 * needs one too.
 */
@SpringBootTest
public class OpenInViewTest extends AbstractVPinServerTest {
  private static final int REQUESTS = 3;

  @Autowired
  private WebApplicationContext context;
  @Autowired
  private HikariDataSource dataSource;
  @Autowired
  private GameCachingService gameCachingService;
  @Autowired
  private AchievementGameIndex gameIndex;
  @Autowired
  private PlayerService playerService;

  @BeforeAll
  void setup() {
    setupSystem();
  }

  @ParameterizedTest
  @ValueSource(strings = {"application.properties", "application-dev.properties"})
  void isDisabled(String name) throws Exception {
    // not from the classpath, the test has its own application.properties
    Properties properties = new Properties();
    try (InputStream in = Files.newInputStream(Path.of("src/main/resources", name))) {
      properties.load(in);
    }
    assertThat(properties.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
  }

  @Test
  @SuppressWarnings("unchecked")
  void waitingRequestsHoldNoConnection() throws Exception {
    MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
    Map<Integer, Object> loadLocks = (Map<Integer, Object>) ReflectionTestUtils.getField(gameCachingService, "loadLocks");
    List<Thread> requests = new ArrayList<>();
    List<Integer> results = new CopyOnWriteArrayList<>();

    // like a running fetch of the games
    synchronized (loadLocks.computeIfAbsent(1, id -> new Object())) {
      gameCachingService.clearCache();
      gameIndex.invalidate();
      for (int i = 0; i < REQUESTS; i++) {
        requests.add(Thread.ofPlatform().daemon().start(() -> {
          try {
            results.add(mvc.perform(get("/api/v1/achievements/player/1/tables")).andReturn().getResponse().getStatus());
          }
          catch (Exception e) {
            results.add(-1);
          }
        }));
      }

      long timeout = System.currentTimeMillis() + 20000;
      while (!requests.stream().allMatch(OpenInViewTest::isWaitingForGames) && System.currentTimeMillis() < timeout) {
        Thread.sleep(50);
      }
      assertThat(requests).allMatch(OpenInViewTest::isWaitingForGames);
      assertThat(dataSource.getHikariPoolMXBean().getActiveConnections()).isZero();
    }

    for (Thread request : requests) {
      request.join(60000);
    }
    assertThat(results).hasSize(REQUESTS).containsOnly(200);
  }

  private static boolean isWaitingForGames(Thread thread) {
    StackTraceElement[] stack = thread.getStackTrace();
    return thread.getState() == Thread.State.BLOCKED && stack.length > 0 && stack[0].getMethodName().equals("loadEmulatorCache");
  }

  /**
   * The avatar is read by another entity manager than the one that saves the player.
   */
  @Test
  void savesAPlayerWithADetachedAvatar() {
    Asset avatar = assetService.saveOrUpdate(new byte[]{1}, -1, "avatar.png", AssetType.AVATAR.name(), null);
    Asset replacement = assetService.saveOrUpdate(new byte[]{2}, -1, "avatar.png", AssetType.AVATAR.name(), null);
    Player player = new Player();
    player.setName("Open In View");
    player.setInitials("OIV");
    player.setAvatar(avatar);
    Player saved = playerService.save(player);
    try {
      assertThat(playerService.getBuildInPlayer(saved.getId()).getAvatar().getUuid()).isEqualTo(avatar.getUuid());

      saved.setAvatar(replacement);
      playerService.save(saved);
      assertThat(playerService.getBuildInPlayer(saved.getId()).getAvatar().getUuid()).isEqualTo(replacement.getUuid());
      assertThat(assetService.getByUuid(avatar.getUuid())).isNull();
    }
    finally {
      playerRepository.deleteById(saved.getId());
    }
  }
}
