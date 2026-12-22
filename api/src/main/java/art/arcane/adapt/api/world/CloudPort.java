package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Area effect clouds (lingering potions, dragon breath): size, growth, life and contents, and spawning new ones. Reads
 * on an entity that is not a cloud return 0 or {@link PotionContents#EMPTY}; writes do nothing. Where
 * {@link #available()} is false every read is neutral and spawnCloud is null.
 */
@ApiStatus.Experimental
public interface CloudPort {
  CloudPort NONE = new CloudPort() {
  };

  static CloudPort current() {
    return Engine.port(CloudPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Current radius in blocks. */
  default double radius(EntityRef cloud) {
    return 0.0D;
  }

  default void setRadius(EntityRef cloud, double radius) {
  }

  /** Radius change per tick; negative shrinks (vanilla lingering clouds shrink by radius / duration). */
  default void setRadiusPerTick(EntityRef cloud, double perTick) {
  }

  /** Ticks the cloud lasts after its wait time, counted from spawn. */
  default int durationTicks(EntityRef cloud) {
    return 0;
  }

  default void setDurationTicks(EntityRef cloud, int ticks) {
  }

  /** Base potion, custom effects and colour of the cloud. */
  default PotionContents contents(EntityRef cloud) {
    return PotionContents.EMPTY;
  }

  /**
   * Spawns a cloud at {@code at} with no wait time that applies {@code contents}, credited to {@code source} (the
   * thrower, or null). It shrinks to nothing over {@code durationTicks}. Null when the world refused it.
   */
  default @Nullable EntityRef spawnCloud(Loc at, PotionContents contents, double radius, int durationTicks,
                                         @Nullable EntityRef source) {
    return null;
  }
}
