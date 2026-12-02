package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Lookups the Golemancy abilities share: a player's awake golems, a golem's owner, and per-golem cooldowns. */
final class Golems {
  /** The glass of a golem's shot or throw where no projectile can fly it. */
  static final Id SHOT_GLASS = Id.minecraft("white_stained_glass");

  /** The Overseer's target outline colour, for pairs that mark a golem's target. */
  static final Rgb TARGET = new Rgb(255, 85, 85);
  private static final double SHOT_SPEED = 1.6D;
  /** Ticks a tossed item flies before it arrives. */
  static final int TOSS_TICKS = 12;
  private static final double TOSS_GRAVITY = 0.05D;
  private static final double HOME_CHEST_REACH = 96D;

  private Golems() {
  }

  /** The bound, awake golem behind {@code entity}, if it is one. */

  /** A harmless bolt from the golem's hands to {@code to} where clients draw bolts; false where none flew. */
  static boolean shot(MobRef golem, Loc to, Id trail) {
    Loc hand = golem.location().add(0D, golem.height() * 0.7D, 0D);
    Vec3 path = to.position().subtract(hand.position());
    double distance = path.length();
    if (distance < 1.0E-3D) {
      return false;
    }
    int ticks = Math.max(2, (int) Math.ceil(distance / SHOT_SPEED));
    return BoltPort.current().fire(golem, hand, path.normalize().multiply(SHOT_SPEED),
        BoltSpec.builder(AdaptIds.EntityStyles.BOLT).gravity(0D).drag(0D).trail(trail).lifetimeTicks(ticks).build()).isPresent();
  }

  /** {@code item} tossed in an arc from the golem's hands to {@code to} where clients draw thrown items; false where not. */
  static boolean toss(MobRef golem, Loc to, ItemRef item) {
    Loc hand = golem.location().add(0D, golem.height() * 0.8D, 0D);
    Vec3 path = to.position().subtract(hand.position());
    if (path.length() < 1.0E-3D) {
      return false;
    }
    Vec3 velocity = path.multiply(1D / TOSS_TICKS).add(0D, 0.5D * TOSS_GRAVITY * TOSS_TICKS, 0D);
    return ThrownPort.current().throwItem(golem, item, hand, velocity, ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
        .gravity(TOSS_GRAVITY).drag(0D).lifetimeTicks(TOSS_TICKS).build()).isPresent();
  }
  static Optional<GolemHandle> of(@Nullable EntityRef entity) {
    if (!(entity instanceof MobRef)) {
      return Optional.empty();
    }
    return GolemancyRuntime.handle(entity).filter(Golems::awake);
  }

  /** Whether the golem is bound, awake and has a living body. */
  static boolean awake(GolemHandle handle) {
    MobRef body = handle.entity();
    return !handle.isRetired() && !handle.isDormant() && body != null && body.isValid() && !body.isDead();
  }

  /** Whether the golem runs {@code core} in either slot. */
  static boolean runs(GolemHandle handle, GolemCoreType core) {
    return GolemMastery.cores(handle).contains(core);
  }

  /**
   * The level {@code parent} works at for the player: its own active level, or for an original a mutation stands in
   * for, the level the upgrade that sources it lends. 0 when the adaptation is missing or disabled.
   */
  static int level(@Nullable Adaptation<?> parent, PlayerRef player) {
    if (parent == null || !parent.isEnabled()) {
      return 0;
    }
    return Mutations.level(parent, (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player));
  }

  /** {@link #level(Adaptation, PlayerRef)} of the registered adaptation {@code id}. */
  static int level(Id id, PlayerRef player) {
    return level(PairAbility.owned(id, Adaptation.class), player);
  }

  /** The online owner of the golem, or null. */
  static @Nullable PlayerRef owner(GolemHandle handle) {
    return AdaptApi.platform().host().player(handle.owner());
  }

  /** Every awake golem of {@code owner} that is loaded. */
  static List<GolemHandle> all(UUID owner) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return List.of();
    }
    Collection<GolemHandle> loaded = registry.get().loadedOf(owner);
    List<GolemHandle> awake = new ArrayList<>(loaded.size());
    for (GolemHandle handle : loaded) {
      if (awake(handle)) {
        awake.add(handle);
      }
    }
    return awake;
  }

  /** The awake golems of {@code owner} within {@code radius} of {@code at} that match {@code filter}. */
  static List<GolemHandle> near(UUID owner, Loc at, double radius, Predicate<GolemHandle> filter) {
    List<GolemHandle> near = new ArrayList<>();
    double reach = radius * radius;
    for (GolemHandle handle : all(owner)) {
      Loc golem = handle.entity().location();
      if (golem.sameWorld(at) && golem.distanceSquared(at) <= reach && filter.test(handle)) {
        near.add(handle);
      }
    }
    return near;
  }

  /** The awake golems of {@code player} within {@code radius} of them. */
  static List<GolemHandle> near(PlayerRef player, double radius, Predicate<GolemHandle> filter) {
    return near(player.uuid(), player.location(), radius, filter);
  }

  /** The closest of {@code golems} to {@code at}, or null when there are none. */
  static @Nullable GolemHandle nearest(List<GolemHandle> golems, Loc at) {
    GolemHandle best = null;
    double bestDistance = Double.MAX_VALUE;
    for (GolemHandle handle : golems) {
      double distance = handle.entity().location().distanceSquared(at);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = handle;
      }
    }
    return best;
  }

  /**
   * The inventory of the golem's home chest when it has one in a loaded world within reach of the golem, else null.
   * Callers run on the golem's thread.
   */
  static @Nullable InventoryRef homeChest(GolemHandle handle) {
    GolemAnchor anchor = handle.state().homeChest();
    if (anchor == null) {
      return null;
    }
    WorldRef world = AdaptApi.platform().host().world(anchor.world());
    Loc golem = handle.entity().location();
    if (world == null || !world.equals(golem.world())) {
      return null;
    }
    double dx = golem.x() - anchor.x();
    double dz = golem.z() - anchor.z();
    if (dx * dx + dz * dz > HOME_CHEST_REACH * HOME_CHEST_REACH) {
      return null;
    }
    BlockRef block = world.blockAt(anchor.x(), anchor.y(), anchor.z());
    return block == null ? null : block.container();
  }

  /** The living thing behind a hit: the shooter of a projectile, else the damager itself. */
  static @Nullable LivingRef attacker(@Nullable EntityRef damager) {
    if (damager instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter ? shooter : null;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  /**
   * The golem hit behind {@code e} when an awake golem of an online owner struck a living thing other than its owner
   * or another golem: by hand when {@code melee}, else by hand or by a projectile it shot. Null otherwise.
   */
  static @Nullable Hit hit(EntityDamageByEntityEvent e, boolean melee) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef victim) || victim.isDead()) {
      return null;
    }
    EntityRef striker = e.damager();
    if (!melee && striker instanceof ProjectileRef projectile) {
      striker = projectile.shooter();
    }
    Optional<GolemHandle> golem = of(striker);
    if (golem.isEmpty() || golem.get().owner().equals(victim.uuid()) || of(victim).isPresent()) {
      return null;
    }
    PlayerRef owner = owner(golem.get());
    return owner == null ? null : new Hit(golem.get(), owner, victim);
  }

  /** The hit taken behind {@code e} when an awake golem of an online owner was struck by a living thing, else null. */
  static @Nullable Hit struck(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof MobRef body)) {
      return null;
    }
    Optional<GolemHandle> golem = of(body);
    LivingRef attacker = attacker(e.damager());
    if (golem.isEmpty() || attacker == null || attacker.isDead() || attacker.uuid().equals(golem.get().owner())
        || of(attacker).isPresent()) {
      return null;
    }
    PlayerRef owner = owner(golem.get());
    return owner == null ? null : new Hit(golem.get(), owner, attacker);
  }

  /** A golem, its online owner, and the other side of a hit: the victim of its blow or the attacker of one it took. */
  record Hit(GolemHandle golem, PlayerRef owner, LivingRef other) {
    MobRef body() {
      return golem.entity();
    }
  }

  /** A ready-at time per golem, for abilities that limit how often each golem acts. */
  static final class Cooldowns {
    private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();

    /** Whether the golem is off cooldown at {@code now}. */
    boolean ready(UUID golem, long now) {
      Long at = readyAt.get(golem);
      return at == null || now >= at;
    }

    /** Starts the golem's cooldown of {@code millis} from {@code now}. */
    void start(UUID golem, long now, long millis) {
      readyAt.put(golem, now + Math.max(0L, millis));
      if (readyAt.size() > 256) {
        readyAt.values().removeIf((Long at) -> at <= now);
      }
    }

    /** Takes the golem's turn when it is ready: true and the cooldown starts, else false. */
    boolean take(UUID golem, long now, long millis) {
      if (!ready(golem, now)) {
        return false;
      }
      start(golem, now, millis);
      return true;
    }

    void clear() {
      readyAt.clear();
    }
  }
}
