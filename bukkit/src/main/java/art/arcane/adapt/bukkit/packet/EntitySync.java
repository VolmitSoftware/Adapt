package art.arcane.adapt.bukkit.packet;

import org.bukkit.entity.Entity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Has the tracker send an entity's position and rotation on its next update; arrows otherwise sync rotation once a
 * second. Mojang-mapped servers only; elsewhere it does nothing.
 */
public final class EntitySync {
  private static volatile EntitySync instance;
  private static volatile boolean unavailable;

  private final Method getHandle;
  private final Field needsSync;

  private EntitySync(Entity sample) throws ReflectiveOperationException {
    this.getHandle = sample.getClass().getMethod("getHandle");
    Class<?> type = Class.forName("net.minecraft.world.entity.Entity", true, sample.getClass().getClassLoader());
    this.needsSync = type.getField("needsSync");
  }

  public static void mark(Entity entity) {
    EntitySync sync = resolve(entity);
    if (sync == null) {
      return;
    }
    try {
      sync.needsSync.setBoolean(sync.getHandle.invoke(entity), true);
    } catch (ReflectiveOperationException | RuntimeException ignored) {
      unavailable = true;
    }
  }

  private static EntitySync resolve(Entity sample) {
    EntitySync current = instance;
    if (current != null || unavailable) {
      return current;
    }
    synchronized (EntitySync.class) {
      if (instance == null && !unavailable) {
        try {
          instance = new EntitySync(sample);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
          unavailable = true;
        }
      }
      return instance;
    }
  }
}
