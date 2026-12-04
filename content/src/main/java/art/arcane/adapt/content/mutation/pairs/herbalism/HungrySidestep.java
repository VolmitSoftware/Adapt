package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Agility, second ability: when Hungry Shield moves a melee hit into your food, the blow also knocks
 * you a step to the side, out of the attacker's reach, as Cat Reflexes does.
 */
public final class HungrySidestep extends PairAbility<HungrySidestep.Config> {
  private final HerbalismG3Parts.Absorbs absorbs = new HerbalismG3Parts.Absorbs();

  public HungrySidestep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
    requires(HerbalismHungryShield.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().nudgeBlocksByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void before(EntityDamageEvent e) {
    if (e.cause() == DamageCause.ENTITY_ATTACK && e instanceof EntityDamageByEntityEvent && e.entity() instanceof PlayerRef player
        && getActiveLevel(player) > 0 && HerbalismParts.level(HerbalismHungryShield.ID, player) > 0) {
      absorbs.before(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent hit) || !(e.entity() instanceof PlayerRef player)
        || absorbs.absorbed(player, e) <= 0D) {
      return;
    }
    fire(player, null, player.location(), false, hit.damager());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    absorbs.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef attacker = context(EntityRef.class);
    PlayerRef player = use.player();
    if (attacker == null) {
      return Outcome.MISSED;
    }
    Vec3 away = player.location().position().subtract(attacker.location().position()).withY(0D);
    if (away.lengthSquared() < 1.0E-6D) {
      away = new Vec3(1D, 0D, 0D);
    }
    away = away.normalize();
    Vec3 side = ThreadLocalRandom.current().nextBoolean() ? new Vec3(-away.z(), 0D, away.x()) : new Vec3(away.z(), 0D, -away.x());
    double speed = byLevel(getConfig().nudgeBlocksByLevel, use.level()) * getConfig().velocityPerBlock;
    if (!ExcavationFidelity.charge(player, HerbalismMotion.HUNGRY_SIDESTEP, use.level(), Map.of("speed", speed), 1)) {
      player.setVelocity(side.multiply(speed).add(away.multiply(speed * 0.3D)).withY(0.2D));
    }
    HerbalismFidelity.cue(this, player.location(), "sidestep_scuff", FxArgs.builder().vector("direction", side).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.CLOUD, 6, 0, 0.1D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("When Hungry Shield takes a melee hit into your food, you are knocked a step to the side.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the sidestep carries you at levels 1, 2 and 3, in blocks.", impact = "Higher values put more room between you and the attacker.")
    double[] nudgeBlocksByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Velocity given per block of sidestep.", impact = "Higher values push harder for the same distance setting.")
    double velocityPerBlock = 0.35D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
