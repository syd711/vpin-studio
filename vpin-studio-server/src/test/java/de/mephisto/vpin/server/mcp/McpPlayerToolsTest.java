package de.mephisto.vpin.server.mcp;

import de.mephisto.vpin.server.assets.Asset;
import de.mephisto.vpin.server.assets.AssetService;
import de.mephisto.vpin.server.players.ActivePlayerService;
import de.mephisto.vpin.server.players.Player;
import de.mephisto.vpin.server.players.PlayerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class McpPlayerToolsTest {

  @Mock
  private PlayerService playerService;

  @Mock
  private ActivePlayerService activePlayerService;

  @Mock
  private AssetService assetService;

  @InjectMocks
  private McpPlayerTools tools;

  private final List<Player> players = new ArrayList<>();
  private Player admin;
  private Player guest;

  @BeforeEach
  void setUp() {
    admin = player(1L, "Admin", "ADM", true);
    guest = player(2L, "Guest", "GST", false);
    players.add(admin);
    players.add(guest);
    when(playerService.getBuildInPlayers()).thenReturn(players);
    when(playerService.getBuildInPlayer(anyLong())).thenAnswer(i -> players.stream()
        .filter(p -> p.getId() == (long) i.getArgument(0)).findFirst().orElse(null));
    when(playerService.getAdminPlayer()).thenAnswer(i -> players.stream().filter(Player::isAdministrative).findFirst().orElse(null));
    when(playerService.save(any())).thenAnswer(i -> {
      Player p = i.getArgument(0);
      if (p.getId() == null) {
        p.setId(3L);
      }
      return p;
    });
  }

  @Test
  void createsPlayerWithUpperCaseInitials() {
    @SuppressWarnings("unchecked")
    Map<String, Object> result = (Map<String, Object>) call("create_player", Map.of("name", " New ", "initials", "new"));
    ArgumentCaptor<Player> saved = ArgumentCaptor.forClass(Player.class);
    verify(playerService).save(saved.capture());
    assertThat(saved.getValue().getName()).isEqualTo("New");
    assertThat(saved.getValue().getInitials()).isEqualTo("NEW");
    assertThat(saved.getValue().isAchievementsEnabled()).isTrue();
    assertThat(saved.getValue().isAdministrative()).isFalse();
    assertThat(result).containsEntry("id", 3L);
  }

  @Test
  void createRequiresNameAndUniqueInitials() {
    assertThatThrownBy(() -> call("create_player", Map.of("name", "New")))
        .isInstanceOf(McpToolException.class).hasMessageContaining("name and initials");
    assertThatThrownBy(() -> call("create_player", Map.of("name", "New", "initials", "gst")))
        .isInstanceOf(McpToolException.class).hasMessageContaining("already used by Guest");
    verify(playerService, never()).save(any());
  }

  @Test
  void makingAPlayerTheDefaultPlayerMovesTheRole() {
    call("update_player", Map.of("id", 2, "defaultPlayer", true));
    assertThat(guest.isAdministrative()).isTrue();
    assertThat(admin.isAdministrative()).isFalse();
  }

  @Test
  void theDefaultPlayerRoleCanNotJustBeRemoved() {
    assertThatThrownBy(() -> call("update_player", Map.of("id", 1, "defaultPlayer", false)))
        .isInstanceOf(McpToolException.class).hasMessageContaining("another player");
    assertThat(admin.isAdministrative()).isTrue();
  }

  @Test
  void deletesPlayer() {
    call("delete_player", Map.of("id", 2));
    verify(playerService).delete(2L);
  }

  @Test
  void neverDeletesTheDefaultOrAManiaLinkedPlayer() {
    guest.setManiaAccountUuid("uuid");
    assertThatThrownBy(() -> call("delete_player", Map.of("id", 1)))
        .isInstanceOf(McpToolException.class).hasMessageContaining("default player");
    assertThatThrownBy(() -> call("delete_player", Map.of("id", 2)))
        .isInstanceOf(McpToolException.class).hasMessageContaining("VPin Mania");
    verify(playerService, never()).delete(anyLong());
  }

  @Test
  void deleteIsDestructive() {
    assertThat(tool("delete_player").destructive()).isTrue();
    assertThat(tool("create_player").readOnly()).isFalse();
  }

  @Test
  void setsAScaledDownAvatarFromBase64() throws Exception {
    Asset asset = new Asset();
    when(assetService.saveOrUpdate(any(), anyLong(), any(), any(), any())).thenReturn(asset);
    String base64 = "data:image/png;base64," + Base64.getEncoder().encodeToString(png(800, 600));

    call("set_player_avatar", Map.of("id", 2, "imageBase64", base64));

    ArgumentCaptor<byte[]> data = ArgumentCaptor.forClass(byte[].class);
    verify(assetService).saveOrUpdate(data.capture(), eq(-1L), eq("avatar.png"), eq("AVATAR"), any());
    BufferedImage avatar = ImageIO.read(new ByteArrayInputStream(data.getValue()));
    assertThat(Math.max(avatar.getWidth(), avatar.getHeight())).isEqualTo(McpPlayerTools.AVATAR_SIZE);
    assertThat(guest.getAvatar()).isSameAs(asset);
    verify(playerService).save(guest);
  }

  @Test
  void avatarNeedsExactlyOneValidImageSource() {
    assertThatThrownBy(() -> call("set_player_avatar", Map.of("id", 2)))
        .isInstanceOf(McpToolException.class).hasMessageContaining("either");
    assertThatThrownBy(() -> call("set_player_avatar", Map.of("id", 2, "imageBase64", Base64.getEncoder().encodeToString("text".getBytes()))))
        .isInstanceOf(McpToolException.class).hasMessageContaining("not a supported image");
    assertThatThrownBy(() -> call("set_player_avatar", Map.of("id", 2, "imageUrl", "file:///c:/secret.png")))
        .isInstanceOf(McpToolException.class).hasMessageContaining("http");
    verify(playerService, never()).save(any());
  }

  private static byte[] png(int width, int height) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
    return out.toByteArray();
  }

  private Object call(String name, Map<String, Object> args) {
    return tool(name).handler().apply(new McpArguments(args));
  }

  private McpTool tool(String name) {
    return tools.getTools().stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
  }

  private static Player player(long id, String name, String initials, boolean admin) {
    Player p = new Player();
    p.setId(id);
    p.setName(name);
    p.setInitials(initials);
    p.setAdministrative(admin);
    return p;
  }
}
