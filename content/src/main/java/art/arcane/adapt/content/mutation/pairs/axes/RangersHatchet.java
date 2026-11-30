package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.ranged.RangedForce;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Ranged, first ability: a thrown axe flies at Force Shot speed and Arrow Recovery puts it back in your
 * hand when it hits. From level 2 it pierces one more creature, and at level 3 a block hit bounces once into a creature.
 */
public final class RangersHatchet extends PairAbility<RangersHatchet.Config> {
  private final Map<UUID, Integer> flights = new ConcurrentHashMap<>();

  public RangersHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(speedBonus(null), 0), 1);
    statLore(v, level >= getConfig().pierceLevel ? "on" : "off", 2);
    statLore(v, level >= getConfig().bounceLevel ? "on" : "off", 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    ProjectileRef ball = AxesKit.justThrown(player);
    if (ball != null && !flights.containsKey(ball.uuid()) && flights.size() < getConfig().maxTracked) {
      flights.put(ball.uuid(), getActiveLevel(player));
      ball.setVelocity(ball.velocity().multiply(1D + speedBonus(player)));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    PlayerRef player = AxesKit.thrower(ball);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, e.hitEntity() instanceof LivingRef living ? living : null, ball.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    Loc impact = use.at();
    if (e == null || impact == null) {
      return Outcome.MISSED;
    }
    ProjectileRef ball = e.projectile();
    flights.remove(ball.uuid());
    PlayerRef player = use.player();
    double damage = AxeThrow.meleeBaseDamage(ball.item().type()) * getConfig().extraHitShare;
    LivingRef struck = use.target();
    if (struck != null && use.level() >= getConfig().pierceLevel) {
      Vec3 heading = ball.velocity().lengthSquared() > 1.0E-6D ? ball.velocity().normalize()
          : struck.location().position().subtract(player.location().position()).normalize();
      strike(player, next(player, impact.add(heading.multiply(getConfig().pierceReach * 0.5D)), getConfig().pierceReach,
          struck), damage);
    } else if (struck == null && e.hitBlock() != null && use.level() >= getConfig().bounceLevel) {
      strike(player, next(player, impact, getConfig().bounceReach, null), damage);
    }
    AxesKit.recall(player, ball.uuid());
    return Outcome.INSTANT;
  }

  private LivingRef next(PlayerRef player, Loc around, double reach, LivingRef skip) {
    return AxesKit.around(player, around, reach).stream()
        .filter((LivingRef candidate) -> (skip == null || !candidate.uuid().equals(skip.uuid()))
            && canDamageTarget(player, candidate))
        .min(Comparator.comparingDouble((LivingRef candidate) -> candidate.location().distanceSquared(around)))
        .orElse(null);
  }

  private static void strike(PlayerRef player, LivingRef target, double damage) {
    if (target != null) {
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
    }
  }

  private double speedBonus(PlayerRef player) {
    RangedForce force = owned(RangedForce.ID, RangedForce.class);
    if (force == null || !force.isEnabled()) {
      return getConfig().speedBonus;
    }
    int level = player == null ? 1 : Math.max(1, AxesKit.level(player, force));
    return force.getSpeed(force.getLevelPercent(level));
  }

  @Override
  public void unregister() {
    flights.clear();
    super.unregister();
  }

  @ConfigDescription("Thrown axes fly at Force Shot speed and come back on a hit; they pierce from level 2 and bounce at 3.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed bonus used when Force Shot is not registered, as a share of the throw.", impact = "Higher values throw faster.")
    double speedBonus = 0.3D;
    @ConfigDoc(value = "Level from which the axe pierces one more creature.", impact = "Lower values unlock piercing sooner.")
    int pierceLevel = 2;
    @ConfigDoc(value = "Level from which a block hit bounces into a creature.", impact = "Lower values unlock the bounce sooner.")
    int bounceLevel = 3;
    @ConfigDoc(value = "Share of the axe's melee damage a pierce or bounce hit deals.", impact = "Higher values make the extra hit hurt more.")
    double extraHitShare = 0.5D;
    @ConfigDoc(value = "Blocks past the first creature a pierce reaches.", impact = "Higher values pierce farther.")
    double pierceReach = 6D;
    @ConfigDoc(value = "Blocks around a block hit the bounce seeks a creature in.", impact = "Higher values bounce farther.")
    double bounceReach = 5D;
    @ConfigDoc(value = "Most throws remembered at once.", impact = "Lower values bound memory on busy servers.")
    int maxTracked = 256;
  }
}
