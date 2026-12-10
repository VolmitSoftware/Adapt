package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What the Stasis Field and Time Bomb abilities share. Once Chronos is mutated both are carried by Frozen Moment, so a
 * field is the bubble a Frozen Moment shard opens where it lands.
 */
final class StasisKit {
  static final int MAX_PINNED = 16;
  static final Id AMETHYST_SHARD = Id.minecraft("amethyst_shard");
  /** Fastest shot a field expects, in blocks a tick; a fully drawn arrow flies about three. */
  private static final double MAX_SHOT_SPEED = 4D;

  private StasisKit() {
  }

  /**
   * Stops {@code entity}'s ticks for {@code ticks} where entities tick for real, so it hangs with its spin and momentum
   * kept and resumes exactly as it was on {@link #release}. False elsewhere, where the caller zeroes and restores
   * velocity as before.
   */
  static boolean freeze(EntityRef entity, int ticks) {
    return ChronosTime.freeze(entity, ticks);
  }

  static void release(EntityRef entity) {
    ChronosTime.release(entity);
  }

  static @Nullable FrozenMoment frozenMoment() {
    FrozenMoment moment = PairAbility.owned(FrozenMoment.ID, FrozenMoment.class);
    return moment == null || !moment.isEnabled() ? null : moment;
  }

  /** Living non-player entities inside {@code field} that it holds for its caster, at most {@code limit}. */
  static List<LivingRef> pinned(Adaptation<?> ability, Field field, int limit) {
    List<LivingRef> found = new ArrayList<>();
    Loc center = field.center();
    double radius = field.radius();
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !(candidate instanceof PlayerRef))) {
      if (found.size() >= limit) {
        break;
      }
      if (entity instanceof LivingRef living && !living.isDead() && holds(ability, field, living)) {
        found.add(living);
      }
    }
    return found;
  }

  /** Whether {@code field} holds {@code living}: inside it, not a player, the caster's pet or a minion. */
  static boolean holds(Adaptation<?> ability, Field field, LivingRef living) {
    return !(living instanceof PlayerRef) && field.contains(living.location())
        && !ability.isProtectedFriendlyOwned(field.owner(), living) && !Minions.isMinion(living);
  }

  /** Remembers one tick of flight around a field so a shot can cross the rim between samples. */
  static final class ProjectileSweep {
    private static final int MAX_SAMPLES = 64;
    // Position and velocity samples can differ slightly as drag and gravity are applied.
    private static final double STEP_TOLERANCE_SQUARED = 0.25D * 0.25D;

    private Map<UUID, Sample> previous = Map.of();

    List<Crossing> sample(Field field, int limit, Predicate<ProjectileRef> accept) {
      if (limit <= 0) {
        previous = Map.of();
        return List.of();
      }
      Map<UUID, Sample> current = new HashMap<>();
      List<Crossing> found = new ArrayList<>();
      Loc center = field.center();
      double reach = field.radius() + MAX_SHOT_SPEED;
      for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), reach, reach, reach),
          (EntityRef candidate) -> candidate instanceof ProjectileRef)) {
        if (found.size() >= limit) {
          break;
        }
        if (!(entity instanceof ProjectileRef projectile) || !AdaptApi.scheduler().owns(projectile)
            || !projectile.isValid() || projectile.isDead() || !accept.test(projectile)) {
          continue;
        }
        Loc at = projectile.location();
        if (!at.sameWorld(center)) {
          continue;
        }
        if (field.contains(at)) {
          found.add(new Crossing(projectile, at, at));
          continue;
        }
        Sample now = new Sample(at, projectile.velocity(), projectile.ticksLived());
        Sample before = previous.get(projectile.uuid());
        if (before != null && now.continues(before)) {
          Vec3 nearest = center.position().nearestOnSegment(before.at().position(), at.position());
          if (nearest.distanceSquared(center.position()) <= field.radiusSquared) {
            found.add(new Crossing(projectile, at, at.withPosition(nearest)));
            continue;
          }
        }
        if (current.size() < MAX_SAMPLES) {
          current.put(projectile.uuid(), now);
        }
      }
      previous = current;
      return found;
    }

    private record Sample(Loc at, Vec3 velocity, int age) {
      private boolean continues(Sample before) {
        Vec3 step = at.position().subtract(before.at.position());
        return age == before.age + 1 && at.sameWorld(before.at)
            && step.lengthSquared() <= MAX_SHOT_SPEED * MAX_SHOT_SPEED
            && step.distanceSquared(before.velocity) <= STEP_TOLERANCE_SQUARED && step.dot(velocity) > 0D;
      }
    }
  }

  record Crossing(ProjectileRef projectile, Loc observedAt, Loc holdAt) {
    boolean stillThere() {
      return AdaptApi.scheduler().owns(projectile) && AdaptApi.scheduler().owns(holdAt)
          && projectile.isValid() && !projectile.isDead() && observedAt.equals(projectile.location());
    }

    void pullInside() {
      if (!observedAt.equals(holdAt)) {
        projectile.teleport(holdAt, TeleportCause.PLUGIN);
      }
    }
  }

  /** One Frozen Moment field as an ability saw it open. */
  static final class Field {
    private final UUID owner;
    private final Loc center;
    private final double radius;
    private final double radiusSquared;
    private final int ticks;
    private final List<Runnable> onEnd = new CopyOnWriteArrayList<>();
    private volatile boolean ended;
    private final AtomicInteger extraTicks = new AtomicInteger();

    private Field(UUID owner, Loc center, double radius, int ticks) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.radiusSquared = radius * radius;
      this.ticks = ticks;
    }

    UUID owner() {
      return owner;
    }

    Loc center() {
      return center;
    }

    double radius() {
      return radius;
    }

    /** How long the field holds from the moment it opens, in ticks. */
    int ticks() {
      return ticks;
    }

    boolean ended() {
      return ended;
    }

    boolean contains(Loc at) {
      return at.sameWorld(center) && at.distanceSquared(center) <= radiusSquared;
    }

    /** Runs {@code task} once when the field ends, at once when it already has. */
    void onEnd(Runnable task) {
      if (ended) {
        task.run();
        return;
      }
      onEnd.add(task);
    }

    private void end() {
      if (ended) {
        return;
      }
      ended = true;
      for (Runnable task : onEnd) {
        task.run();
      }
      onEnd.clear();
    }
  }

  /**
   * Tracks the Frozen Moment fields that open for one ability's owners, whichever way the shard flew.
   */
  static final class FieldWatch {
    private final Adaptation<?> ability;
    private final Map<UUID, List<Field>> fields = new ConcurrentHashMap<>();

    FieldWatch(Adaptation<?> ability, @Nullable Consumer<Field> opened) {
      this.ability = ability;
      FrozenMoment.listen(ability.getId(), (PlayerRef owner, int level, Loc center, double radius, int ticks) -> {
        if (ability.isEnabled() && ability.getActiveLevel(owner) > 0) {
          Field field = open(owner.uuid(), center, radius, ticks);
          if (opened != null) {
            opened.accept(field);
          }
        }
      });
    }

    /** Tracks a field this ability opened itself, such as a continued bubble. */
    Field open(UUID ownerId, Loc center, double radius, int ticks) {
      Field field = new Field(ownerId, center, radius, ticks);
      fields.computeIfAbsent(ownerId, (UUID unused) -> new CopyOnWriteArrayList<>()).add(field);
      endWhenDue(field, ticks);
      return field;
    }

    /** Keeps the field tracked {@code ticks} longer, for a bubble that was stretched by as much. */
    void extend(Field field, int ticks) {
      if (!field.ended) {
        field.extraTicks.addAndGet(Math.max(0, ticks));
      }
    }

    private void endWhenDue(Field field, long ticks) {
      if (!AdaptApi.scheduler().runAt(field.center, () -> {
        int extra = field.extraTicks.getAndSet(0);
        if (extra > 0 && !field.ended) {
          endWhenDue(field, extra);
        } else {
          end(field);
        }
      }, Math.max(1L, ticks))) {
        end(field);
      }
    }

    boolean any() {
      return !fields.isEmpty();
    }

    /** Every live field of every owner. */
    List<Field> all() {
      List<Field> all = new ArrayList<>();
      for (UUID ownerId : fields.keySet()) {
        all.addAll(live(ownerId));
      }
      return all;
    }

    /** The owner's live fields; a field whose bubble is gone ends here. */
    List<Field> live(UUID ownerId) {
      List<Field> owned = fields.get(ownerId);
      if (owned == null) {
        return List.of();
      }
      FrozenMoment moment = frozenMoment();
      List<Field> live = new ArrayList<>(owned.size());
      for (Field field : owned) {
        if (moment == null || !moment.stasis.insideOwnBubble(ownerId, field.center())) {
          end(field);
        } else {
          live.add(field);
        }
      }
      return live;
    }

    /** The owner's live field around {@code at}, or null. */
    @Nullable Field around(UUID ownerId, Loc at) {
      if (fields.isEmpty()) {
        return null;
      }
      for (Field field : live(ownerId)) {
        if (field.contains(at)) {
          return field;
        }
      }
      return null;
    }

    /** The owner's live field holding {@code living}, or null. */
    @Nullable Field pinning(UUID ownerId, LivingRef living) {
      Field field = around(ownerId, living.location());
      return field != null && holds(ability, field, living) ? field : null;
    }

    void end(Field field) {
      List<Field> owned = fields.get(field.owner());
      if (owned != null) {
        owned.remove(field);
        if (owned.isEmpty()) {
          fields.remove(field.owner(), owned);
        }
      }
      field.end();
    }

    void endAll(UUID ownerId) {
      List<Field> owned = fields.remove(ownerId);
      if (owned != null) {
        for (Field field : owned) {
          field.end();
        }
      }
    }
  }
}
