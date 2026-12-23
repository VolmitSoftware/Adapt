package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.RayHit;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extra reach for a spear jab. Vanilla reads a spear's reach from the item and ignores the entity interaction range, so
 * a jab also strikes everything on its line between the spear's own reach and the reach the attribute adds.
 */
public final class SpearReach {
  /** Reach of a vanilla spear jab in blocks. */
  public static final double SPEAR_RANGE = 4.5D;
  private static final double CREATIVE_BONUS = 2D;
  private static final double HIT_MARGIN = 0.125D;
  /** A jab empties the attack charge; any other swing of the arm leaves it. */
  private static final float SPENT_CHARGE = 0.5F;
  private static final Map<UUID, Struck> STRUCK = new ConcurrentHashMap<>();

  private SpearReach() {
  }

  /** Blocks the entity interaction range adds over the player's own, never below 0. */
  public static double bonus(PlayerRef p) {
    if (!p.hasAttribute(Attributes.ENTITY_INTERACTION_RANGE)) {
      return 0D;
    }
    double added = p.attributeValue(Attributes.ENTITY_INTERACTION_RANGE)
        - p.attributeBase(Attributes.ENTITY_INTERACTION_RANGE) - creative(p);
    return Double.isFinite(added) ? Math.max(0D, added) : 0D;
  }

  /** How far the player's spear jab strikes, in blocks from the eye. */
  public static double range(PlayerRef p) {
    return SPEAR_RANGE + creative(p) + bonus(p);
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Watch());
    registrar.listener(new PairStateCleanup(STRUCK::remove, STRUCK::clear));
  }

  private static double creative(PlayerRef p) {
    return p.gameMode() == GameMode.CREATIVE ? CREATIVE_BONUS : 0D;
  }

  private static void extend(PlayerRef p) {
    double range = range(p);
    double own = range - bonus(p);
    Vec3 eye = p.eyeLocation().position();
    Vec3 look = p.eyeLocation().direction();
    BlockHit wall = p.world().rayTraceBlockHit(eye, look, range, false);
    double end = wall == null ? range : Math.min(range, wall.position().distance(eye));
    Set<UUID> passed = new HashSet<>();
    Struck struck = STRUCK.get(p.uuid());
    if (struck != null && AdaptApi.clock().tick() - struck.tick() <= 1L) {
      passed.addAll(struck.targets());
    }
    RayHit hit = next(p, eye, look, end, passed);
    while (hit != null) {
      if (hit.position().distance(eye) > own) {
        strike(p, (LivingRef) hit.entity());
      }
      passed.add(hit.entity().uuid());
      hit = next(p, eye, look, end, passed);
    }
  }

  private static RayHit next(PlayerRef p, Vec3 eye, Vec3 look, double end, Set<UUID> passed) {
    return p.world().rayTraceEntityHit(eye, look, end, HIT_MARGIN, (EntityRef entity) -> entity instanceof LivingRef living
        && !passed.contains(living.uuid()) && !living.uuid().equals(p.uuid()) && living.isValid() && !living.isDead()
        && AdaptApi.scheduler().owns(living) && !sharesVehicle(p, living));
  }

  private static boolean sharesVehicle(PlayerRef p, LivingRef other) {
    EntityRef vehicle = p.vehicle();
    return vehicle != null && (vehicle.uuid().equals(other.uuid())
        || (other.vehicle() != null && vehicle.uuid().equals(other.vehicle().uuid())));
  }

  /** A full vanilla attack where the charge can be refilled, the same damage as an ability strike elsewhere. */
  private static void strike(PlayerRef p, LivingRef target) {
    if (p.setAttackStrength(1F) && p.attack(target)) {
      return;
    }
    AbilityDamage.deal(target, p.attributeValue(Attributes.ATTACK_DAMAGE)
        + EnchantBoost.damageBonus(p.inventory().mainHand(), target), p);
  }

  private record Struck(long tick, Set<UUID> targets) {
  }

  /** Extends jabs; registered once through {@link #register}. */
  public static final class Watch {
    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityDamageByEntityEvent e) {
      if (!(e.damager() instanceof PlayerRef p) || e.cause() != DamageCause.ENTITY_ATTACK
          || !ItemKinds.isSpear(p.inventory().mainHand())) {
        return;
      }
      long tick = AdaptApi.clock().tick();
      STRUCK.compute(p.uuid(), (UUID id, Struck old) -> {
        Set<UUID> targets = old == null || old.tick() != tick ? new HashSet<>() : new HashSet<>(old.targets());
        targets.add(e.entity().uuid());
        return new Struck(tick, Set.copyOf(targets));
      });
    }

    @Handle(priority = EventPriority.HIGH)
    public void on(PlayerAnimationEvent e) {
      PlayerRef p = e.player();
      if (e.animation() == PlayerAnimationEvent.Animation.ARM_SWING && ItemKinds.isSpear(p.inventory().mainHand())
          && p.attackStrength() < SPENT_CHARGE && bonus(p) > 0D) {
        extend(p);
      }
    }
  }
}
