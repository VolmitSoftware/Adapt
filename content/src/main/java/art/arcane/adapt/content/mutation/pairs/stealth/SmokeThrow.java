package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/**
 * The Smoke Pellet throw the smoke abilities share. Smoke Pellet is a source of Phantom Decoy, so it does not run for
 * a player who mutated Stealth; an ability that changes its cloud brings the throw back: pressing sneak with gunpowder
 * in a hand spends one and throws a cloud where you aim, as Smoke Pellet did. One press throws one cloud, claimed by
 * whichever ability handles the press first, and every ability the player holds adds its effect to that same cloud.
 */
final class SmokeThrow {
  static final Id GUNPOWDER = Id.minecraft("gunpowder");
  static final double RADIUS = 3.5D;
  static final int PULSES = 10;
  static final double RANGE = 24D;
  static final long THROTTLE_MILLIS = 1_500L;

  private static final Map<UUID, Cloud> THROWN = new ConcurrentHashMap<>();
  private static final Map<UUID, Long> NEXT_THROW = new ConcurrentHashMap<>();

  private final StealthSmoke smoke;

  /** {@code pulse} draws one pulse of the cloud; {@link #paint} draws the plain one. */
  SmokeThrow(StealthSmoke.PulseFx pulse) {
    smoke = new StealthSmoke(pulse);
  }

  /** The plain Smoke Pellet pulse on {@code fx}. */
  static void paint(FxEmitter fx, double radius) {
    fx.particle(Particles.SMOKE, (int) Math.max(8, radius * 6), 0, 0, 0, radius * 0.55D, 0.01D)
        .particle(Particles.CAMPFIRE_COSY_SMOKE, (int) Math.max(2, radius), 0, 0, 0, radius * 0.5D, 0.005D);
  }

  /** The cloud this sneak press throws with gunpowder, or null when it throws none. */
  @Nullable Cloud claim(PlayerToggleSneakEvent e) {
    return claim(e, GUNPOWDER::equals, 1D);
  }

  /**
   * The cloud this sneak press throws, spending one item that {@code ammo} accepts from a hand, gunpowder first. A
   * press another ability already threw for returns that cloud. {@code size} scales a cloud this call throws.
   */
  @Nullable Cloud claim(PlayerToggleSneakEvent e, Predicate<Id> ammo, double size) {
    PlayerRef player = e.player();
    Cloud thrown = THROWN.get(player.uuid());
    if (thrown != null && thrown.dispatchId() == e.dispatchId()) {
      return thrown;
    }
    if (!e.isSneaking()) {
      return null;
    }
    long now = System.currentTimeMillis();
    Long next = NEXT_THROW.get(player.uuid());
    if (next != null && now < next) {
      return null;
    }
    Id spent = spend(player, ammo);
    if (spent == null) {
      return null;
    }
    NEXT_THROW.put(player.uuid(), now + THROTTLE_MILLIS);
    Cloud cloud = new Cloud(player, impact(player), Math.max(0.5D, RADIUS * size), PULSES, spent, e.dispatchId());
    THROWN.put(player.uuid(), cloud);
    smoke.release(player, cloud.center(), cloud.radius(), cloud.pulses());
    return cloud;
  }

  /** Releases a cloud of {@code radius} at {@code center} that {@code thrower} caused, outside a sneak press. */
  Cloud release(PlayerRef thrower, Loc center, double radius) {
    Cloud cloud = new Cloud(thrower, center, Math.max(0.5D, radius), PULSES, GUNPOWDER, -1L);
    smoke.release(thrower, center, cloud.radius(), cloud.pulses());
    return cloud;
  }

  /** Keeps mobs from targeting a player this ability's clouds conceal. */
  void onTarget(EntityTargetEvent e) {
    smoke.onTarget(e);
  }

  void forget(PlayerRef player) {
    smoke.forget(player);
    THROWN.remove(player.uuid());
    NEXT_THROW.remove(player.uuid());
  }

  void close() {
    smoke.close();
    THROWN.clear();
    NEXT_THROW.clear();
  }

  private static @Nullable Id spend(PlayerRef player, Predicate<Id> ammo) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef main = inventory.mainHand();
    ItemRef off = inventory.offHand();
    boolean mainGunpowder = GUNPOWDER.equals(main.type()) && ammo.test(GUNPOWDER);
    boolean offGunpowder = GUNPOWDER.equals(off.type()) && ammo.test(GUNPOWDER);
    boolean useMain = mainGunpowder || (!offGunpowder && !main.isEmpty() && ammo.test(main.type()));
    ItemRef held = useMain ? main : off;
    if (held.isEmpty() || held.amount() <= 0 || !ammo.test(held.type())) {
      return null;
    }
    Id type = held.type();
    if (held.amount() == 1) {
      ItemRef empty = AdaptApi.platform().host().items().empty();
      if (useMain) {
        inventory.setMainHand(empty);
      } else {
        inventory.setOffHand(empty);
      }
    } else {
      held.setAmount(held.amount() - 1);
      if (useMain) {
        inventory.setMainHand(held);
      } else {
        inventory.setOffHand(held);
      }
    }
    return type;
  }

  private static Loc impact(PlayerRef player) {
    Loc eye = player.eyeLocation();
    Vec3 direction = eye.direction().normalize();
    RayHit hit = player.world().rayTrace(eye.position(), direction, RANGE, false, 0.35D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(player.uuid()));
    Vec3 at = hit == null ? eye.position().add(direction.multiply(RANGE)) : hit.position();
    if (hit != null && hit.block() != null) {
      at = at.subtract(direction.multiply(0.2D));
    }
    return Loc.of(player.world(), at);
  }

  /**
   * One thrown cloud: {@code ammo} is what was spent, {@code dispatchId} the sneak press that threw it.
   */
  record Cloud(PlayerRef thrower, Loc center, double radius, int pulses, Id ammo, long dispatchId) {
    /** Runs {@code pulse} at the cloud now and on each later Smoke Pellet pulse, counting the pulses left down to 1. */
    void each(IntConsumer pulse) {
      if (pulses > 0) {
        pulse.accept(pulses);
        later(pulse, pulses - 1);
      }
    }

    private void later(IntConsumer pulse, int left) {
      if (left <= 0) {
        return;
      }
      AdaptApi.scheduler().runAt(center, () -> {
        pulse.accept(left);
        later(pulse, left - 1);
      }, StealthSmoke.PULSE_INTERVAL_TICKS);
    }

    /** Whether {@code entity} stands inside the cloud. */
    boolean inside(EntityRef entity) {
      return entity.location().sameWorld(center) && entity.location().distanceSquared(center) <= radius * radius;
    }

    /** The living creatures inside the cloud, the thrower too, at most {@code limit}. */
    List<LivingRef> occupants(int limit) {
      List<LivingRef> inside = new ArrayList<>();
      for (EntityRef entity : StealthCore.nearbyEntities(center, radius, (EntityRef candidate) -> true)) {
        if (entity instanceof LivingRef living && !living.isDead() && inside(living)) {
          inside.add(living);
          if (inside.size() >= limit) {
            break;
          }
        }
      }
      return inside;
    }
  }
}
