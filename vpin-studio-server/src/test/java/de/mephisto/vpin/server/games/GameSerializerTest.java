package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.server.backups.BackupDescriptor;
import de.mephisto.vpin.server.backups.BackupService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class GameSerializerTest {

  private final BackupService backupService = mock(BackupService.class);

  @SuppressWarnings("unchecked")
  private GameRepresentation roundTrip() {
    ValueSerializer<Object> properties = mock(ValueSerializer.class);
    SimpleModule module = new SimpleModule();
    module.addSerializer(Game.class, new GameSerializer(mock(VPinMameService.class), backupService, properties));
    ObjectMapper mapper = JsonMapper.builder().addModule(module).disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    return mapper.readValue(mapper.writeValueAsString(new Game()), GameRepresentation.class);
  }

  private static BackupDescriptor backup(Instant date) {
    BackupDescriptor descriptor = mock(BackupDescriptor.class);
    when(descriptor.getCreatedAt()).thenReturn(date);
    return descriptor;
  }

  @Test
  void backupDate_isTheNewestBackup() {
    Instant newest = Instant.parse("2026-12-24T10:00:00Z");
    List<BackupDescriptor> backups = List.of(backup(Instant.parse("2026-01-01T10:00:00Z")), backup(newest), backup(null));
    when(backupService.getBackupDescriptorForGame(anyInt())).thenReturn(backups);

    GameRepresentation game = roundTrip();
    assertTrue(game.isBackedUp());
    assertEquals(newest, game.getBackupDate());
  }

  @Test
  void backupDate_isNullWithoutBackup() {
    when(backupService.getBackupDescriptorForGame(anyInt())).thenReturn(List.of());

    GameRepresentation game = roundTrip();
    assertFalse(game.isBackedUp());
    assertNull(game.getBackupDate());
  }
}
