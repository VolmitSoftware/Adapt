package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Golemancy leading Nether, third ability: a Guardian golem near you knocks a ghast fireball back toward the ghast. */
public final class GhastGuard extends PairAbility<GhastGuard.Config> {
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public GhastGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef fireball = e.projectile();
    if (e.isCancelled() || !(e.hitEntity() instanceof PlayerRef owner) || !NetherBlastWard.isGhastFireball(fireball)) {
      return;
    }
    int level = getActiveLevel(owner);
    if (level <= 0 || guard(owner, level) == null) {
      return;
    }
    fire(owner, null, owner.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    GolemHandle guard = guard(use.player(), use.level());
    if (e == null || guard == null) {
      return Outcome.MISSED;
    }
    ProjectileRef fireball = e.projectile();
    EntityRef ghast = fireball.shooter();
    Vec3 back = ghast != null && ghast.location().sameWorld(fireball.location())
        ? ghast.location().add(0, ghast.height() * 0.5D, 0).position().subtract(fireball.location().position())
        : fireball.velocity().multiply(-1D);
    if (back.length() < 1.0E-3D) {
      return Outcome.MISSED;
    }
    golems.start(guard.id(), System.currentTimeMillis(), byLevel(getConfig().golemCooldownMillisByLevel, use.level()));
    e.setCancelled(true);
    Vec3 velocity = back.normalize().multiply(getConfig().returnSpeed);
    PlayerRef owner = use.player();
    AdaptApi.scheduler().runEntity(fireball, () -> {
      fireball.setShooter(owner);
      fireball.setVelocity(velocity);
    });
    MobRef body = guard.entity();
    if (GolemHands.available()) {
      AdaptApi.scheduler().runEntity(body, () -> {
        body.lookAt(fireball.location());
        body.swingHand(Hand.MAIN_HAND);
      });
      Fx.attach(this, fireball, FxCue.of(GolemancyDeclarations.CUE_SPARK_TRAIL), FxKind.AESTHETIC, owner);
    }
    cue(body.location().add(0, 1.5D, 0), new FxCue(GolemancyDeclarations.CUE_SHIELD_FLASH, FxArgs.builder()
        .vector("direction", fireball.location().position().subtract(body.location().position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter emitter) -> emitter.burst(Particles.FLAME, 10, 0.4D));
    return Outcome.INSTANT;
  }

  /** The nearest Guardian of the player within reach that is off its own cooldown, or null. */
  private @Nullable GolemHandle guard(PlayerRef owner, int level) {
    long now = System.currentTimeMillis();
    return Golems.nearest(Golems.near(owner, byLevel(getConfig().radiusByLevel, level),
        (GolemHandle h) -> Golems.runs(h, GolemCoreType.GUARDIAN) && golems.ready(h.id(), now)), owner.location());
  }

  @ConfigDescription("Guardian golems near you knock ghast fireballs back toward the ghast.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which a Guardian knocks fireballs back at levels 1, 2 and 3.", impact = "Higher values cover you from farther Guardians.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Time each Guardian waits between two knocks at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let one Guardian return more fireballs.")
    long[] golemCooldownMillisByLevel = {10_000L, 8_000L, 6_000L};
    @ConfigDoc(value = "Speed of a knocked back fireball.", impact = "Higher values send fireballs back faster.")
    double returnSpeed = 1.2D;
  }
}
