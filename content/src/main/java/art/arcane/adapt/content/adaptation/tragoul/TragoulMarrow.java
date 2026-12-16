package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;
import java.util.function.DoubleConsumer;

/** Spends a bone from the player's inventory, honouring their bone reserve, to absorb part of a hit. */
public final class TragoulMarrow {
  private static final Id BONE = Id.minecraft("bone");
  static final int MAX_PLATES = 4;

  private final Adaptation<?> owner;
  private final Cooldowns clickFx;

  public TragoulMarrow(Adaptation<?> owner, Cooldowns clickFx) {
    this.owner = owner;
    this.clickFx = clickFx;
  }

  /** Take only plain storage bones. A short payment goes back without granting the summon. */
  public static boolean takeBones(PlayerRef player, ItemRef unit, int amount) {
    int taken = player.inventory().removeSimilar(unit, amount);
    if (taken == amount) {
      return true;
    }
    if (taken > 0) {
      giveBones(player, unit, taken);
    }
    return false;
  }

  public static void giveBones(PlayerRef player, ItemRef unit, int amount) {
    for (ItemRef left : player.inventory().addItem(unit.copyWithAmount(amount))) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  /**
   * Absorbs {@code fraction} of the hit when a bone could be spent, passing the absorbed damage to {@code onAbsorbed}.
   * Returns false when no bone was spent.
   */
  public boolean absorb(PlayerRef p, EntityDamageEvent e, double fraction, DoubleConsumer onAbsorbed) {
    UUID id = p.uuid();
    ItemRef bone = AdaptApi.platform().host().items().create(BONE);
    if (!p.inventory().containsAtLeast(bone, owner.preference(p, TragoulPreferences.BONES).required(1))) {
      if (clickFx.isReady(id, 1500L)) {
        clickFx.mark(id);
        TragoulMarrowArmor.noBoneFx(owner, p);
      }
      return false;
    }

    if (!owner.payItemCost(p, "absorb", bone, 1, () -> p.inventory().removeSimilar(bone, 1) == 1)) {
      return false;
    }
    double absorbed = e.damage() * fraction;
    e.setDamage(Math.max(0, e.damage() - absorbed));
    TragoulMarrowArmor.shieldFx(owner, p);
    showPlates(p);
    onAbsorbed.accept(absorbed);
    return true;
  }

  /** Whether the marrow plates are drawn here at all. */
  static boolean platesShown() {
    return LayerPort.current().available();
  }

  static boolean isBone(ItemRef item) {
    return item != null && BONE.equals(item.type());
  }

  /** One plate on the player's torso per bone they can still spend, up to {@link #MAX_PLATES}. */
  public void showPlates(PlayerRef p) {
    if (!platesShown()) {
      return;
    }
    int plates = spendable(p);
    if (plates <= 0) {
      TragoulCues.hideLayer(p, TragOulDeclarations.LAYER_MARROW);
      return;
    }
    TragoulCues.layer(p, LayerSpec.of(TragOulDeclarations.LAYER_MARROW).value(plates));
  }

  private int spendable(PlayerRef p) {
    ItemRef bone = AdaptApi.platform().host().items().create(BONE);
    TragoulPreferences.Reserve reserve = owner.preference(p, TragoulPreferences.BONES);
    for (int plates = MAX_PLATES; plates > 0; plates--) {
      if (p.inventory().containsAtLeast(bone, reserve.required(plates))) {
        return plates;
      }
    }
    return 0;
  }
}
