package de.mephisto.vpin.server.achievements.model;

import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Entity listener of {@link AchievementUnlock}: counts every change of the unlocks so that clients
 * can poll cheaply whether achievement progress has to be reloaded.
 * Starts with the current time so that a server restart never repeats a revision.
 */
public class AchievementsRevision {
  private static final AtomicLong REVISION = new AtomicLong(System.currentTimeMillis());

  public static long get() {
    return REVISION.get();
  }

  @PostPersist
  @PostUpdate
  @PostRemove
  void changed(Object entity) {
    REVISION.incrementAndGet();
  }
}
