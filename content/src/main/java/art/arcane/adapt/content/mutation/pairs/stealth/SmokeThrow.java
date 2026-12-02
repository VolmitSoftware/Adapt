package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

/**
 * The Smoke Pellet throw the smoke abilities share. Smoke Pellet is a source of Phantom Decoy, so it does not run for
 * a player who mutated Stealth; an ability that changes its cloud brings the throw back: pressing sneak, or the Smoke
 * Pellet binding on a key of its own, with gunpowder in a hand spends one and throws a cloud where you aim, as Smoke
 * Pellet did. One press throws one cloud, claimed by whichever ability handles the press first, and every ability the
 * player holds adds its effect to that same cloud.
 */
final class SmokeThrow {
  static final Id GUNPOWDER = Id.minecraft("gunpowder");
  static final double RADIUS = 3.5D;
  static final int PULSES = 10;
  static final double RANGE = 24D;
  static final long THROTTLE_MILLIS = 1_500L;

  private static final Map<UUID, Pending> THROWN = new ConcurrentHashMap<>();
  private static final Map<UUID, Long> NEXT_THROW = new ConcurrentHashMap<>();
  private static final Map<BiConsumer<PlayerRef, Long>, Adaptation<?>> PRESSES = new ConcurrentHashMap<>();
  private static final AtomicLong PRESS_IDS = new AtomicLong();
  private static Subscription key = Subscription.NONE;

  private final StealthSmoke smoke;

  /** {@code pulse} draws one pulse of the cloud; {@link #paint} draws the plain one. */
  SmokeThrow(ContentComponent owner, StealthSmoke.PulseFx pulse) {
    smoke = new StealthSmoke(owner, pulse);
  }

  /** The plain Smoke Pellet pulse on {@code fx}. */
  static void paint(FxEmitter fx, double radius) {
    fx.particle(Particles.SMOKE, (int) Math.max(8, radius * 6), 0, 0, 0, radius * 0.55D, 0.01D)
        .particle(Particles.CAMPFIRE_COSY_SMOKE, (int) Math.max(2, radius), 0, 0, 0, radius * 0.5D, 0.005D);
  }

  /** Throws the cloud of this press with gunpowder; {@code thrown} gets it once it bursts. */
  void claim(Adaptation<?> source, PlayerRef player, long press, Consumer<Cloud> thrown) {
    claim(source, player, press, GUNPOWDER::equals, 1D, thrown);
  }

  /**
   * Hands each press of the Smoke Pellet binding on its own key to {@code press} with one press id every ability shares,
   * so they add to one cloud, for players {@code owner} may act for. Cancel the result to stop.
   */
  static synchronized Subscription onKey(Adaptation<?> owner, BiConsumer<PlayerRef, Long> press) {
    PRESSES.put(press, owner);
    if (key == Subscription.NONE) {
      key = BindingRoute.on(StealthDeclarations.SMOKE_PELLET, (PlayerRef player) -> {
        long id = -PRESS_IDS.incrementAndGet();
        for (Map.Entry<BiConsumer<PlayerRef, Long>, Adaptation<?>> listener : PRESSES.entrySet()) {
          if (BindingRoute.permits(player, listener.getValue())) {
            listener.getKey().accept(player, id);
          }
        }
      });
    }
    return () -> {
      synchronized (SmokeThrow.class) {
        PRESSES.remove(press);
        if (PRESSES.isEmpty()) {
          key.cancel();
          key = Subscription.NONE;
        }
      }
    };
  }

  /**
   * Throws the cloud of this sneak press, spending one item that {@code ammo} accepts from a hand, gunpowder first; a
   * press another ability already threw for hands over that cloud. {@code size} scales a cloud this call throws.
   * {@code thrown} gets the cloud where it bursts: at once on the aimed spot, or where thrown entities exist, where
   * the lobbed pellet lands.
   */
  void claim(Adaptation<?> source, PlayerRef player, long press, Predicate<Id> ammo, double size, Consumer<Cloud> thrown) {
    Pending pending = THROWN.get(player.uuid());
    if (pending != null && pending.dispatchId == press) {
      pending.then(thrown);
      return;
    }
    long now = System.currentTimeMillis();
    Long next = NEXT_THROW.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    ItemRef held = ammoInHand(player, ammo);
    Id spent = spend(player, ammo);
    if (spent == null) {
      return;
    }
    NEXT_THROW.put(player.uuid(), now + THROTTLE_MILLIS);
    HudStatus.cooldown(player.uuid(), source, now, THROTTLE_MILLIS);
    Pending fresh = new Pending(press);
    fresh.then(thrown);
    THROWN.put(player.uuid(), fresh);
    double radius = Math.max(0.5D, RADIUS * size);
    long dispatch = press;
    Consumer<Loc> burst = (Loc at) -> {
      Field volume = smoke.release(player, at, radius, PULSES, StealthFx.smokeLook(spent));
      fresh.land(new Cloud(player, at, radius, PULSES, spent, dispatch, volume));
    };
    if (held == null || !StealthSmoke.lob(player, held, player.eyeLocation().direction(), burst)) {
      burst.accept(impact(player));
    }
  }

  /** Releases a cloud of {@code radius} at {@code center} that {@code thrower} caused, outside a sneak press. */
  Cloud release(PlayerRef thrower, Loc center, double radius) {
    double size = Math.max(0.5D, radius);
    Field volume = smoke.release(thrower, center, size, PULSES);
    return new Cloud(thrower, center, size, PULSES, GUNPOWDER, -1L, volume);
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

  /** What a throw would spend from a hand, before it is spent; null when nothing fits. */
  private static @Nullable ItemRef ammoInHand(PlayerRef player, Predicate<Id> ammo) {
    ItemRef main = player.inventory().mainHand();
    ItemRef off = player.inventory().offHand();
    if (GUNPOWDER.equals(main.type()) && ammo.test(GUNPOWDER)) {
      return main.copy();
    }
    if (GUNPOWDER.equals(off.type()) && ammo.test(GUNPOWDER)) {
      return off.copy();
    }
    if (!main.isEmpty() && ammo.test(main.type())) {
      return main.copy();
    }
    return !off.isEmpty() && ammo.test(off.type()) ? off.copy() : null;
  }

  /** A throw in flight: the abilities that joined it hear the cloud once it bursts. */
  private static final class Pending {
    private final long dispatchId;
    private final List<Consumer<Cloud>> waiting = new ArrayList<>();
    private @Nullable Cloud cloud;

    private Pending(long dispatchId) {
      this.dispatchId = dispatchId;
    }

    synchronized void then(Consumer<Cloud> thrown) {
      if (cloud != null) {
        thrown.accept(cloud);
      } else {
        waiting.add(thrown);
      }
    }

    void land(Cloud landed) {
      List<Consumer<Cloud>> ready;
      synchronized (this) {
        cloud = landed;
        ready = new ArrayList<>(waiting);
        waiting.clear();
      }
      for (Consumer<Cloud> thrown : ready) {
        thrown.accept(landed);
      }
    }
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
   * One thrown cloud: {@code ammo} is what was spent, {@code dispatchId} the press that threw it (an event dispatch id, or a negative binding press id).
   */
  record Cloud(PlayerRef thrower, Loc center, double radius, int pulses, Id ammo, long dispatchId,
               @Nullable Field volume) {
    /** Retints the cloud's smoke volume where it is one. */
    void look(FxArgs args) {
      if (volume != null) {
        volume.update(args);
      }
    }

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
