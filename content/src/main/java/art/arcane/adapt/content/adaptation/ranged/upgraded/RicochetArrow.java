package art.arcane.adapt.content.adaptation.ranged.upgraded;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.platform.value.Id;

/** Trueflight's arrow: four arrows and a slime ball make four, and only these bounce. */
public class RicochetArrow extends MunitionArrow {
  public static final Id ID = Id.adapt("ranged/tool/ricochet_arrow");
  public static final CustomItem.Definition<CustomItem.Plain> ITEM = item(ID);

  public RicochetArrow(Trueflight owner) {
    super(ITEM, owner, Id.minecraft("slime_ball"), "adapt.tool.ranged.ricochet_arrow.name");
  }
}
