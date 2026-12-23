package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Keeps a frozen creeper's fuse where it was. Without real entity ticks a freeze only takes a mob's movement, and a lit
 * creeper burns down and explodes standing still.
 */
public final class FrozenFuse {
  private static final Id CREEPER = Id.minecraft("creeper");
  private static final ConcurrentMap<UUID, FrozenFuse> HELD = new ConcurrentHashMap<>();

  private final MobRef creeper;
  private final int kept;
  private int ticks;
  private TaskHandle task;

  private FrozenFuse(MobRef creeper, int ticks) {
    this.creeper = creeper;
    this.ticks = ticks;
    // One short of where it stands, as the creeper still burns one tick before each rewind. Never 0: a lit creeper
    // hisses again each time it starts from there.
    this.kept = Math.max(1, creeper.fuse() - 1);
  }

  /**
   * Holds {@code entity}'s fuse for {@code ticks} and as long as {@link TemporalFreezeRegistry} has it frozen; does
   * nothing to anything but a creeper. A second call prolongs the first.
   */
  static void hold(EntityRef entity, int ticks) {
    if (!(entity instanceof MobRef creeper) || !creeper.type().equals(CREEPER)) {
      return;
    }
    UUID id = creeper.uuid();
    FrozenFuse running = HELD.get(id);
    if (running != null) {
      running.ticks = Math.max(running.ticks, ticks);
      return;
    }
    FrozenFuse fuse = new FrozenFuse(creeper, ticks);
    HELD.put(id, fuse);
    fuse.rewind();
    fuse.task = AdaptApi.scheduler().repeatEntity(creeper, fuse::tick, 1L, 1L, () -> HELD.remove(id, fuse));
    if (fuse.task.isCancelled()) {
      HELD.remove(id, fuse);
    }
  }

  private void tick() {
    if (--ticks <= 0 && !TemporalFreezeRegistry.isFrozen(creeper)) {
      HELD.remove(creeper.uuid(), this);
      task.cancel();
      return;
    }
    rewind();
  }

  private void rewind() {
    int burned = creeper.fuse() - kept;
    if (burned > 0) {
      creeper.delayAttack(burned);
    }
  }
}
