package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What Rune Shield, Spellguard and Sigil Circle agree on: which shield a player holds, whether a source stands in the
 * shield's front arc, and how much of one hit the abilities have already cut, so their cuts share one cap.
 */
final class ShieldFlank {
  private static final double DEGENERATE = 1.0E-6D;
  private static final double MOVING = 1.0E-4D;
  private static final Map<UUID, Cut> LAST = new ConcurrentHashMap<>();

  private ShieldFlank() {
  }

  /** The shield in the off hand, else the one in the main hand, else null. */
  static @Nullable ItemRef shield(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    if (BlockingShields.isShield(off)) {
      return off;
    }
    ItemRef main = player.inventory().mainHand();
    return BlockingShields.isShield(main) ? main : null;
  }

  /** Whether the shield carries any enchantment. */
  static boolean enchanted(@Nullable ItemRef shield) {
    return shield != null && !shield.enchantments().isEmpty();
  }

  /** The sum of every enchantment level on the shield. */
  static int enchantLevels(ItemRef shield) {
    return shield.enchantments().values().stream().mapToInt((Integer level) -> Math.max(0, level)).sum();
  }

  /**
   * Whether {@code source} lies within {@code minAlignment} of straight ahead of the defender on the level, 0 being the
   * half plane vanilla's shield covers. A projectile counts from the way it came, anything else from where it stands.
   */
  static boolean covered(PlayerRef defender, EntityRef source, double minAlignment) {
    Vec3 look = defender.eyeLocation().direction().withY(0D);
    Vec3 toSource = source instanceof ProjectileRef && source.velocity().withY(0D).lengthSquared() > MOVING
        ? source.velocity().withY(0D).multiply(-1D)
        : source.location().position().subtract(defender.location().position()).withY(0D);
    if (look.lengthSquared() < DEGENERATE || toSource.lengthSquared() < DEGENERATE) {
      return true;
    }
    return look.normalize().dot(toSource.normalize()) >= minAlignment;
  }

  /**
   * Cuts {@code hit} by a further {@code extra} share, holding every cut already made on this hit to the lowest {@code cap}
   * any ability gave it. Returns the share now cut.
   */
  static double cut(EntityDamageByEntityEvent hit, PlayerRef defender, double extra, double cap) {
    Cut before = LAST.get(defender.uuid());
    if (before == null || before.hit() != hit.dispatchId()) {
      before = new Cut(hit.dispatchId(), 0D, 1D);
    }
    double holding = Math.min(before.cap(), cap);
    double total = Math.max(0D, Math.min(holding, before.total() + extra));
    if (before.total() < 1D) {
      hit.setDamage(hit.damage() * (1D - total) / (1D - before.total()));
    }
    LAST.put(defender.uuid(), new Cut(hit.dispatchId(), total, holding));
    return total;
  }

  static void forget(UUID player) {
    LAST.remove(player);
  }

  static void clear() {
    LAST.clear();
  }

  private record Cut(long hit, double total, double cap) {
  }
}
