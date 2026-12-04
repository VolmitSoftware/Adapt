package art.arcane.adapt.content.adaptation.ranged.upgraded;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.platform.value.Id;

/** Hunter's Web's arrow: four arrows and a cobweb make four, and only these cage. */
public class SnareArrow extends MunitionArrow {
  public static final Id ID = Id.adapt("ranged/tool/snare_arrow");
  public static final CustomItem.Definition<CustomItem.Plain> ITEM = item(ID);

  public SnareArrow(HuntersWeb owner) {
    super(ITEM, owner, Id.minecraft("cobweb"), "adapt.tool.ranged.snare_arrow.name");
  }
}
