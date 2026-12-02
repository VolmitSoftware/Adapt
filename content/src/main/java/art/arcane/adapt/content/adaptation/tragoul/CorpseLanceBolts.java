package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Corpse lances as real bolts where bolts exist: the lance leaves the corpse, homes on the target the server picked
 * and strikes on real collision, then shows as a lance stuck in the target until it dies. Damage stays with the
 * caller, which gets {@code onStrike} on the target's thread or {@code onMiss} when the lance ends elsewhere.
 */
public final class CorpseLanceBolts {
  static final double SPEED = 1.1D;
  static final double HOMING_DEGREES_PER_TICK = 14D;
  static final int LIFETIME_TICKS = 100;

  private CorpseLanceBolts() {
  }

  public static boolean available() {
    return BoltPort.current().available();
  }

  /** Fires a lance; false where bolts do not exist, and the caller keeps its timed particle lance. */
  public static boolean fire(EntityRef shooter, Loc from, LivingRef target, Runnable onStrike, Runnable onMiss) {
    return seek(AdaptIds.EntityStyles.CORPSE_LANCE, AdaptParticles.BLOOD_MOTE.type(), SPEED, true, shooter, from, target,
        onStrike, onMiss);
  }

  /**
   * A homing bolt of {@code style} at {@code target}; {@code onStrike} runs on the target's thread when it strikes it,
   * {@code onMiss} when it ends anywhere else. A {@code stick} bolt stays drawn in the target as a stuck lance.
   */
  public static boolean seek(Id style, Id trail, double speed, boolean stick, EntityRef shooter, Loc from,
                             LivingRef target, Runnable onStrike, Runnable onMiss) {
    return launch(style, trail, speed, stick ? LayerSpec.of(TragOulDeclarations.LAYER_STUCK_LANCE) : null, shooter,
        from, target, onStrike, onMiss).isPresent();
  }

  /** A corpse lance whose stuck look is {@code stuck}; empty where bolts do not exist. */
  public static Optional<Bolt> lance(LayerSpec stuck, Id trail, EntityRef shooter, Loc from, LivingRef target,
                                     Runnable onStrike, Runnable onMiss) {
    return launch(AdaptIds.EntityStyles.CORPSE_LANCE, trail, SPEED, stuck, shooter, from, target, onStrike, onMiss);
  }

  private static Optional<Bolt> launch(Id style, Id trail, double speed, @Nullable LayerSpec stuck, EntityRef shooter,
                                       Loc from, LivingRef target, Runnable onStrike, Runnable onMiss) {
    BoltPort bolts = BoltPort.current();
    if (!bolts.available()) {
      return Optional.empty();
    }
    UUID targetId = target.uuid();
    AtomicBoolean ended = new AtomicBoolean();
    BoltSpec spec = BoltSpec.builder(style)
        .gravity(0D)
        .drag(0D)
        .lifetimeTicks(LIFETIME_TICKS)
        .trail(trail)
        .onHit((BoltHit hit) -> {
          if (hit.entity() != null && targetId.equals(hit.entity().uuid())) {
            if (ended.compareAndSet(false, true)) {
              AdaptApi.scheduler().runEntity(target, () -> {
                if (stuck != null) {
                  stick(target, stuck);
                }
                onStrike.run();
              });
            }
            hit.bolt().remove();
          } else if (hit.last() && ended.compareAndSet(false, true)) {
            onMiss.run();
          }
        })
        .build();
    Optional<Bolt> fired = bolts.fire(shooter, from, velocity(from, target, speed), spec);
    fired.ifPresent((Bolt bolt) -> bolt.home(target, HOMING_DEGREES_PER_TICK));
    return fired;
  }

  /** The launch velocity toward the target's chest. */
  static Vec3 velocity(Loc from, LivingRef target, double speed) {
    Vec3 to = target.location().add(0D, target.height() * 0.5D, 0D).position();
    Vec3 direction = to.subtract(from.position());
    return direction.lengthSquared() < 1.0E-6D ? new Vec3(0D, speed, 0D) : direction.normalize().multiply(speed);
  }

  /** The lance stuck in the target, drawn until the target dies. */
  static void stick(LivingRef target, LayerSpec stuck) {
    if (target.isValid() && !target.isDead()) {
      TragoulCues.layer(target, stuck);
    }
  }
}
