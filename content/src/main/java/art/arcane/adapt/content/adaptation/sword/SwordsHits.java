package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

/** Which weapons the sword adaptations take as swords: a sword, or a weapon an ability lets strike as one. */
public final class SwordsHits {
  private static final List<BiPredicate<PlayerRef, ItemRef>> WEAPONS = new CopyOnWriteArrayList<>();

  private SwordsHits() {
  }

  /** While {@code counts} holds for a player and the weapon in their hand, that weapon's hits count as sword hits. */
  public static Subscription acceptWeapon(BiPredicate<PlayerRef, ItemRef> counts) {
    WEAPONS.add(counts);
    return () -> WEAPONS.remove(counts);
  }

  public static boolean countAsSword(PlayerRef player, @Nullable ItemRef weapon) {
    if (weapon == null || weapon.isEmpty()) {
      return false;
    }
    if (ItemKinds.isSword(weapon)) {
      return true;
    }
    for (BiPredicate<PlayerRef, ItemRef> counts : WEAPONS) {
      if (counts.test(player, weapon)) {
        return true;
      }
    }
    return false;
  }

  /** The melee hit {@code owner} may act on when the attacker's main hand counts as a sword, else null. */
  public static @Nullable Adaptation.MeleeContext melee(Adaptation<?> owner, EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = owner.resolveMeleeContext(e);
    return combat != null && countAsSword(combat.attacker(), combat.weapon()) ? combat : null;
  }
}
