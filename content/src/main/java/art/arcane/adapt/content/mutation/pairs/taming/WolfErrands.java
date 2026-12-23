package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.FetchClaims;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.entity.ai.GoalEntry;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Wolf trips for the fetch abilities: a wolf runs to a spot, takes the {@link Load} its {@link Pickup} yields there and
 * carries it back to its owner, where the load is delivered. One trip per wolf at a time; a trip that fails or passes
 * its deadline drops what the wolf carries where it stands. While on a trip the wolf does not follow its owner: the
 * game's follow goal would walk it home, and teleport it home past 12 blocks. The load is shown in the wolf's mouth from
 * pickup until it is handed over or dropped.
 */
final class WolfErrands {
  private static final Id WOLF = Id.minecraft("wolf");
  private static final double ARRIVE_SQUARED = 2.25D;
  private static final double DELIVER_SQUARED = 4D;
  private static final long STEP_TICKS = 5L;
  /**
   * A trip starts on the wolf's next tick: a bite sends it from inside the wolf's goal tick, where removing its follow
   * goal breaks the selector the game is iterating.
   */
  private static final long BEGIN_DELAY_TICKS = 1L;
  private static final Id FOLLOW_OWNER = Id.minecraft("follow_owner");
  /** The wolf's follow goal priority in vanilla, for platforms that cannot read it back. */
  private static final int FOLLOW_OWNER_PRIORITY = 6;
  private static final Id LAVA = Id.minecraft("lava");
  private static final double STALLED_SQUARED = 0.04D;
  private static final double WADE_STEP = 1D;
  /** The stack a wolf carries home, saved on the wolf so a crash or an unload mid-trip cannot lose it. */
  private static final DataKey<byte[]> CARRIED = DataKey.adapt("taming_errand_carried", DataCodecs.BYTE_ARRAY);
  private final ContentComponent component;
  private final Map<UUID, Errand> running = new ConcurrentHashMap<>();

  WolfErrands(ContentComponent component) {
    this.component = component;
  }

  /** What the wolf takes when it reaches the spot; null when nothing is left there, which ends the trip. */
  @FunctionalInterface
  interface Pickup {
    @Nullable Load take(MobRef wolf);
  }

  /** What a wolf carries: handed over beside the owner, or left on the ground when the trip fails. */
  interface Load {
    void deliver(PlayerRef owner, MobRef wolf);

    void drop(Loc at, UUID ownerId);

    /** Shows the load on the wolf while it carries it; the stack in its mouth unless a load draws itself. */
    default void show(ContentComponent component, MobRef wolf) {
    }

    /** The stack to save on the carrying wolf; null for a load that is not a stack. */
    default @Nullable ItemRef saved() {
      return null;
    }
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
          || FetchClaims.taken(wolf.uuid()) || !wolf.location().sameWorld(near) || !eligible.test(wolf)) {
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

  /** Whether something, such as an item entity, is already the goal of a running trip of any ability. */
  boolean claimed(UUID goal) {
    return FetchClaims.taken(goal);
  }

  /** Whether one of this ability's own trips runs for {@code goal}. */
  boolean chasing(UUID goal) {
    for (Errand errand : running.values()) {
      if (goal.equals(errand.goal)) {
        return true;
      }
    }
    return false;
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
    return send(owner, wolf, spot, goal, speed, deadlineMillis, pickup, false);
  }

  /**
   * {@link #send(PlayerRef, MobRef, Loc, UUID, double, long, Pickup)}; with {@code wade} a wolf that stalls at a lava
   * shore steps through the lava itself, since the game's pathfinding never leads into lava.
   */
  boolean send(PlayerRef owner, MobRef wolf, Loc spot, @Nullable UUID goal, double speed, long deadlineMillis,
               Pickup pickup, boolean wade) {
    Errand errand = new Errand(owner, wolf, spot, goal, speed, System.currentTimeMillis() + deadlineMillis, pickup, wade);
    if (!FetchClaims.claim(wolf.uuid(), errand)) {
      return false;
    }
    if (goal != null && !FetchClaims.claim(goal, errand)) {
      FetchClaims.release(wolf.uuid(), errand);
      return false;
    }
    running.put(wolf.uuid(), errand);
    if (!AdaptApi.scheduler().runEntity(wolf, () -> begin(errand), BEGIN_DELAY_TICKS, () -> finish(errand))) {
      finish(errand);
      return false;
    }
    return true;
  }

  /**
   * Ends the trip of a wolf whose chunk unloads, leaving a carried stack saved on the wolf to drop when it loads again;
   * drops a stack saved on a wolf that loads with no trip running, as after a crash.
   */
  void on(ChunkEntitiesEvent e) {
    for (EntityRef entity : e.entities()) {
      if (e.phase() == ChunkEntitiesEvent.Phase.UNLOAD) {
        Errand errand = running.get(entity.uuid());
        if (errand != null) {
          unloading(errand);
        }
      } else if (WOLF.equals(entity.type()) && entity.data().has(CARRIED) && !running.containsKey(entity.uuid())) {
        AdaptApi.scheduler().runEntity(entity, () -> dropSaved(entity));
      }
    }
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

  /**
   * Takes the item entity's stack and removes it, when it is still lying there and owned by no one but the wolf's
   * owner, to hand it over by {@code delivery}.
   */
  static Pickup item(ItemEntityRef item, Delivery delivery) {
    return (MobRef wolf) -> {
      UUID owner = item.owner();
      if (!item.isValid() || item.isDead() || item.item() == null || item.item().isEmpty()
          || (owner != null && !owner.equals(wolf.tameOwner()))) {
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

      @Override
      public void show(ContentComponent component, MobRef wolf) {
        PetFx.carry(component, wolf, carried);
      }

      @Override
      public ItemRef saved() {
        return carried;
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
    if (running.get(errand.wolf.uuid()) != errand) {
      return;
    }
    MobGoalsRef goals = errand.wolf.goals();
    if (goals != null) {
      errand.follow.addAll(goals.removeAll(FOLLOW_OWNER));
    }
    errand.wolf.pathTo(errand.spot, errand.speed);
    step(errand);
  }

  private void step(Errand errand) {
    if (!AdaptApi.scheduler().runEntity(errand.wolf, () -> advance(errand), STEP_TICKS, () -> finish(errand))) {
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
    boolean wading = errand.wade && (inLava(at)
        || (errand.lastAt != null && at.sameWorld(errand.lastAt) && at.distanceSquared(errand.lastAt) <= STALLED_SQUARED));
    errand.lastAt = at;
    if (wading) {
      GuardFx.layer(wolf, LayerSpec.of(TamingDeclarations.LAYER_HEAT).forTicks((int) STEP_TICKS * 2));
    }
    if (errand.carried == null) {
      if (at.sameWorld(errand.spot) && at.distanceSquared(errand.spot) <= ARRIVE_SQUARED) {
        Load taken = errand.pickup.take(wolf);
        errand.carried = taken;
        releaseGoal(errand);
        if (taken == null) {
          finish(errand);
          return;
        }
        ItemRef saved = taken.saved();
        if (saved != null) {
          wolf.data().set(CARRIED, AdaptApi.platform().host().items().serialize(saved));
        }
        taken.show(component, wolf);
        wolf.pathTo(owner.location(), errand.speed);
      } else if (!(wading && wade(wolf, at, errand.spot))) {
        wolf.pathTo(errand.spot, errand.speed);
      }
      step(errand);
      return;
    }
    Loc home = owner.location();
    if (at.sameWorld(home) && at.distanceSquared(home) <= DELIVER_SQUARED) {
      Load carried = errand.carried;
      errand.carried = null;
      end(errand);
      wolf.stopPathing();
      follow(errand);
      wolf.data().remove(CARRIED);
      PetFx.release(wolf);
      carried.deliver(owner, wolf);
      return;
    }
    if (!(wading && wade(wolf, at, home))) {
      wolf.pathTo(home, errand.speed);
    }
    step(errand);
  }

  /**
   * Steps {@code wolf} one block through lava toward {@code toward}, past the pathfinding that would lead it back to
   * the shore, and from the lava up onto a one block shore; false when there is no lava here, ahead, or under the step
   * ahead, as at a pool flush with its shore.
   */
  private static boolean wade(MobRef wolf, Loc at, Loc toward) {
    double dx = toward.x() - at.x();
    double dz = toward.z() - at.z();
    double distance = Math.sqrt(dx * dx + dz * dz);
    if (!at.sameWorld(toward) || distance < 1.0E-3D) {
      return false;
    }
    double step = Math.min(WADE_STEP, distance);
    Loc next = at.add(dx / distance * step, 0D, dz / distance * step);
    BlockRef ahead = next.world().blockAt(next);
    if (inLava(at) && ahead.isSolid() && !ahead.relative(0, 1, 0).isSolid()) {
      next = next.add(0D, ahead.y() + 1D - next.y(), 0D);
      ahead = ahead.relative(0, 1, 0);
    }
    if ((!inLava(at) && !LAVA.equals(ahead.type()) && !LAVA.equals(ahead.relative(0, -1, 0).type()))
        || ahead.isSolid()) {
      return false;
    }
    wolf.stopPathing();
    wolf.teleport(next, TeleportCause.PLUGIN);
    return true;
  }

  private static boolean inLava(Loc at) {
    return LAVA.equals(at.world().blockAt(at).type());
  }

  /** Gives the wolf back its follow goal once its trip is over. */
  private static void follow(Errand errand) {
    if (errand.follow.isEmpty()) {
      return;
    }
    List<GoalEntry> removed = List.copyOf(errand.follow);
    errand.follow.clear();
    AdaptApi.scheduler().runEntity(errand.wolf, () -> restore(errand.wolf, removed));
  }

  private static void restore(MobRef wolf, List<GoalEntry> removed) {
    MobGoalsRef goals = wolf.isValid() ? wolf.goals() : null;
    if (goals == null) {
      return;
    }
    for (GoalEntry entry : removed) {
      goals.restore(entry, entry.priority() >= 0 ? entry.priority() : FOLLOW_OWNER_PRIORITY);
    }
  }

  private void finish(Errand errand) {
    end(errand);
    follow(errand);
    Load carried = errand.carried;
    errand.carried = null;
    if (carried == null) {
      return;
    }
    MobRef wolf = errand.wolf;
    PetFx.release(wolf);
    if (wolf.isValid()) {
      wolf.data().remove(CARRIED);
      carried.drop(wolf.location(), errand.owner.uuid());
    } else if (wolf.health() <= 0D || carried.saved() == null) {
      carried.drop(errand.owner.location(), errand.owner.uuid());
    }
    // A wolf gone alive was unloaded: its stack stays saved on it and drops when it loads again.
  }

  private void unloading(Errand errand) {
    end(errand);
    Load carried = errand.carried;
    errand.carried = null;
    if (carried != null && carried.saved() == null) {
      carried.drop(errand.owner.location(), errand.owner.uuid());
    }
  }

  private static void dropSaved(EntityRef wolf) {
    byte[] saved = wolf.data().get(CARRIED);
    if (saved == null || !wolf.isValid()) {
      return;
    }
    wolf.data().remove(CARRIED);
    ItemRef carried = AdaptApi.platform().host().items().deserialize(saved);
    UUID owner = wolf.tameOwner();
    if (carried == null || carried.isEmpty()) {
      return;
    }
    if (owner == null) {
      wolf.world().dropItem(wolf.location().position(), carried);
    } else {
      drop(wolf.location(), owner, carried);
    }
  }

  private void end(Errand errand) {
    running.remove(errand.wolf.uuid(), errand);
    releaseGoal(errand);
    FetchClaims.release(errand.wolf.uuid(), errand);
  }

  private static void releaseGoal(Errand errand) {
    if (errand.goal != null) {
      FetchClaims.release(errand.goal, errand);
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

  private final class Errand implements FetchClaims.Trip {
    private final PlayerRef owner;
    private final MobRef wolf;
    private final Loc spot;
    private final @Nullable UUID goal;
    private final double speed;
    private final long deadline;
    private final Pickup pickup;
    private final boolean wade;
    private final List<GoalEntry> follow = new ArrayList<>();
    private volatile @Nullable Load carried;
    private @Nullable Loc lastAt;

    private Errand(PlayerRef owner, MobRef wolf, Loc spot, @Nullable UUID goal, double speed, long deadline,
                   Pickup pickup, boolean wade) {
      this.owner = owner;
      this.wolf = wolf;
      this.spot = spot;
      this.goal = goal;
      this.speed = speed;
      this.deadline = deadline;
      this.pickup = pickup;
      this.wade = wade;
    }

    @Override
    public void callOff() {
      finish(this);
    }
  }
}
