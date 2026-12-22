package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;

/** Tells the hit of a real axe swing from the damage abilities deal around it. */
public final class AxeSwings {
  private AxeSwings() {
  }

  /**
   * True for the melee hit a player swung with an axe in hand. Cleave and Sundering Cleave arc strikes, thrown axes and
   * linked hits all land through {@link AbilityDamage}, so they read false.
   */
  public static boolean primary(EntityDamageByEntityEvent e) {
    return e.damager() instanceof PlayerRef player && e.cause() == DamageCause.ENTITY_ATTACK && !AbilityDamage.dealing()
        && ItemKinds.isAxe(player.inventory().mainHand());
  }
}
