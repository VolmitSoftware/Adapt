package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Kinetics, third ability: a thrown trident hit throws the mobs around its target back in a Windburst. */
public final class GustTrident extends PairAbility<GustTrident.Config> {
  public GustTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().mobsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Vec3 center = target.location().position();
    int pushed = 0;
    for (LivingRef mob : SeaborneKit.around(player, target.location(), byLevel(getConfig().radiusByLevel, level))) {
      if (pushed >= byLevel(getConfig().mobsByLevel, level)) {
        break;
      }
      if (mob.uuid().equals(target.uuid()) || mob instanceof PlayerRef || !canDamageTarget(player, mob)) {
        continue;
      }
      Vec3 away = mob.location().position().subtract(center).withY(0D);
      Vec3 push = (away.lengthSquared() < 1.0E-4D ? new Vec3(1D, 0D, 0D) : away.normalize())
          .multiply(getConfig().strength).withY(getConfig().lift);
      AdaptApi.scheduler().runEntity(mob, () -> mob.setVelocity(push));
      pushed++;
    }
    if (pushed == 0) {
      return Outcome.MISSED;
    }
    if (SeaborneKit.shock(target.location(), byLevel(getConfig().radiusByLevel, level), getConfig().strength, player)) {
      return Outcome.INSTANT;
    }
    Looks.wave(this, target.location(), 0.4D, byLevel(getConfig().radiusByLevel, level), 10, new Rgb(230, 240, 245),
        FxKind.AESTHETIC, player);
    fx(target.location().add(0D, 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .particle(Particles.GUST, 2, 0D, 0D, 0D, 0.3D, 0D)
        .sound(
Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.8F, 1.1F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A thrown trident hit pushes the mobs around its target away in a small Windburst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Push radius around the target in blocks at levels 1, 2 and 3.", impact = "Higher values push mobs from farther away.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most mobs pushed at levels 1, 2 and 3.", impact = "Higher values clear more of a crowd.")
    int[] mobsByLevel = {3, 4, 6};
    @ConfigDoc(value = "Sideways push strength in blocks per tick.", impact = "Higher values throw mobs farther.")
    double strength = 1.2D;
    @ConfigDoc(value = "Upward push in blocks per tick.", impact = "Higher values lift pushed mobs higher.")
    double lift = 0.4D;
  }
}
