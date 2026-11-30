package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Unarmed leading Ranged, first ability: a creature thrown with Grapple flies like your arrows: faster, piercing the
 * creatures in its way, and bouncing off a wall.
 */
public final class LivingArrow extends HurlAbility<LivingArrow.Config> {
  public LivingArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().piercesByLevel, level), 1);
    statLore(v, byLevel(getConfig().bouncesByLevel, level), 2);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null) {
      return Outcome.MISSED;
    }
    int pierces = byLevel(getConfig().piercesByLevel, use.level());
    AtomicInteger bounces = new AtomicInteger(byLevel(getConfig().bouncesByLevel, use.level()));
    Set<UUID> struck = new HashSet<>();
    struck.add(target.uuid());
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (flight.ticks() == 1) {
        target.setVelocity(flight.velocity().multiply(getConfig().speed));
        return false;
      }
      if (flight.landed()) {
        return true;
      }
      for (LivingRef hit : UnarmedKit.foes(this, player, target.location(), getConfig().hitRadius, UnarmedKit.MAX_CREATURES)) {
        if (struck.size() > pierces) {
          break;
        }
        if (struck.add(hit.uuid())) {
          AbilityDamage.deal(hit, getConfig().pierceDamage, player);
          fx(hit.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
              .particle(Particles.CRIT, 8, 0.2D, 0.3D, 0.2D, 0.2D, 0D);
        }
      }
      if (flight.wall() != null) {
        if (bounces.getAndDecrement() <= 0) {
          return true;
        }
        Vec3 velocity = flight.velocity();
        boolean alongX = Math.abs(velocity.x()) >= Math.abs(velocity.z());
        target.setVelocity(new Vec3(alongX ? -velocity.x() : velocity.x(), Math.max(0.2D, velocity.y()),
            alongX ? velocity.z() : -velocity.z()));
      }
      return false;
    });
    return Outcome.lasting(target, getConfig().maxFlightTicks);
  }

  @ConfigDescription("A creature thrown with Grapple flies like an arrow, piercing creatures and bouncing off walls.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Creatures the thrown body pierces at levels 1, 2 and 3.", impact = "Higher values hit more of a line.")
    int[] piercesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Times it bounces off a wall at levels 1, 2 and 3.", impact = "Higher values keep it flying longer.")
    int[] bouncesByLevel = {0, 1, 1};
    @ConfigDoc(value = "How many times faster the throw flies, as Force Shot speeds an arrow.", impact = "Higher values throw farther.")
    double speed = 1.5D;
    @ConfigDoc(value = "Damage each pierced creature takes.", impact = "Higher values hurt the line more.")
    double pierceDamage = 4D;
    @ConfigDoc(value = "Blocks from the thrown body a creature must be to be pierced.", impact = "Higher values catch more creatures.")
    double hitRadius = 1.2D;
    @ConfigDoc(value = "Longest the flight is followed, in ticks.", impact = "Higher values follow longer throws.")
    int maxFlightTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 6_000L, 6_000L};
    }
  }
}
