package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The recent hits each player dealt and took, fed by one monitor of uncancelled entity damage. Projectile shooters and
 * pet owners are resolved, so an arrow or a pet bite counts as its owner's hit. A hostile mob taking aim at a player
 * counts toward {@link #inCombat} only.
 */
public final class CombatTag {
  /** Most entries kept per player. */
  public static final int MAX_ENTRIES = 64;
  /** Entries older than this are dropped. */
  public static final long KEEP_MILLIS = 60_000L;

  private static final Map<UUID, Deque<Entry>> LOG = new ConcurrentHashMap<>();

  public enum Side { DEALT, TAKEN, EITHER }

  public enum Via { MELEE, PROJECTILE, PET, ANY }

  private CombatTag() {
  }

  /** Millis since the player's newest hit on {@code side}, against players only when asked; Long.MAX_VALUE when none. */
  public static long since(PlayerRef player, Side side, boolean playersOnly) {
    long now = AdaptApi.clock().millis();
    Entry newest = newest(player.uuid(), (Entry entry) -> !entry.aim() && matches(entry.side(), side)
        && (!playersOnly || entry.otherIsPlayer()));
    return newest == null ? Long.MAX_VALUE : now - newest.at();
  }

  /** A hit either way, or a hostile mob taking aim, within the window; farmed mobs, pets and golems never count. */
  public static boolean inCombat(PlayerRef player, long windowMillis) {
    return newest(player.uuid(), (Entry entry) -> entry.natural(), windowMillis) != null;
  }

  /** A hit between this player and another player either way within the window. */
  public static boolean inPvp(PlayerRef player, long windowMillis) {
    return newest(player.uuid(), (Entry entry) -> !entry.aim() && entry.otherIsPlayer(), windowMillis) != null;
  }

  /** The online players who hit {@code victim} within the window, newest first; arrows and pets count as theirs. */
  public static List<PlayerRef> recentAttackers(PlayerRef victim, long windowMillis) {
    Set<UUID> seen = new LinkedHashSet<>();
    for (Entry entry : recent(victim.uuid(), windowMillis)) {
      if (!entry.aim() && entry.side() == Side.TAKEN && entry.otherIsPlayer()) {
        seen.add(entry.other());
      }
    }
    List<PlayerRef> attackers = new ArrayList<>();
    for (UUID id : seen) {
      PlayerRef attacker = AdaptApi.platform().host().player(id);
      if (attacker != null) {
        attackers.add(attacker);
      }
    }
    return attackers;
  }

  /** {@code attacker}, or the projectile or pet it sent, hit the player within the window. */
  public static boolean hitBy(PlayerRef player, EntityRef attacker, long windowMillis) {
    UUID id = attacker.uuid();
    return newest(player.uuid(), (Entry entry) -> !entry.aim() && entry.side() == Side.TAKEN
        && (id.equals(entry.other()) || id.equals(entry.direct())), windowMillis) != null;
  }

  /** {@code attacker} hit {@code target} by {@code via} within the window. */
  public static boolean hit(PlayerRef attacker, EntityRef target, Via via, long windowMillis) {
    UUID id = target.uuid();
    return newest(attacker.uuid(), (Entry entry) -> entry.side() == Side.DEALT && id.equals(entry.other())
        && (via == Via.ANY || via == entry.via()), windowMillis) != null;
  }

  /** The arrows {@code shooter} landed on {@code target} that are still in the world, oldest first. */
  public static List<UUID> stuckArrows(PlayerRef shooter, EntityRef target) {
    List<UUID> arrows = new ArrayList<>();
    List<Entry> entries = recent(shooter.uuid(), KEEP_MILLIS);
    for (int i = entries.size() - 1; i >= 0; i--) {
      Entry entry = entries.get(i);
      if (entry.side() == Side.DEALT && entry.via() == Via.PROJECTILE && entry.arrow()
          && target.uuid().equals(entry.other()) && !arrows.contains(entry.direct())) {
        EntityRef arrow = AdaptApi.platform().host().entity(entry.direct());
        if (arrow != null && arrow.isValid()) {
          arrows.add(entry.direct());
        }
      }
    }
    return arrows;
  }

  /** The owner's living pets that bit {@code target} within the window. */
  public static List<LivingRef> biters(PlayerRef owner, EntityRef target, long windowMillis) {
    Set<UUID> seen = new LinkedHashSet<>();
    for (Entry entry : recent(owner.uuid(), windowMillis)) {
      if (entry.side() == Side.DEALT && entry.via() == Via.PET && target.uuid().equals(entry.other())) {
        seen.add(entry.direct());
      }
    }
    List<LivingRef> pets = new ArrayList<>();
    for (UUID id : seen) {
      if (AdaptApi.platform().host().entity(id) instanceof LivingRef pet && pet.isValid() && !pet.isDead()) {
        pets.add(pet);
      }
    }
    return pets;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Feed());
    registrar.listener(new PairStateCleanup(CombatTag::forget, CombatTag::clear));
  }

  static void forget(UUID player) {
    LOG.remove(player);
  }

  static void clear() {
    LOG.clear();
  }

  private static boolean matches(Side entry, Side wanted) {
    return wanted == Side.EITHER || wanted == entry;
  }

  private static @Nullable Entry newest(UUID player, Predicate<Entry> filter) {
    return newest(player, filter, KEEP_MILLIS);
  }

  private static @Nullable Entry newest(UUID player, Predicate<Entry> filter, long windowMillis) {
    for (Entry entry : recent(player, windowMillis)) {
      if (filter.test(entry)) {
        return entry;
      }
    }
    return null;
  }

  /** The player's entries within the window, newest first. */
  private static List<Entry> recent(UUID player, long windowMillis) {
    Deque<Entry> entries = LOG.get(player);
    if (entries == null) {
      return List.of();
    }
    long oldest = AdaptApi.clock().millis() - Math.min(windowMillis, KEEP_MILLIS);
    List<Entry> found = new ArrayList<>();
    synchronized (entries) {
      for (Entry entry : entries) {
        if (entry.at() < oldest) {
          break;
        }
        found.add(entry);
      }
    }
    return found;
  }

  private static void record(UUID player, Entry entry) {
    Deque<Entry> entries = LOG.computeIfAbsent(player, (UUID id) -> new ArrayDeque<>());
    long oldest = entry.at() - KEEP_MILLIS;
    synchronized (entries) {
      entries.addFirst(entry);
      while (entries.size() > MAX_ENTRIES || (!entries.isEmpty() && entries.peekLast().at() < oldest)) {
        entries.removeLast();
      }
    }
  }

  private static boolean companion(EntityRef entity) {
    return (entity.tameOwner() != null && AdaptApi.platform().host().animals().isTamed(entity))
        || GolemancyRuntime.handle(entity).isPresent();
  }

  /**
   * One hit as one player saw it. {@code other} is the resolved other side (the shooter or pet owner for a hit taken,
   * the victim for a hit dealt); {@code direct} is the entity that struck (the arrow or pet, or the attacker itself).
   */
  private record Entry(long at, Side side, Via via, UUID other, UUID direct, boolean otherIsPlayer, boolean natural,
                       boolean arrow, boolean aim) {
  }

  /** Feeds the log; registered once through {@link #register}. */
  public static final class Feed {
    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityDamageByEntityEvent e) {
      if (e.isCancelled() || !(e.entity() instanceof LivingRef victim)) {
        return;
      }
      EntityRef direct = e.damager();
      Via via = Via.MELEE;
      EntityRef attacker = direct;
      UUID petOwner = null;
      boolean arrow = false;
      if (direct instanceof ProjectileRef projectile) {
        via = Via.PROJECTILE;
        arrow = projectile.has(EntityTrait.ARROW);
        attacker = projectile.shooter();
      } else if (direct.tameOwner() != null && AdaptApi.platform().host().animals().isTamed(direct)) {
        via = Via.PET;
        petOwner = direct.tameOwner();
      }
      long now = AdaptApi.clock().millis();
      UUID dealer = attacker instanceof PlayerRef player ? player.uuid() : petOwner;
      if (dealer != null && !dealer.equals(victim.uuid())) {
        boolean natural = victim instanceof PlayerRef
            || (!companion(victim) && !farmed(dealer, victim));
        record(dealer, new Entry(now, Side.DEALT, via, victim.uuid(), direct.uuid(), victim instanceof PlayerRef,
            natural, arrow, false));
      }
      if (victim instanceof PlayerRef player) {
        UUID other = dealer != null ? dealer : attacker == null ? direct.uuid() : attacker.uuid();
        if (other.equals(player.uuid())) {
          return;
        }
        boolean otherIsPlayer = attacker instanceof PlayerRef;
        boolean natural = otherIsPlayer
            || (via != Via.PET && attacker != null && !companion(attacker) && !Mutations.farmed(player, attacker));
        record(player.uuid(), new Entry(now, Side.TAKEN, via, other, direct.uuid(), otherIsPlayer, natural, arrow,
            false));
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityTargetEvent e) {
      if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !e.entity().has(EntityTrait.ENEMY)
          || companion(e.entity()) || Mutations.farmed(player, e.entity())) {
        return;
      }
      record(player.uuid(), new Entry(AdaptApi.clock().millis(), Side.TAKEN, Via.MELEE, e.entity().uuid(),
          e.entity().uuid(), false, true, false, true));
    }

    private static boolean farmed(UUID dealer, LivingRef victim) {
      PlayerRef player = AdaptApi.platform().host().player(dealer);
      return player != null && Mutations.farmed(player, victim);
    }
  }
}
