package art.arcane.adapt.engine.component;

import art.arcane.adapt.AdaptLog;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.Optional;

/** Optional fields in skill and addon configs. A reload can replace the config or change its values. */
public enum EffectToggle {
  PARTICLES("showParticles"),
  PARTICLE_EFFECTS("showParticleEffects"),
  SOUNDS("showSounds");

  private final String fieldName;
  // Remember missing fields too. ClassValue lets an unloaded addon's config classes be collected.
  private final ClassValue<Optional<Field>> fields = new ClassValue<>() {
    @Override
    protected Optional<Field> computeValue(Class<?> type) {
      for (Class<?> owner = type; owner != null; owner = owner.getSuperclass()) {
        try {
          Field field = owner.getDeclaredField(fieldName);
          field.setAccessible(true);
          return Optional.of(field);
        } catch (NoSuchFieldException missing) {
          // The toggle may be inherited from a base config.
        }
      }
      return Optional.empty();
    }
  };

  EffectToggle(String fieldName) {
    this.fieldName = fieldName;
  }

  public @Nullable Boolean read(Object config) {
    try {
      Field field = fields.get(config.getClass()).orElse(null);
      return field != null && field.get(config) instanceof Boolean enabled ? enabled : null;
    } catch (IllegalAccessException | RuntimeException | LinkageError failure) {
      AdaptLog.verbose("Failed reading boolean field '" + fieldName + "' from " + config.getClass().getName()
          + " (" + failure + ")");
      return null;
    }
  }
}
