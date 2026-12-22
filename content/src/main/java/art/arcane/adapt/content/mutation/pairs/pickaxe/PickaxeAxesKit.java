package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

/** What the Pickaxes and Axes abilities share. */
final class PickaxeAxesKit {
  private PickaxeAxesKit() {
  }

  /** Sunder layers through Sundering Cleave when the player holds it, else through Sunder itself. */
  static void shred(PlayerRef player, LivingRef target, int stacks) {
    if (stacks <= 0 || AxesKit.addSunder(player, target, stacks) > 0) {
      return;
    }
    for (int stack = 0; stack < stacks; stack++) {
      AxeSunder.stack(player, target);
    }
  }
}
