package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Wolf trips for the fetch abilities: a wolf runs to a spot, takes the {@link Load} its {@link Pickup} yields there and
 * carries it back to its owner, where the load is delivered. One trip per wolf at a time; a trip that fails or passes
 * its deadline drops what the wolf carries where it stands.
 */
final class WolfErrands {
  private static final Id WOLF = Id.minecraft("wolf");
  private static final double ARRIVE_SQUARED = 2.25D;
  private static final double DELIVER_SQUARED = 4D;
  private static final long STEP_TICKS = 5L;
  private final Map<UUID, Errand> running = new ConcurrentHashMap<>();
  private final Set<UUID> claimed = ConcurrentHashMap.newKeySet();

  /** What the wolf takes when it reaches the spot; null when nothing is left there, which ends the trip. */
  @FunctionalInterface
  interface Pickup {
    @Nullable Load take(MobRef wolf);
  }

  /** What a wolf carries: handed over beside the owner, or left on the ground when the trip fails. */
  interface Load {
    void deliver(PlayerRef owner, MobRef wolf);

    void drop(Loc at, UUID ownerId);
  }

  /** What becomes of the carried stack once the wolf is back beside its owner. */
  @FunctionalInterface
  interface Delivery {
    void deliver(PlayerRef owner, MobRef wolf, ItemRef carried);
  }

  /**
   * The owner's idle wolf within {@code radius} of them nearest to {@code near}: tamed, standing, unleashed, not
   * riding and not on a trip, that {@code eligible} accepts; null when none.
   */
  @Nullable MobRef idleWolf(PlayerRef owner, double radius, Loc near, Predicate<MobRef> eligible) {
    MobRef nearest = null;
    double nearestSquared = Double.MAX_VALUE;
    for (EntityRef entity : owner.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof MobRef wolf) || !WOLF.equals(wolf.type()) || !idle(wolf, owner)
          || running.containsKey(wolf.uuid()) || !wolf.location().sameWorld(near) || !eligible.test(wolf)) {
        continue;
      }
      double distanceSquared = wolf.location().distanceSquared(near);
      if (distanceSquared < nearestSquared) {
        nearestSquared = distanceSquared;
        nearest = wolf;
      }
    }
    return nearest;
  }

  /** Whether something, such as an item entity, is already the goal of a running trip. */
  boolean claimed(UUID goal) {
    return claimed.contains(goal);
  }

  /** How many trips run for this owner. */
  int running(UUID ownerId) {
    int count = 0;
    for (Errand errand : running.values()) {
      if (errand.owner.uuid().equals(ownerId)) {
        count++;
      }
    }
    return count;
  }

  /**
   * Sends {@code wolf} to {@code spot} for {@code owner}. {@code goal}, when given, is claimed so no other trip
   * chases it. Returns false when the wolf is already on a trip or the goal is taken.
   */
  boolean send(PlayerRef owner, MobRef wolf, Loc spot, @Nullable UUID goal, double speed, long deadlineMillis,
               Pickup pickup) {
    if (goal != null && !claimed.add(goal)) {
      return false;
    }
    Errand errand = new Errand(owner, wolf, spot, goal, speed, System.currentTimeMillis() + deadlineMillis, pickup);
    if (running.putIfAbsent(wolf.uuid(), errand) != null) {
      release(errand);
      return false;
    }
    if (!AdaptApi.scheduler().runEntity(wolf, () -> begin(errand))) {
      finish(errand);
      return false;
    }
    return true;
  }

  /** Ends every trip of {@code ownerId}, dropping what the wolves carry. */
  void abort(UUID ownerId) {
    for (Errand errand : List.copyOf(running.values())) {
      if (errand.owner.uuid().equals(ownerId)) {
        finish(errand);
      }
    }
  }

  /** Ends every trip. */
  void clear() {
    List.copyOf(running.values()).forEach(this::finish);
  }

  /** Takes the item entity's stack and removes it, when it is still lying there, to hand it over by {@code delivery}. */
  static Pickup item(ItemEntityRef item, Delivery delivery) {
    return (MobRef wolf) -> {
      if (!item.isValid() || item.isDead() || item.item() == null || item.item().isEmpty()) {
        return null;
      }
      ItemRef carried = item.item().copy();
      item.remove();
      return stack(carried, delivery);
    };
  }

  /** A load of {@code carried}, handed over by {@code delivery} and dropped for the owner when the trip fails. */
  static Load stack(ItemRef carried, Delivery delivery) {
    return new Load() {
      @Override
      public void deliver(PlayerRef owner, MobRef wolf) {
        delivery.deliver(owner, wolf, carried);
      }

      @Override
      public void drop(Loc at, UUID ownerId) {
        WolfErrands.drop(at, ownerId, carried);
      }
    };
  }

  /** Drops the stack at the wolf's feet for its owner alone, as Fetch does. */
  static Delivery toOwner() {
    return (PlayerRef owner, MobRef wolf, ItemRef carried) -> drop(wolf.location(), owner.uuid(), carried);
  }

  /** Puts the stack in the owner's inventory; what does not fit drops at the wolf's feet for them. */
  static Delivery toInventory() {
    return (PlayerRef owner, MobRef wolf, ItemRef carried) -> {
      for (ItemRef left : owner.inventory().addItem(carried)) {
        drop(wolf.location(), owner.uuid(), left);
      }
    };
  }

  private void begin(Errand errand) {
    if (!running.containsKey(errand.wolf.uuid())) {
      return;
    }
    errand.wolf.pathTo(errand.spot, errand.speed);
    step(errand);
  }

  private void step(Errand errand) {
    if (!AdaptApi.scheduler().runEntity(errand.wolf, () -> advance(errand), STEP_TICKS)) {
      finish(errand);
    }
  }

  private void advance(Errand errand) {
    if (running.get(errand.wolf.uuid()) != errand) {
      return;
    }
    MobRef wolf = errand.wolf;
    PlayerRef owner = errand.owner;
    if (!wolf.isValid() || wolf.isDead() || !owner.isOnline() || System.currentTimeMillis() > errand.deadline) {
      finish(errand);
      return;
    }
    Loc at = wolf.location();
    if (errand.carried == null) {
      if (at.sameWorld(errand.spot) && at.distanceSquared(errand.spot) <= ARRIVE_SQUARED) {
        errand.carried = errand.pickup.take(wolf);
        release(errand);
        if (errand.carried == null) {
          finish(errand);
          return;
        }
        wolf.pathTo(owner.location(), errand.speed);
      } else if (!wolf.hasPath()) {
        wolf.pathTo(errand.spot, errand.speed);
      }
      step(errand);
      return;
    }
    Loc home = owner.location();
    if (at.sameWorld(home) && at.distanceSquared(home) <= DELIVER_SQUARED) {
      Load carried = errand.carried;
      errand.carried = null;
      running.remove(wolf.uuid(), errand);
      wolf.stopPathing();
      carried.deliver(owner, wolf);
      return;
    }
    wolf.pathTo(home, errand.speed);
    step(errand);
  }

  private void finish(Errand errand) {
    running.remove(errand.wolf.uuid(), errand);
    release(errand);
    Load carried = errand.carried;
    errand.carried = null;
    if (carried != null) {
      Loc at = errand.wolf.isValid() ? errand.wolf.location() : errand.owner.location();
      carried.drop(at, errand.owner.uuid());
    }
  }

  private void release(Errand errand) {
    if (errand.goal != null) {
      claimed.remove(errand.goal);
    }
  }

  private static boolean idle(MobRef wolf, PlayerRef owner) {
    return wolf.isValid() && !wolf.isDead() && owner.uuid().equals(wolf.tameOwner())
        && AdaptApi.platform().host().animals().isTamed(wolf) && !AdaptApi.platform().host().animals().isSitting(wolf)
        && !AdaptApi.platform().host().animals().isLeashed(wolf) && wolf.vehicle() == null && wolf.target() == null;
  }

  static void drop(Loc at, UUID ownerId, ItemRef stack) {
    if (at.world() == null || stack.isEmpty()) {
      return;
    }
    ItemEntityRef dropped = at.world().dropItem(at.position(), stack);
    if (dropped != null) {
      dropped.setPickupDelay(0);
      dropped.setOwner(ownerId);
    }
  }

  private static final class Errand {
    private final PlayerRef owner;
    private final MobRef wolf;
    private final Loc spot;
    private final @Nullable UUID goal;
    private final double speed;
    private final long deadline;
    private final Pickup pickup;
    private volatile @Nullable Load carried;

    private Errand(PlayerRef owner, MobRef wolf, Loc spot, @Nullable UUID goal, double speed, long deadline,
                   Pickup pickup) {
      this.owner = owner;
      this.wolf = wolf;
      this.spot = spot;
      this.goal = goal;
      this.speed = speed;
      this.deadline = deadline;
      this.pickup = pickup;
    }
  }
}
