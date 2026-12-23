package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Unarmed leading Ranged, first ability: a creature thrown with Grapple flies like your arrows: faster, piercing the
 * creatures in its way, and bouncing off a wall. Where holds exist the pierce sweep is the flying body's own box and a
 * bounce mirrors off the face the hold saw it strike; elsewhere a fixed radius and a probe ahead stand in.
 */
public final class LivingArrow extends HurlAbility<LivingArrow.Config> {
  /** Blocks around the thrown body in which creatures are looked at more closely. */
  private static final double SEARCH = 4D;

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
    boolean held = HoldPort.current().available();
    double margin = held ? 0.3D : Math.max(0.3D, getConfig().hitRadius - target.width() * 0.5D);
    struck.add(target.uuid());
    UnarmedFx.cue(this, target, UnarmedDeclarations.cue("living_arrow"),
        FxArgs.builder().integer("ticks", getConfig().maxFlightTicks).build(), player, (FxEmitter fx) -> {
        });
    AtomicInteger bouncedAt = new AtomicInteger(-1);
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (flight.ticks() == 1) {
        target.setVelocity(flight.velocity().multiply(getConfig().speed));
        return false;
      }
      if (held) {
        HoldImpact impact = flight.impact();
        if (bouncedAt.get() >= 0) {
          if (flight.ticks() > bouncedAt.get() + 2 && target.isOnGround()) {
            return true;
          }
        } else if (impact != null && impact.struck() != null) {
          if (target.isOnGround()) {
            return true;
          }
        } else if (impact != null) {
          Vec3 normal = impact.normal();
          if (normal.lengthSquared() <= 0D || Math.abs(normal.y()) >= 0.7D || bounces.getAndDecrement() <= 0) {
            return true;
          }
          target.setVelocity(mirror(flight.previous(), normal, impact.speed()));
          bouncedAt.set(flight.ticks());
        }
      } else if (flight.landed()) {
        return true;
      }
      Vec3 travel = flight.velocity();
      Box path = path(target.boundingBox().expand(margin), travel);
      for (LivingRef hit : UnarmedKit.foes(this, player, target.location(), SEARCH + travel.length(), UnarmedKit.MAX_CREATURES)) {
        if (struck.size() > pierces) {
          break;
        }
        if (path.overlaps(hit.boundingBox()) && struck.add(hit.uuid())) {
          AbilityDamage.deal(hit, getConfig().pierceDamage, player);
          UnarmedFx.cue(this, hit.location().add(0D, 1.3D, 0D), UnarmedDeclarations.cue("living_pierce"), FxArgs.EMPTY,
              player, (FxEmitter fx) -> fx.particle(Particles.CRIT, 8, 0.2D, 0D, 0.2D, 0.2D, 0D));
        }
      }
      boolean probing = !held || (flight.impact() != null && flight.impact().struck() != null);
      if (probing && flight.wall() != null) {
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

  /** Everything {@code body} went through in the tick that ended where it is now. */
  static Box path(Box body, Vec3 travel) {
    return new Box(Math.min(body.minX(), body.minX() - travel.x()), Math.min(body.minY(), body.minY() - travel.y()),
        Math.min(body.minZ(), body.minZ() - travel.z()), Math.max(body.maxX(), body.maxX() - travel.x()),
        Math.max(body.maxY(), body.maxY() - travel.y()), Math.max(body.maxZ(), body.maxZ() - travel.z()));
  }

  /** {@code before} mirrored off a face with outward {@code normal}, at least {@code speed} fast and lifted a little. */
  static Vec3 mirror(Vec3 before, Vec3 normal, double speed) {
    Vec3 unit = normal.normalize();
    Vec3 out = before.subtract(unit.multiply(2D * before.dot(unit)));
    double length = out.length();
    if (length > 1.0E-6D && length < speed) {
      out = out.multiply(speed / length);
    }
    return out.withY(Math.max(0.2D, out.y()));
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
      cooldownMillisByLevel = new long[]{6000L, 5000L, 4000L};
    }
  }
}
