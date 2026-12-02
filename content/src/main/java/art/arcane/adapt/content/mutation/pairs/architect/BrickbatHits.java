package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Reads Brickbat throws for the abilities that change them. A flung block is a snowball marked by the shared throw code,
 * shot by a player and showing a block, or a registered thrown block on modded servers, which raises no projectile hit
 * event and reaches {@link #onModded} listeners instead. Its hit lands a moment later as ability damage from the
 * thrower, which {@link #landing} matches back to the throw so an ability can add to that damage.
 */
public final class BrickbatHits {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final long LANDING_WINDOW_MILLIS = 3000L;
  private static final Map<Id, Consumer<Throw>> MODDED = new ConcurrentHashMap<>();
  private static final Map<Id, Consumer<Launch>> LAUNCHES = new ConcurrentHashMap<>();
  private static final Map<Id, Predicate<PlayerRef>> CARRIERS = new ConcurrentHashMap<>();
  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

  /** One thrown block as it lands: who threw it, the block, what it hit (null for the ground) and where. */
  public record Throw(PlayerRef thrower, Id block, @Nullable LivingRef target, Loc impact, EntityRef ball) {
  }

  /** A block leaving the thrower's hand as a modded thrown block, and the entity it flies as. */
  public record Launch(PlayerRef thrower, Id block, EntityRef flying) {
  }

  private record Pending(UUID thrower, Throw hit, long atMillis) {
  }

  /** The Brickbat throw this hit ends, or null when the projectile is not a block a player threw. */
  public static @Nullable Throw of(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    if (ball == null || !SNOWBALL.equals(ball.type()) || ball.data() == null || !ball.data().has(AxeThrow.FLUNG_KEY)
        || !(ball.shooter() instanceof PlayerRef thrower)) {
      return null;
    }
    ItemRef shown = ball.item();
    if (shown == null || shown.isEmpty() || !AdaptApi.platform().host().items().isBlock(shown.type())) {
      return null;
    }
    LivingRef target = e.hitEntity() instanceof LivingRef living && !living.uuid().equals(thrower.uuid()) ? living : null;
    return new Throw(thrower, shown.type(), target, ball.location(), ball);
  }

  /** Hears every modded Brickbat hit; {@code key} replaces an earlier listener under the same key. */
  public static void onModded(Id key, Consumer<Throw> listener) {
    MODDED.put(key, listener);
  }

  /** Passes a modded thrown block's hit to every listener, as {@link #of} does for a snowball's. */
  public static void moddedHit(PlayerRef thrower, ThrownHit hit, ItemRef look) {
    if (look == null || look.isEmpty()) {
      return;
    }
    LivingRef target = hit.entity() instanceof LivingRef living && !living.uuid().equals(thrower.uuid()) ? living : null;
    Throw thrown = new Throw(thrower, look.type(), target, hit.at(), hit.thrown().entity());
    for (Consumer<Throw> listener : MODDED.values()) {
      try {
        listener.accept(thrown);
      } catch (Throwable error) {
        AdaptApi.log().error("Brickbat hit listener failed", error);
      }
    }
  }

  /** Hears every modded Brickbat launch; {@code key} replaces an earlier listener under the same key. */
  public static void onLaunch(Id key, Consumer<Launch> listener) {
    LAUNCHES.put(key, listener);
  }

  /** Runs every launch listener for a block that just left {@code thrower}'s hand. */
  public static void launched(PlayerRef thrower, Id block, EntityRef flying) {
    Launch launch = new Launch(thrower, block, flying);
    for (Consumer<Launch> listener : LAUNCHES.values()) {
      try {
        listener.accept(launch);
      } catch (Throwable error) {
        AdaptApi.log().error("Brickbat launch listener failed", error);
      }
    }
  }

  /**
   * Lets a modded throw by a player {@code carries} accepts inherit that player's motion on top of the aimed arc;
   * {@code key} replaces an earlier rule under the same key.
   */
  public static void carriesMotion(Id key, Predicate<PlayerRef> carries) {
    CARRIERS.put(key, carries);
  }

  /** Whether any ability makes {@code thrower}'s next modded throw carry their motion. */
  public static boolean carried(PlayerRef thrower) {
    for (Predicate<PlayerRef> carries : CARRIERS.values()) {
      if (carries.test(thrower)) {
        return true;
      }
    }
    return false;
  }

  /** Remembers a throw that hit a creature so the damage it deals next can be matched to it. */
  public void expect(Throw hit) {
    if (hit.target() == null) {
      return;
    }
    long now = System.currentTimeMillis();
    if (pending.size() > 256) {
      pending.values().removeIf((Pending old) -> now - old.atMillis() > LANDING_WINDOW_MILLIS);
    }
    pending.put(hit.target().uuid(), new Pending(hit.thrower().uuid(), hit, now));
  }

  /** The expected throw whose damage this is, taken out of the list, or null for any other damage. */
  public @Nullable Throw landing(EntityDamageByEntityEvent e) {
    if (pending.isEmpty() || !AbilityDamage.dealing()) {
      return null;
    }
    EntityRef victim = e.entity();
    Pending waiting = pending.get(victim.uuid());
    EntityRef damager = e.damager();
    if (waiting == null || damager == null || !waiting.thrower().equals(damager.uuid())) {
      return null;
    }
    pending.remove(victim.uuid(), waiting);
    return System.currentTimeMillis() - waiting.atMillis() <= LANDING_WINDOW_MILLIS ? waiting.hit() : null;
  }

  public void forget(UUID thrower) {
    pending.values().removeIf((Pending waiting) -> waiting.thrower().equals(thrower));
  }
}
