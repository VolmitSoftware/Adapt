package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Chronos, first ability: a wither skull you throw opens a Time Bomb field where it hits. Mobs inside
 * are slowed and withered, and arrows flying in stop dead.
 */
public final class WitheringHour extends PairAbility<WitheringHour.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WITHER = Id.minecraft("wither");
  private static final int PULSE_TICKS = 5;

  public WitheringHour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fieldTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (e.isCancelled() || player == null || getActiveLevel(player) <= 0) {
      return;
    }
    Loc at = e.hitEntity() != null ? e.hitEntity().location() : e.hitBlock() != null ? e.hitBlock().center()
        : e.projectile().location();
    fire(player, null, at, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc center = use.at();
    if (center == null || center.world() == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().fieldTicksByLevel, use.level());
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    pulse(use.player(), center, radius, ticks);
    fx(center, FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player())
        .dome(Particles.SOUL, radius, 24)
        .sound(Sounds.ENTITY_WITHER_SHOOT, 0.4F, 0.6F);
    return Outcome.INSTANT;
  }

  private void pulse(PlayerRef thrower, Loc center, double radius, int ticksLeft) {
    for (EntityRef nearby : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (nearby.location().distanceSquared(center) > radius * radius) {
        continue;
      }
      if (nearby.has(EntityTrait.ARROW)) {
        nearby.setVelocity(Vec3.ZERO);
      } else if (nearby instanceof LivingRef living && !(nearby instanceof PlayerRef) && !living.isDead()
          && canDamageTarget(thrower, living)) {
        living.addEffect(EffectInstance.of(SLOWNESS, PULSE_TICKS * 2, getConfig().slownessAmplifier));
        living.addEffect(EffectInstance.of(WITHER, getConfig().witherTicks, 0));
      }
    }
    if (ticksLeft > PULSE_TICKS) {
      AdaptApi.scheduler().runAt(center, () -> pulse(thrower, center, radius, ticksLeft - PULSE_TICKS), PULSE_TICKS);
    }
  }

  @ConfigDescription("Thrown wither skulls open a field that slows and withers mobs and stops arrows.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the field lasts, in ticks, at levels 1, 2 and 3.", impact = "Higher values hold the field longer.")
    int[] fieldTicksByLevel = {40, 60, 60};
    @ConfigDoc(value = "Radius of the field in blocks, at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] radiusByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Slowness strength inside the field, 0 for Slowness I.", impact = "Higher values slow mobs more.")
    int slownessAmplifier = 2;
    @ConfigDoc(value = "Wither length each pulse refreshes, in ticks.", impact = "Higher values wither mobs past the field's end.")
    int witherTicks = 40;
  }
}
