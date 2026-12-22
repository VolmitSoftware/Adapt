package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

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

  /** Fires a lance for {@code owner}; false where bolts do not exist, and the caller keeps its timed lance. */
  public static boolean fire(ContentComponent owner, EntityRef shooter, Loc from, LivingRef target, Runnable onStrike,
                             Runnable onMiss) {
    return launch(owner, AdaptIds.EntityStyles.CORPSE_LANCE, null, SPEED, LayerSpec.of(TragOulDeclarations.LAYER_STUCK_LANCE),
        shooter, from, target, onStrike, onMiss).isPresent();
  }

  /**
   * A homing bolt of {@code style} at {@code target}; {@code onStrike} runs on the target's thread when it strikes it,
   * {@code onMiss} when it ends anywhere else. A {@code stick} bolt stays drawn in the target as a stuck lance.
   */
  public static boolean seek(Id style, Id trail, double speed, boolean stick, EntityRef shooter, Loc from,
                             LivingRef target, Runnable onStrike, Runnable onMiss) {
    return launch(null, style, trail, speed, stick ? LayerSpec.of(TragOulDeclarations.LAYER_STUCK_LANCE) : null, shooter,
        from, target, onStrike, onMiss).isPresent();
  }

  /** A corpse lance of {@code owner}'s whose stuck look is {@code stuck}; empty where bolts do not exist. */
  public static Optional<Bolt> lance(ContentComponent owner, LayerSpec stuck, EntityRef shooter, Loc from, LivingRef target,
                                     Runnable onStrike, Runnable onMiss) {
    return launch(owner, AdaptIds.EntityStyles.CORPSE_LANCE, null, SPEED, stuck, shooter, from, target, onStrike, onMiss);
  }

  /** With an {@code owner}, a corpse lance carries the bone lance body until it strikes or ends. */
  private static Optional<Bolt> launch(@Nullable ContentComponent owner, Id style, @Nullable Id trail, double speed,
                                       @Nullable LayerSpec stuck, EntityRef shooter, Loc from, LivingRef target,
                                       Runnable onStrike, Runnable onMiss) {
    BoltPort bolts = BoltPort.current();
    if (!bolts.available()) {
      return Optional.empty();
    }
    UUID targetId = target.uuid();
    AtomicBoolean ended = new AtomicBoolean();
    AtomicReference<FxAttach> body = new AtomicReference<>();
    BoltSpec spec = BoltSpec.builder(style)
        .gravity(0D)
        .drag(0D)
        .lifetimeTicks(LIFETIME_TICKS)
        .trail(trail)
        .onHit((BoltHit hit) -> {
          if (hit.entity() != null && targetId.equals(hit.entity().uuid())) {
            endBody(body);
            if (ended.compareAndSet(false, true)) {
              AdaptApi.scheduler().runEntity(target, () -> {
                if (stuck != null) {
                  stick(target, stuck);
                }
                onStrike.run();
              });
            }
            hit.bolt().remove();
          } else if (hit.last()) {
            endBody(body);
            if (ended.compareAndSet(false, true)) {
              onMiss.run();
            }
          }
        })
        .build();
    Optional<Bolt> fired = bolts.fire(shooter, from, velocity(from, target, speed), spec);
    fired.ifPresent((Bolt bolt) -> {
      bolt.home(target, HOMING_DEGREES_PER_TICK);
      if (owner != null && AdaptIds.EntityStyles.CORPSE_LANCE.equals(style)) {
        body.set(Fx.attach(owner, bolt.entity(), FxCue.of(TragOulDeclarations.CUE_LANCE_BODY), FxKind.AESTHETIC,
            shooter instanceof PlayerRef player ? player : null));
      }
    });
    return fired;
  }

  private static void endBody(AtomicReference<FxAttach> body) {
    FxAttach attach = body.getAndSet(null);
    if (attach != null) {
      attach.end();
    }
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
