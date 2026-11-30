package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;

/** Adding to a player's Combo Chain stacks, on Unbroken Combo when they hold it, else on Combo Chain itself. */
final class Combos {
  private Combos() {
  }

  /** Builds one stack, at most {@code cap}; false when the player has neither. */
  static boolean build(PlayerRef player, int cap) {
    long now = System.currentTimeMillis();
    UnbrokenCombo unbroken = PairAbility.owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    int unbrokenLevel = unbroken == null ? 0 : unbroken.getActiveLevel(player);
    if (unbrokenLevel > 0) {
      long window = unbroken.getComboWindowMillis(unbrokenLevel);
      int most = Math.min(cap, unbroken.getMaxStacks(unbrokenLevel));
      if (unbroken.combo.stacks(player, window, now) < most) {
        unbroken.combo.build(player, most, window, now);
      }
      return true;
    }
    UnarmedComboChain chain = PairAbility.owned(UnarmedComboChain.ID, UnarmedComboChain.class);
    int chainLevel = chain == null ? 0 : chain.getActiveLevel(player);
    if (chainLevel <= 0) {
      return false;
    }
    long window = chain.getComboWindowMillis(chainLevel);
    int most = Math.min(cap, chain.getMaxStacks(chainLevel));
    if (chain.combo.stacks(player, window, now) < most) {
      chain.combo.build(player, most, window, now);
    }
    return true;
  }
}
