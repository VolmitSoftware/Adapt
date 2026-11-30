package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * What the Stasis Field and Time Bomb abilities share. Once Chronos is mutated both are carried by Frozen Moment, so a
 * field is the bubble a Frozen Moment shard opens where it lands.
 */
final class StasisKit {
  static final int MAX_PINNED = 16;
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id AMETHYST_SHARD = Id.minecraft("amethyst_shard");

  private StasisKit() {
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

  /** Projectiles inside {@code field} that {@code accept} lets through, at most {@code limit}. */
  static List<ProjectileRef> projectiles(Field field, int limit, Predicate<ProjectileRef> accept) {
    List<ProjectileRef> found = new ArrayList<>();
    Loc center = field.center();
    double radius = field.radius();
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof ProjectileRef)) {
      if (found.size() >= limit) {
        break;
      }
      if (entity instanceof ProjectileRef projectile && projectile.isValid() && !projectile.isDead()
          && field.contains(projectile.location()) && accept.test(projectile)) {
        found.add(projectile);
      }
    }
    return found;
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
   * Spots Frozen Moment fields opening for one ability's owners: {@link #landing} at LOWEST notes a shard landing,
   * {@link #landed} at MONITOR turns it into a field once the bubble is really there.
   */
  static final class FieldWatch {
    private final Adaptation<?> ability;
    private final Map<UUID, UUID> landing = new ConcurrentHashMap<>();
    private final Map<UUID, List<Field>> fields = new ConcurrentHashMap<>();

    FieldWatch(Adaptation<?> ability) {
      this.ability = ability;
    }

    void landing(ProjectileHitEvent e) {
      ProjectileRef shard = e.projectile();
      if (!shard.type().equals(SNOWBALL) || !(shard.shooter() instanceof PlayerRef player)) {
        return;
      }
      ItemRef item = shard.item();
      FrozenMoment moment = frozenMoment();
      if (item == null || !item.type().equals(AMETHYST_SHARD) || moment == null || moment.getActiveLevel(player) <= 0
          || ability.getActiveLevel(player) <= 0) {
        return;
      }
      landing.put(shard.uuid(), player.uuid());
    }

    /** The field the shard of {@code e} opened, or null when it opened none for this ability. */
    @Nullable Field landed(ProjectileHitEvent e) {
      UUID ownerId = landing.remove(e.projectile().uuid());
      FrozenMoment moment = frozenMoment();
      if (ownerId == null || moment == null) {
        return null;
      }
      Loc center = e.projectile().location();
      PlayerRef owner = AdaptApi.platform().host().player(ownerId);
      int level = owner == null ? 0 : moment.getActiveLevel(owner);
      if (level <= 0 || !moment.stasis.insideOwnBubble(ownerId, center)) {
        return null;
      }
      int ticks = (int) Math.max(1L, moment.getDurationMillis(level) / 50L);
      return open(ownerId, center, moment.getRadius(level), ticks);
    }

    /** Tracks a field this ability opened itself, such as a continued bubble. */
    Field open(UUID ownerId, Loc center, double radius, int ticks) {
      Field field = new Field(ownerId, center, radius, ticks);
      fields.computeIfAbsent(ownerId, (UUID unused) -> new CopyOnWriteArrayList<>()).add(field);
      if (!AdaptApi.scheduler().runAt(center, () -> end(field), ticks)) {
        end(field);
      }
      return field;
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
      landing.values().removeIf(ownerId::equals);
    }
  }
}
