package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;

/** Sets the registered Ore Chisel's break chance, which every chisel variant shares. */
public final class ChiselOdds {
  private ChiselOdds() {
  }

  public static void breakChance(double chance) {
    PickaxeChisel chisel = AdaptApi.content().adaptation(PickaxeChisel.ID).filter(PickaxeChisel.class::isInstance)
        .map(PickaxeChisel.class::cast).orElseThrow();
    chisel.getConfig().breakChance = chance;
  }
}
