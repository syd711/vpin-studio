package de.mephisto.vpin.server.games;

import de.mephisto.vpin.server.backups.BackupDescriptor;
import de.mephisto.vpin.server.backups.BackupService;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.ser.PropertyWriter;
import tools.jackson.databind.ser.bean.BeanSerializerBase;
import de.mephisto.vpin.server.vpinmame.VPinMameService;

import java.time.Instant;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

public class GameSerializer extends ValueSerializer<Game> {

  private final VPinMameService vPinMameService;
  private final BackupService backupService;
  private final ValueSerializer<Object> defaultSerializer;

  public GameSerializer(VPinMameService vPinMameService, BackupService backupService, ValueSerializer<Object> defaultSerializer) {
    this.vPinMameService = vPinMameService;
    this.backupService = backupService;
    this.defaultSerializer = defaultSerializer;
  }

  @Override
  public void resolve(SerializationContext context) {
    defaultSerializer.resolve(context);
  }

  @Override
  public void serialize(Game game, JsonGenerator gen, SerializationContext context) throws JacksonException {
    gen.writeStartObject();

    if (defaultSerializer instanceof BeanSerializerBase) {
      BeanSerializerBase beanSerializer = (BeanSerializerBase) defaultSerializer;
      Iterator<PropertyWriter> it = beanSerializer.properties();
      while (it.hasNext()) {
        PropertyWriter writer = it.next();
        try {
          writer.serializeAsProperty(game, gen, context);
        }
        catch (Exception e) {
          throw new RuntimeException(e);
        }
      }
    }

    gen.writeBooleanProperty("romExists", vPinMameService.isRomExists(game));
    List<BackupDescriptor> backups = backupService.getBackupDescriptorForGame(game.getId());
    gen.writeBooleanProperty("backedUp", !backups.isEmpty());
    Instant backupDate = backups.stream().map(BackupDescriptor::getCreatedAt).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
    context.defaultSerializeProperty("backupDate", backupDate, gen);

    gen.writeEndObject();
  }
}