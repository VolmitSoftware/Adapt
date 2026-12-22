package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Every earth slam, as pair abilities see it: Landshaper's own, {@link Landshaper#slamFrom} and the Earth Mover wave.
 * Modifiers shape each target before it is heaved; routes hear the slam once after.
 */
public final class Slams {
  private static final Map<String, Consumer<Slam>> ROUTES = new ConcurrentHashMap<>();
  private static final Map<String, Modifier> MODIFIERS = new ConcurrentHashMap<>();
  private static final AtomicLong IDS = new AtomicLong();

  private Slams() {
  }

  /** One finished slam. {@code hit} holds only targets that passed Landshaper's target rules. */
  public record Slam(PlayerRef owner, long id, Loc origin, Vec3 direction, int length, double halfWidth, int level,
                     double damage, List<LivingRef> hit, @Nullable ItemRef weapon) {
  }

  /** Shapes one target of a slam before it is heaved. */
  public interface Modifier {
    void shape(Pending slam, LivingRef target);
  }

  /** One target's share of a slam while modifiers run. */
  public static final class Pending {
    private final PlayerRef owner;
    private final long id;
    private final int level;
    private final @Nullable ItemRef weapon;
    private double damage;
    private boolean push = true;
    private boolean durabilityWaived;

    Pending(PlayerRef owner, long id, int level, @Nullable ItemRef weapon, double damage) {
      this.owner = owner;
      this.id = id;
      this.level = level;
      this.weapon = weapon;
      this.damage = damage;
    }

    public PlayerRef owner() {
      return owner;
    }

    public long id() {
      return id;
    }

    public int level() {
      return level;
    }

    public @Nullable ItemRef weapon() {
      return weapon;
    }

    public double damage() {
      return damage;
    }

    public void scaleDamage(double factor) {
      damage = Math.max(0D, damage * factor);
    }

    public void addDamage(double flat) {
      damage = Math.max(0D, damage + flat);
    }

    public void cancelPush() {
      push = false;
    }

    public boolean pushes() {
      return push;
    }

    public void waiveDurability() {
      durabilityWaived = true;
    }

    public boolean durabilityWaived() {
      return durabilityWaived;
    }
  }

  /** Hears every slam under {@code key}; a second route under the same key replaces the first. */
  public static void route(String key, Consumer<Slam> handler) {
    ROUTES.put(key, handler);
  }

  /** Shapes every slam target under {@code key} until the subscription is cancelled. */
  public static Subscription modifier(String key, Modifier modifier) {
    MODIFIERS.put(key, modifier);
    return () -> MODIFIERS.remove(key, modifier);
  }

  /**
   * Targets on a slam-shaped line with Landshaper's geometry and target rules, nearest first in entity order; deals
   * nothing. Empty where Landshaper is not registered.
   */
  public static List<LivingRef> line(PlayerRef owner, Loc origin, Vec3 direction, double length, double halfWidth,
                                     int cap) {
    return AdaptApi.content().adaptation(Landshaper.ID).filter(Landshaper.class::isInstance).map(Landshaper.class::cast)
        .map((Landshaper landshaper) -> landshaper.targets(owner, origin, direction, length, halfWidth, cap))
        .orElse(List.of());
  }

  public static long nextId() {
    return IDS.incrementAndGet();
  }

  /** Runs every modifier over {@code target} and returns its shaped share. */
  public static Pending shape(PlayerRef owner, long id, int level, @Nullable ItemRef weapon, double damage,
                              LivingRef target) {
    Pending pending = new Pending(owner, id, level, weapon, damage);
    for (Modifier modifier : MODIFIERS.values()) {
      modifier.shape(pending, target);
    }
    return pending;
  }

  public static void publish(Slam slam) {
    for (Consumer<Slam> route : ROUTES.values()) {
      route.accept(slam);
    }
  }
}
