package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Durability repair for a held shield and worn armor, shared by the adaptations that temper gear on blocked hits. */
public final class BlockingTemper {
  private static final List<EquipmentSlot> ARMOR_SLOTS = List.of(EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD);

  /** How long after a natural blocked hit the shield wear it caused may be tempered. */
  public static final long NATURAL_HIT_WINDOW_MILLIS = 1_000L;

  private BlockingTemper() {
  }

  /**
   * Notes when a blocking player last took a hit from a natural foe: a living attacker, or a projectile's living
   * shooter, that is not a farmed mob. A dispenser's projectile or a farmed mob clears the note instead.
   */
  public static void noteBlockedHit(Map<UUID, Long> naturalHits, EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender)) {
      return;
    }
    EntityRef damager = e.damager();
    EntityRef attacker = damager instanceof ProjectileRef projectile && projectile.shooter() != null
        ? projectile.shooter() : damager;
    if (!e.isCancelled() && defender.isBlocking() && attacker instanceof LivingRef
        && !Mutations.farmed(defender, attacker)) {
      naturalHits.put(defender.uuid(), System.currentTimeMillis());
    } else {
      naturalHits.remove(defender.uuid());
    }
  }

  /** Spends the player's noted natural hit; true when there was one within {@link #NATURAL_HIT_WINDOW_MILLIS}. */
  public static boolean spendBlockedHit(Map<UUID, Long> naturalHits, PlayerRef p) {
    Long naturalHit = naturalHits.remove(p.uuid());
    return naturalHit != null && System.currentTimeMillis() - naturalHit < NATURAL_HIT_WINDOW_MILLIS;
  }

  /** Restores up to {@code amount} durability on the held shield, off hand first; returns what was restored. */
  public static int repairShield(Adaptation<?> owner, PlayerInventoryRef inventory, int amount) {
    ItemRef off = inventory.offHand();
    if (ItemKinds.isItem(off) && BlockingShields.isShield(off)) {
      int restored = restoreDurability(off, amount);
      if (restored > 0) {
        inventory.setOffHand(off);
        return restored;
      }
    }

    ItemRef main = inventory.mainHand();
    if (ItemKinds.isItem(main) && BlockingShields.isShield(main)) {
      int restored = restoreDurability(main, amount);
      if (restored > 0) {
        inventory.setMainHand(main);
        return restored;
      }
    }

    return 0;
  }

  /**
   * Restores up to {@code amount} durability on {@code shield} itself, wherever it is held; returns what was restored, 0
   * for an item that is not a shield. The caller puts the item back where it came from.
   */
  public static int repairShieldItem(Adaptation<?> owner, ItemRef shield, int amount) {
    if (!ItemKinds.isItem(shield) || !BlockingShields.isShield(shield) || amount <= 0) {
      return 0;
    }
    return restoreDurability(shield, amount);
  }

  /** Restores up to {@code amount} durability on the first damaged armor piece, boots first; returns what was restored. */
  public static int repairArmor(Adaptation<?> owner, PlayerInventoryRef inventory, int amount) {
    for (EquipmentSlot slot : ARMOR_SLOTS) {
      ItemRef piece = inventory.armor(slot);
      if (!ItemKinds.isItem(piece)) {
        continue;
      }

      int restored = restoreDurability(piece, amount);
      if (restored > 0) {
        inventory.setArmor(slot, piece);
        return restored;
      }
    }

    return 0;
  }

  /**
   * Restores up to {@code amount} durability on the armor piece with the largest share of its durability worn away;
   * returns what was restored.
   */
  public static int repairMostWornArmor(PlayerInventoryRef inventory, int amount) {
    EquipmentSlot worst = null;
    double worstWear = 0D;
    for (EquipmentSlot slot : ARMOR_SLOTS) {
      ItemRef piece = inventory.armor(slot);
      if (!ItemKinds.isItem(piece) || piece.damage() <= 0) {
        continue;
      }
      double wear = (double) piece.damage() / Math.max(1, piece.maxDamage());
      if (wear > worstWear) {
        worstWear = wear;
        worst = slot;
      }
    }
    if (worst == null) {
      return 0;
    }

    ItemRef piece = inventory.armor(worst);
    int restored = restoreDurability(piece, amount);
    if (restored > 0) {
      inventory.setArmor(worst, piece);
    }
    return restored;
  }

  private static int restoreDurability(ItemRef item, int amount) {
    int damage = item.damage();
    if (damage <= 0) {
      return 0;
    }

    int restored = Math.min(damage, amount);
    item.setDamage(damage - restored);
    return restored;
  }
}
