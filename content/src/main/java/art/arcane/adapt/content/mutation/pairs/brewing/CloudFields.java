package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A brew cloud as a real area where the platform has them: its volume drawn in the brew's colour, and, for a cloud
 * that moves its occupants, a movement kernel lent to each player inside while they stay. Every open is empty where
 * fields are unavailable, and callers keep their own cloud logic.
 */
final class CloudFields {
  /** Shell alpha of a brew cloud: thin enough that what stands in it stays in sight. */
  static final double SHELL_ALPHA = 0.35D;
  private final Set<UUID> moved = ConcurrentHashMap.newKeySet();

  /** Opens a drawn brew cloud; {@code blocksSight} hides what is inside from mobs. */
  Optional<Field> open(Loc center, double radius, int ticks, Rgb color, boolean blocksSight) {
    return open(center, radius, ticks, AdaptIds.Cues.BREWING_BREW_CLOUD, color, SHELL_ALPHA, blocksSight);
  }

  /** Opens a cloud drawn by the field look {@code look}, its shell at {@code alpha}. */
  Optional<Field> open(Loc center, double radius, int ticks, Id look, Rgb color, double alpha, boolean blocksSight) {
    FieldPort fields = FieldPort.current();
    if (!fields.available()) {
      return Optional.empty();
    }
    FieldSpec.Builder spec = FieldSpec.builder(AdaptIds.EntityStyles.FIELD, radius)
        .shape(FieldSpec.Shape.CYLINDER, 1.5D)
        .lifetimeTicks(Math.max(1, ticks))
        .args(FxArgs.builder().id("look", look).color("color", color).number("alpha", alpha)
            .integer("ticks", Math.max(1, ticks)).build());
    if (blocksSight) {
      spec.blocksSight();
    }
    return fields.open(center, spec.build());
  }

  /** Opens a cloud drawn by {@code look} that lends {@code kernel} to each player inside, tuned by {@code scalars}. */
  Optional<Field> openMoving(Loc center, double radius, int ticks, Rgb color, Id look, Id kernel, Map<String, Double> scalars) {
    FieldPort fields = FieldPort.current();
    MotionPort motion = MotionLedger.port();
    if (!fields.available() || !motion.available()) {
      return Optional.empty();
    }
    MotionTuning tuning = new MotionTuning(1, scalars);
    return fields.open(center, FieldSpec.builder(AdaptIds.EntityStyles.FIELD, radius)
        .shape(FieldSpec.Shape.CYLINDER, 2.0D)
        .lifetimeTicks(Math.max(1, ticks))
        .args(FxArgs.builder().id("look", look).color("color", color).id("kernel", kernel)
            .integer("ticks", Math.max(1, ticks)).build())
        .onEnter((Field field, EntityRef entity) -> {
          if (entity instanceof PlayerRef player) {
            motion.grant(player, kernel, tuning);
            moved.add(player.uuid());
          }
        })
        .onLeave((Field field, EntityRef entity) -> {
          if (entity instanceof PlayerRef player && moved.remove(player.uuid())) {
            motion.revoke(player, kernel);
          }
        })
        .build());
  }

  /** Whether a lent kernel moves this player now, so the caller leaves their motion alone. */
  boolean moves(PlayerRef player) {
    return !moved.isEmpty() && moved.contains(player.uuid());
  }
}
