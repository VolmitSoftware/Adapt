package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClods;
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

/**
 * Clod Hurler's thrown blocks seen from outside: a flung snowball shot by a player who has Clod Hurler, carrying the
 * look of a shovel block, landing on a hostile mob.
 */
final class Clods {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final long DAMAGE_WINDOW_MILLIS = 2000L;

  private Clods() {
  }

  /** One clod landing on a mob: who threw it, what it hit, the block it was made of and where it struck. */
  record Hit(PlayerRef owner, LivingRef target, Id block, Loc impact, @Nullable ExcavationClods.Flight flight) {
  }

  /** The clod hit {@code e} reports, or null when it is not a Clod Hurler clod landing on a hostile. */
  static @Nullable Hit of(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    if (!SNOWBALL.equals(ball.type()) || !ball.data().has(AxeThrow.FLUNG_KEY)
        || !(ball.shooter() instanceof PlayerRef owner) || !(e.hitEntity() instanceof LivingRef target)
        || !Digging.hostile(target)
        || Digging.level(ExcavationClodHurler.ID, ExcavationClodHurler.class, owner) <= 0) {
      return null;
    }
    ItemRef look = ball.item();
    Id block = look == null || look.isEmpty() ? Id.minecraft("dirt") : look.type();
    if (!ExcavationBlocks.isShovelable(block)) {
      return null;
    }
    return new Hit(owner, target, block, ball.location(), null);
  }

  /** Routes clods thrown as registered blocks to {@code owner}'s handler as hits {@link #of(ProjectileHitEvent)} would give. */
  static void route(Object owner, Consumer<Hit> handler) {
    ExcavationClods.route(owner.getClass().getName(), (ExcavationClods.Strike strike) -> {
      Hit hit = of(strike);
      if (hit != null) {
        handler.accept(hit);
      }
    });
  }

  static @Nullable Hit of(ExcavationClods.Strike strike) {
    if (!Digging.hostile(strike.target()) || !ExcavationBlocks.isShovelable(strike.block())) {
      return null;
    }
    return new Hit(strike.owner(), strike.target(), strike.block(), strike.impact(), strike.flight());
  }

  /**
   * Clod hits waiting for the damage Clod Hurler deals a moment later, so an ability can change that damage. Clod
   * Hurler deals it as ability damage in the thrower's name.
   */
  static final class Pending {
    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();

    private record Entry(UUID target, long at, double value) {
    }

    /** Remembers {@code hit} with a value the damage handler reads back, such as a bonus. */
    void mark(Hit hit, double value) {
      entries.put(hit.owner().uuid(), new Entry(hit.target().uuid(), System.currentTimeMillis(), value));
    }

    /** The value marked for the clod damage {@code e} reports, once, or NaN when it is not that damage. */
    double take(EntityDamageByEntityEvent e) {
      EntityRef damager = e.damager();
      if (!(damager instanceof PlayerRef owner) || !AbilityDamage.dealing()) {
        return Double.NaN;
      }
      Entry entry = entries.get(owner.uuid());
      if (entry == null || !entry.target().equals(e.entity().uuid())) {
        return Double.NaN;
      }
      entries.remove(owner.uuid());
      return System.currentTimeMillis() - entry.at() <= DAMAGE_WINDOW_MILLIS ? entry.value() : Double.NaN;
    }

    void forget(UUID owner) {
      entries.remove(owner);
    }
  }
}
