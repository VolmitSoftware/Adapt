package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.BeeFlight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Herbalism leading Ranged, first ability: the mob your arrow hits is marked. It glows for you through walls for the
 * whole chase, and the bees around you, wild ones first and the rest rising from the plants at your feet, fly out to
 * it, follow it wherever it runs and sting it. Wild bees come back to you after; conjured ones fade.
 */
public final class HiveMark extends PairAbility<HiveMark.Config> {
  private static final GlowLayer GLOW = new GlowLayer(Id.adapt("glow/herbalism_hive_mark"), 345);
  private static final Rgb SWARM = new Rgb(240, 200, 60);
  private static final int STING_TICKS = 10;
  private static final double STING_REACH = 1.8D;
  private static final double HOME_REACH = 2D;
  private static final int HOME_TICKS = 60;
  /** Longest the bees fly out before the chase clock starts; bees that have not reached the mark by then turn back. */
  private static final int APPROACH_TICKS = 60;

  public HiveMark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honeycomb"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().beesByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().chaseMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || !(e.damager() instanceof ProjectileRef projectile)
        || !(projectile.shooter() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef || getActiveLevel(player) <= 0 || !target.location().sameWorld(player.location())
        || target.location().distance(player.location()) > getConfig().markRange) {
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
    int rounds = (int) Math.max(1L, byLevel(getConfig().chaseMillisByLevel, use.level()) / (STING_TICKS * 50L));
    BlockRef plant = HerbalismParts.plantNear(player.location(), getConfig().plantReach, player);
    int life = rounds * STING_TICKS + APPROACH_TICKS + 20;
    List<MobRef> bees = SummonedBees.muster(player, plant, getConfig().gatherRadius,
        byLevel(getConfig().beesByLevel, use.level()), life);
    if (bees.isEmpty()) {
      return Outcome.MISSED;
    }
    if (plant != null) {
      HerbalismBees.rise(this, player, plant, bees, false, life);
    }
    outline(player, target, rounds * STING_TICKS + APPROACH_TICKS);
    approach(player, target, bees, rounds, 0);
    return Outcome.lasting(target, rounds * STING_TICKS + APPROACH_TICKS);
  }

  private void approach(PlayerRef player, LivingRef target, List<MobRef> bees, int rounds, int waited) {
    if (waited >= APPROACH_TICKS || !hunting(player, target)) {
      end(player, bees);
      return;
    }
    for (MobRef bee : bees) {
      if (live(bee) && bee.location().sameWorld(target.location())
          && bee.location().distance(target.location()) <= STING_REACH) {
        chase(player, target, bees, rounds);
        return;
      }
    }
    for (MobRef bee : bees) {
      if (live(bee)) {
        BeeFlight.fly(bee, target::location, 2.0D, STING_REACH * 0.8D, STING_TICKS);
      }
    }
    AdaptApi.scheduler().runEntity(target, () -> approach(player, target, bees, rounds, waited + STING_TICKS), STING_TICKS);
  }

  private void chase(PlayerRef player, LivingRef target, List<MobRef> bees, int left) {
    if (left <= 0 || !hunting(player, target)) {
      end(player, bees);
      return;
    }
    outline(player, target, left * STING_TICKS + STING_TICKS);
    for (MobRef bee : bees) {
      if (!live(bee) || !bee.location().sameWorld(target.location())) {
        continue;
      }
      if (bee.location().distance(target.location()) > STING_REACH) {
        BeeFlight.fly(bee, target::location, 1.2D, STING_REACH * 0.8D, STING_TICKS);
        continue;
      }
      AbilityDamage.repeat(target, getConfig().stingDamage, player);
      HerbalismFidelity.cue(this, target.location().add(0D, target.height() * 0.6D, 0D), "sting", FxArgs.builder().vector("direction", target.location().position().subtract(bee.location().position())).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx
              .particle(Particles.CRIT, 3, 0, 0.2D, 0, 0.2D, 0.02D)
              .sound(Sounds.ENTITY_BEE_STING, 0.5F, 1.2F));
    }
    AdaptApi.scheduler().runEntity(target, () -> chase(player, target, bees, left - 1), STING_TICKS);
  }

  private void outline(PlayerRef player, LivingRef target, int ticks) {
    if (!ExcavationFidelity.outline(getId().toString(), player, target, SWARM, ticks)) {
      AdaptApi.scheduler().runEntity(player, () -> ViewerGlowPort.current().setFor(GLOW, target, player, SWARM, ticks));
    }
  }

  private static boolean hunting(PlayerRef player, LivingRef target) {
    return !target.isDead() && target.isValid() && player.isOnline();
  }

  private static boolean live(MobRef bee) {
    return bee.isValid() && !bee.isDead();
  }

  /** Wild bees fly back to the player; conjured ones fade on the spot. */
  private void end(PlayerRef player, List<MobRef> bees) {
    for (MobRef bee : bees) {
      if (!live(bee)) {
        continue;
      }
      if (SummonedBees.isSummoned(bee)) {
        HerbalismBees.settle(this, player, bee);
        bee.remove();
      } else if (player.isOnline()) {
        BeeFlight.fly(bee, player::location, 1.2D, HOME_REACH, HOME_TICKS);
      }
    }
  }

  @ConfigDescription("A mob you shoot is outlined for you through walls and your bees hunt it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bees sent after the mob at levels 1, 2 and 3.", impact = "Higher values sting the mob more often.")
    int[] beesByLevel = {2, 4, 6};
    @ConfigDoc(value = "How long the bees chase the shot mob at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the bees on it longer.")
    long[] chaseMillisByLevel = {6000L, 9000L, 12_000L};
    @ConfigDoc(value = "How far from you wild bees are called in, in blocks.", impact = "Higher values gather bees from further off.")
    double gatherRadius = 10D;
    @ConfigDoc(value = "How far from your feet a plant can raise bees, in blocks.", impact = "Higher values find a plant in sparser ground.")
    double plantReach = 3D;
    @ConfigDoc(value = "Farthest a shot mob can be from you and still be marked, in blocks.", impact = "Higher values mark mobs shot from further off.")
    double markRange = 32D;
    @ConfigDoc(value = "Damage one sting deals.", impact = "Higher values make the bees hurt more.")
    double stingDamage = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{4000L, 4000L, 4000L};
    }
  }
}
