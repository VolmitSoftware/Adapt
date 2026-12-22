package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/** Field Notes' per-species kill book and the damage bonus it banks. */
public final class SpeciesNotes {
  private static final List<BiConsumer<PlayerRef, Id>> FIRST_KILLS = new CopyOnWriteArrayList<>();

  private SpeciesNotes() {
  }

  /** Called with the killer and species each time a kill opens a new page of the book (record returned true). */
  public static Subscription onFirstKill(BiConsumer<PlayerRef, Id> listener) {
    FIRST_KILLS.add(listener);
    return () -> FIRST_KILLS.remove(listener);
  }

  /** Tells the first-kill listeners; called by the adaptations that keep the book. */
  public static void firstKill(PlayerRef killer, Id species) {
    for (BiConsumer<PlayerRef, Id> listener : FIRST_KILLS) {
      listener.accept(killer, species);
    }
  }

  /** Counts one natural kill of the species; kept with the player's stats. */
  public static void countKill(PlayerProfile data, Id species) {
    data.addStat(killsKey(species), 1);
  }

  /** Natural kills of the species counted so far. */
  public static int kills(PlayerProfile data, Id species) {
    return (int) data.stat(killsKey(species));
  }

  /**
   * The player credited with a kill Field Notes counts, or null for player victims, golem and pet kills and kills with
   * no player.
   */
  public static PlayerRef notedKiller(LivingRef victim) {
    PlayerRef killer = victim.killer();
    if (killer == null || victim instanceof PlayerRef || GolemKillCredit.isGolemKill(victim) || petKill(victim)) {
      return null;
    }
    return killer;
  }

  /** Whether a tamed pet dealt the killing blow; the platform credits those kills to the pet's owner. */
  public static boolean petKill(LivingRef victim) {
    LastDamage last = victim.lastDamage();
    EntityRef damager = last == null ? null : last.damager();
    if (damager instanceof ProjectileRef projectile) {
      damager = projectile.shooter();
    }
    return damager != null && !(damager instanceof PlayerRef) && damager.tameOwner() != null;
  }

  public static PlayerRef attacker(EntityRef damager) {
    if (damager instanceof PlayerRef direct) {
      return direct;
    }
    if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter) {
      return shooter;
    }
    return null;
  }

  /** Banks {@code increment} more bonus against the species, up to {@code cap}; true on the first kill of the species. */
  public static boolean record(PlayerProfile data, Id species, double increment, double cap) {
    String key = bonusKey(species);
    double current = data.stat(key);
    double target = DiscoveryFieldNotes.bankTarget(current, increment, cap);
    if (target > current) {
      data.addStat(key, target - current);
    }
    return current <= 0;
  }

  public static double bankedBonus(PlayerProfile data, Id species, double cap) {
    return Math.min(cap, data.stat(bonusKey(species)));
  }

  private static String killsKey(Id species) {
    return "discovery.field-notes.kills." + DiscoveryNames.enumName(species);
  }

  private static String bonusKey(Id species) {
    return "discovery.field-notes.bonus." + DiscoveryNames.enumName(species);
  }
}
