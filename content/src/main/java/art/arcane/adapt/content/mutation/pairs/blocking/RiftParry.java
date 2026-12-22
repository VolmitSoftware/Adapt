package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Blocking leading Rift, first ability: a parried shot blinks you to the side of the one who fired it, facing them. */
public final class RiftParry extends ShieldAbility<RiftParry.Config> {
  private static final long BLINK_TICKS = 3L;
  public RiftParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("popped_chorus_fruit"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && hit.damager() instanceof ProjectileRef && attacker.location().sameWorld(defender.location())) {
      double range = byLevel(getConfig().rangeByLevel, getActiveLevel(defender));
      if (attacker.location().distanceSquared(defender.location()) <= range * range) {
        fire(defender, attacker, null, false);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef shooter = use.target();
    PlayerRef p = use.player();
    if (shooter == null || !shooter.isValid()) {
      return Outcome.MISSED;
    }
    Loc from = p.location();
    Loc beside = beside(p, shooter);
    Loc spot = beside == null ? null : RiftBlink.admitPredicted(this, p, from, beside);
    if (spot == null) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    GuardFx.cue(this, from.add(0, 1D, 0), BlockingDeclarations.CUE_RIFT_TEAR, FxArgs.builder().vector("to", spot.position()).build(),
        FxPriority.COMBAT, p, (FxEmitter emitter) -> emitter.particle(Particles.PORTAL, 20, 0, 0.3D, 0.6D, 0.3D, 0.2D));
    if (GuardFx.fire(p, BlockingDeclarations.KERNEL_BLINK, use.level())) {
      AdaptApi.scheduler().runEntity(p, () -> {
        p.teleport(spot, TeleportCause.ENDER_PEARL);
        GuardFx.cue(this, spot.add(0, 1D, 0), BlockingDeclarations.CUE_RIFT_TEAR, FxArgs.EMPTY, FxPriority.COMBAT, p,
            (FxEmitter emitter) -> emitter.sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.2F));
      }, BLINK_TICKS);
      return Outcome.INSTANT;
    }
    p.teleport(spot, TeleportCause.ENDER_PEARL);
    fx(spot.add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.2F);
    return Outcome.INSTANT;
  }

  private static @Nullable Loc beside(PlayerRef p, LivingRef shooter) {
    Vec3 away = p.location().position().subtract(shooter.location().position()).withY(0);
    Vec3 back = away.lengthSquared() < 1.0E-6D ? new Vec3(0, 0, 1) : away.normalize();
    Vec3 side = new Vec3(-back.z(), 0, back.x());
    for (Vec3 offset : List.of(side.multiply(1.5D), side.multiply(-1.5D), back.multiply(1.5D))) {
      Loc at = shooter.location().add(offset);
      if (RiftBlinkPath.isSafeDestination(at, p.height())) {
        Vec3 look = shooter.location().position().subtract(at.position());
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x(), look.z()));
        return at.withRotation(yaw, 0F);
      }
    }
    return null;
  }

  @ConfigDescription("A parried shot blinks you to the side of its shooter, facing them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to the farthest shooter you can blink to at levels 1, 2 and 3.", impact = "Higher values reach shooters farther away.")
    double[] rangeByLevel = {12D, 18D, 24D};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
