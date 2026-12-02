package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosDebt;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/** What the Hourglass Guard and Borrowed Time abilities share: spotting a save, and reading or easing the debt. */
final class GuardKit {
  private static final double EPSILON = 1.0E-6D;

  private GuardKit() {
  }

  static @Nullable ChronosBorrowedTime borrowedTime() {
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    return borrowed == null || !borrowed.isEnabled() ? null : borrowed;
  }

  /** Every debt ledger that holds damage over players: Borrowed Time's and Second Chance's. */
  private static List<ChronosDebt> ledgers() {
    List<ChronosDebt> ledgers = new ArrayList<>(2);
    ChronosBorrowedTime borrowed = borrowedTime();
    if (borrowed != null) {
      ledgers.add(borrowed.debt);
    }
    SecondChance chance = PairAbility.owned(SecondChance.ID, SecondChance.class);
    if (chance != null && chance.isEnabled()) {
      ledgers.add(chance.debt);
    }
    return ledgers;
  }

  /** The living entity behind a hit: the damager, or the shooter of a projectile. */
  static @Nullable LivingRef attacker(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent hit)) {
      return null;
    }
    EntityRef source = hit.damager();
    if (source instanceof ProjectileRef projectile && projectile.shooter() != null) {
      source = projectile.shooter();
    }
    return source instanceof LivingRef living && !source.uuid().equals(e.entity().uuid()) ? living : null;
  }

  /** Damage Borrowed Time and Second Chance still hold over the player. */
  static double owed(PlayerRef player) {
    double owed = 0D;
    for (ChronosDebt ledger : ledgers()) {
      owed += ledger.owed(player.uuid());
    }
    return owed;
  }

  /** True while a debt payback pulse is being dealt on this thread. */
  static boolean paying() {
    for (ChronosDebt ledger : ledgers()) {
      if (ledger.isPaying()) {
        return true;
      }
    }
    return false;
  }

  /** Takes up to {@code amount} off what the player owes, oldest hits first; returns what was taken. */
  static double forgive(PlayerRef player, double amount) {
    double left = amount;
    for (ChronosDebt ledger : ledgers()) {
      if (left <= EPSILON) {
        break;
      }
      left -= forgive(ledger, player, left);
    }
    if (left < amount) {
      showDebt(player);
    }
    return amount - left;
  }

  /** Redraws Borrowed Time's HUD hourglass after the debt changed outside its own pulses. */
  static void showDebt(PlayerRef player) {
    ChronosBorrowedTime borrowed = borrowedTime();
    if (borrowed != null) {
      borrowed.showDebt(player);
    }
  }

  private static double forgive(ChronosDebt ledger, PlayerRef player, double amount) {
    Deque<ChronosDebt.DeferredDamage> queue = ledger.deferred.get(player.uuid());
    if (queue == null || amount <= 0D) {
      return 0D;
    }
    double left = amount;
    List<ChronosDebt.DeferredDamage> kept = new ArrayList<>();
    for (ChronosDebt.DeferredDamage chunk : queue) {
      int pulses = chunk.pulsesRemaining();
      double total = chunk.perPulse() * pulses;
      double taken = Math.min(left, total);
      left -= taken;
      double rest = total - taken;
      if (rest > EPSILON && pulses > 0) {
        kept.add(new ChronosDebt.DeferredDamage(rest / pulses, pulses));
      }
    }
    if (kept.isEmpty()) {
      ledger.cancel(player);
    } else {
      queue.clear();
      queue.addAll(kept);
    }
    return amount - left;
  }

  /** Adds {@code amount} to the player's debt, paid over {@code pulses} of Borrowed Time's pulses. */
  static void owe(PlayerRef player, double amount, int pulses) {
    ChronosBorrowedTime borrowed = borrowedTime();
    if (borrowed == null || amount <= EPSILON) {
      return;
    }
    int spread = Math.max(1, pulses);
    borrowed.debt.deferred.computeIfAbsent(player.uuid(), (UUID unused) -> new ConcurrentLinkedDeque<>())
        .add(new ChronosDebt.DeferredDamage(amount / spread, spread));
    borrowed.showDebt(player);
  }

  /**
   * Spots the moment an hourglass save, Hourglass Guard's or Second Chance's, keeps a player alive: {@link #before}
   * runs at LOWEST and {@link #saved} at MONITOR with cancelled events. A hit counts as a save when the shared death
   * save was ready before it and is spent after it, and the hit was cancelled.
   */
  static final class SaveWatch {
    private final Set<UUID> readyBefore = ConcurrentHashMap.newKeySet();

    void before(EntityDamageEvent e) {
      if (!(e.entity() instanceof PlayerRef player)) {
        return;
      }
      if (ChronosHourglassGuard.DEATH_SAVE.isReady(player, System.currentTimeMillis())) {
        readyBefore.add(player.uuid());
      } else {
        readyBefore.remove(player.uuid());
      }
    }

    boolean saved(EntityDamageEvent e) {
      return e.entity() instanceof PlayerRef player && readyBefore.remove(player.uuid()) && e.isCancelled()
          && !ChronosHourglassGuard.DEATH_SAVE.isReady(player, System.currentTimeMillis());
    }
  }
}
