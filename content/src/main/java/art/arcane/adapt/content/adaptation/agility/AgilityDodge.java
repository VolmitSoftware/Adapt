package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

/** The sidestep out of a projectile's path or a melee attacker's line once the hit has been cancelled. */
public final class AgilityDodge {
  private static final double SIDE_PUSH = 0.24D;
  private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

  private AgilityDodge() {
  }

  /** Called after a projectile sidestep, on the kernel and the fallback path, with the projectile that missed. */
  public static Subscription onSidestep(Listener listener) {
    LISTENERS.add(listener);
    return () -> LISTENERS.remove(listener);
  }

  public static void sidestep(Adaptation<?> owner, PlayerRef p, ProjectileRef projectile) {
    for (Listener listener : LISTENERS) {
      listener.sidestepped(owner, p, projectile);
    }
    if (MotionGrant.live()) {
      MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_SIDESTEP);
      kernel.sync(p, owner.getId(), MotionTuning.ofLevel(1));
      kernel.charge(p, 1, 0);
      return;
    }
    Vec3 side = Vec3.ZERO;
    Vec3 look = p.location().direction().withY(0);
    if (look.lengthSquared() > 1.0E-4D) {
      look = look.normalize();
      side = new Vec3(-look.z(), 0, look.x()).multiply((ThreadLocalRandom.current().nextDouble() < 0.5D) ? SIDE_PUSH : -SIDE_PUSH);
      p.setVelocity(p.velocity().add(side));
    }

    AgilityCatReflexes.sidestepFx(owner, p, side);
  }

  /** The melee sidestep: steps the player sideways out of {@code attacker}'s line after the hit was cancelled. */
  public static void sidestep(Adaptation<?> owner, PlayerRef p, LivingRef attacker) {
    Vec3 line = p.location().position().subtract(attacker.location().position()).withY(0);
    if (line.lengthSquared() <= 1.0E-6D) {
      line = p.location().direction().withY(0);
    }
    if (line.lengthSquared() <= 1.0E-6D) {
      return;
    }
    line = line.normalize();
    Vec3 side = new Vec3(-line.z(), 0, line.x()).multiply((ThreadLocalRandom.current().nextDouble() < 0.5D) ? 1D : -1D);
    MotionPush.add(p, side.multiply(SIDE_PUSH).withY(0.08D));
    stepFx(owner, p, side);
  }

  /** Pushes the player {@code blocks} along {@code away}, client-applied where kernels run. */
  public static void sidestepFrom(Adaptation<?> owner, PlayerRef p, Vec3 away, double blocks) {
    Vec3 flat = away.withY(0);
    if (flat.lengthSquared() <= 1.0E-6D || blocks <= 0D) {
      return;
    }
    double speed = blocks / AgilityDash.groundCarry(0D);
    MotionPush.add(p, flat.normalize().multiply(speed).withY(0.08D));
    stepFx(owner, p, flat.normalize());
  }

  private static void stepFx(Adaptation<?> owner, PlayerRef p, Vec3 direction) {
    Fx.cue(owner, p, new FxCue(AgilityMotionIds.CUE_DODGE, FxArgs.builder().vector("direction", direction).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.7F));
  }

  /** A sidestep watcher; ownerless projectiles reach it too and are the caller's to filter. */
  @FunctionalInterface
  public interface Listener {
    void sidestepped(Adaptation<?> owner, PlayerRef player, ProjectileRef projectile);
  }
}
