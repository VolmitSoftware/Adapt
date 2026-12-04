package art.arcane.adapt.content.mutation.pairs.herbalism;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.BeeFlight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;

/**
 * Herbalism leading Ranged, first ability: while you hold a flower, the bees around you go after the mob you just shot,
 * sting it for a while, and come back to you after.
 */
public final class HiveMark extends PairAbility<HiveMark.Config> {
  private static final Rgb SWARM = new Rgb(240, 200, 60);
  private static final int STING_TICKS = 10;
  private static final double STING_REACH = 1.8D;
  private static final double HOME_REACH = 2D;
  private static final int HOME_TICKS = 60;

  public HiveMark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honeycomb"));
    requires(HerbalismBeeShepherd.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().beesByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().chaseMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef projectile) || !(projectile.shooter() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef || getActiveLevel(player) <= 0
        || !HerbalismParts.holdsFlower(player) || HerbalismParts.level(HerbalismBeeShepherd.ID, player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null) {
      return Outcome.MISSED;
    }
    int most = byLevel(getConfig().beesByLevel, use.level());
    double reach = getConfig().gatherRadius;
    List<MobRef> bees = new ArrayList<>(most);
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (bees.size() >= most) {
        break;
      }
      if (HerbalismBeeShepherd.isBee(entity) && entity instanceof MobRef bee && !bee.isDead()) {
        bees.add(bee);
      }
    }
    if (bees.isEmpty()) {
      return Outcome.MISSED;
    }
    int rounds = (int) Math.max(1L, byLevel(getConfig().chaseMillisByLevel, use.level()) / (STING_TICKS * 50L));
    chase(player, target, bees, rounds);
    return Outcome.lasting(target, rounds * STING_TICKS);
  }

  private void chase(PlayerRef player, LivingRef target, List<MobRef> bees, int left) {
    if (left <= 0 || target.isDead() || !target.isValid() || !player.isOnline()) {
      for (MobRef bee : bees) {
        if (bee.isValid() && !bee.isDead() && player.isOnline()) {
          BeeFlight.fly(bee, player::location, 1.2D, HOME_REACH, HOME_TICKS);
        }
      }
      return;
    }
    for (MobRef bee : bees) {
      if (bee.isDead() || !bee.isValid() || !bee.location().sameWorld(target.location())) {
        continue;
      }
      if (bee.location().distance(target.location()) > STING_REACH) {
        BeeFlight.fly(bee, target::location, 1.2D, STING_REACH * 0.8D, STING_TICKS);
        continue;
      }
      ExcavationFidelity.outline(getId().toString(), player, target, SWARM, STING_TICKS);
      target.damage(getConfig().stingDamage, player);
      HerbalismFidelity.cue(this, target.location().add(0D, target.height() * 0.6D, 0D), "sting", FxArgs.builder().vector("direction", target.location().position().subtract(bee.location().position())).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx
              .particle(Particles.CRIT, 3, 0, 0.2D, 0, 0.2D, 0.02D)
              .sound(Sounds.ENTITY_BEE_STING, 0.5F, 1.2F));
    }
    AdaptApi.scheduler().runEntity(target, () -> chase(player, target, bees, left - 1), STING_TICKS);
  }

  @ConfigDescription("While you hold a flower, nearby bees go after the mob you shot, sting it, then come back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bees sent after the mob at levels 1, 2 and 3.", impact = "Higher values sting the mob more often.")
    int[] beesByLevel = {2, 4, 6};
    @ConfigDoc(value = "How long the bees chase the shot mob at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the bees on it longer.")
    long[] chaseMillisByLevel = {4_000L, 6_000L, 8_000L};
    @ConfigDoc(value = "How far from you bees are called in, in blocks.", impact = "Higher values gather bees from further off.")
    double gatherRadius = 10D;
    @ConfigDoc(value = "Damage one sting deals.", impact = "Higher values make the bees hurt more.")
    double stingDamage = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 6_000L, 8_000L};
    }
  }
}
