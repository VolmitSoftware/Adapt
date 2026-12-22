package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How a player stood when they threw a splash or lingering potion they brewed, kept from launch until the tick after
 * it lands, so splash abilities read the throw without each listening for launches.
 */
public final class BrewThrows {
  static final long KEEP_TICKS = 600L;
  private static final Set<Id> THROWN = Set.of(Id.minecraft("splash_potion"), Id.minecraft("lingering_potion"));
  private static final Map<UUID, Entry> THROWS = new ConcurrentHashMap<>();

  private BrewThrows() {
  }

  /** The thrower's state at launch: sneaking, sprinting, pitch, off hand item, eye position and launch tick. */
  public record Throw(PlayerRef thrower, boolean sneaking, boolean sprinting, float pitch, ItemRef offHand, Loc from,
                      long tick) {
  }

  /** The throw behind {@code potion}, or null when it is not a brewed potion its brewer threw, or it landed earlier. */
  public static @Nullable Throw at(ProjectileRef potion) {
    Entry entry = THROWS.get(potion.uuid());
    if (entry == null) {
      return null;
    }
    if (stale(entry, AdaptApi.clock().tick())) {
      THROWS.remove(potion.uuid());
      return null;
    }
    return entry.thrown();
  }

  static void launched(ProjectileRef potion) {
    if (!THROWN.contains(potion.type())) {
      return;
    }
    PlayerRef thrower = Brews.brewerThrew(potion, potion.item());
    if (thrower == null) {
      return;
    }
    long now = AdaptApi.clock().tick();
    THROWS.values().removeIf((Entry entry) -> stale(entry, now));
    Loc eye = thrower.eyeLocation();
    THROWS.put(potion.uuid(), new Entry(new Throw(thrower, thrower.isSneaking(), thrower.isSprinting(), eye.pitch(),
        thrower.inventory().offHand().copy(), eye, now), -1L));
  }

  static void landed(ProjectileRef potion) {
    Entry entry = THROWS.get(potion.uuid());
    if (entry != null && entry.hitTick() < 0L) {
      THROWS.put(potion.uuid(), new Entry(entry.thrown(), AdaptApi.clock().tick()));
    }
  }

  static void clear() {
    THROWS.clear();
  }

  private static boolean stale(Entry entry, long now) {
    return now - entry.thrown().tick() > KEEP_TICKS || (entry.hitTick() >= 0L && now > entry.hitTick() + 1L);
  }

  private record Entry(Throw thrown, long hitTick) {
  }

  /** Captures every launch of a brewed potion; registered once for the whole skill. */
  public static final class Listener {
    @Handle(priority = EventPriority.MONITOR)
    public void on(ProjectileLaunchEvent e) {
      if (!e.isCancelled()) {
        launched(e.projectile());
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(ProjectileHitEvent e) {
      landed(e.projectile());
    }

    @Handle
    public void on(AdaptStoppingEvent e) {
      clear();
    }
  }
}
