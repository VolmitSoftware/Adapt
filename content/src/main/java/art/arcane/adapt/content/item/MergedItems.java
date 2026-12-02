package art.arcane.adapt.content.item;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.VanillaUse;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.item.multiItems.MultiArmor;
import art.arcane.adapt.content.item.multiItems.OmniTool;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Omni tools and multi-armor as the item guard sees them. The shown item keeps every vanilla use, workstations included
 * where it is the carried input, but no vanilla recipe, consumed workstation input or furnace may take it, since the
 * merged items live only in its data and would be lost.
 */
public final class MergedItems {
  private static final OmniTool OMNI = new OmniTool();
  private static final MultiArmor ARMOR = new MultiArmor();

  public static final CustomItem.Definition<CustomItem.Plain> OMNI_TOOL =
      CustomItem.builder(AdaptIds.Items.OMNI_TOOL, Id.minecraft("netherite_pickaxe"))
          .recognisedBy((ItemRef item) -> OMNI.isMultiItem(item))
          .allow(VanillaUse.PLACE, VanillaUse.USE, VanillaUse.CONSUME, VanillaUse.DISPENSE, VanillaUse.WORKSTATION,
              VanillaUse.INSERT, VanillaUse.ENTITY, VanillaUse.TRADE)
          .build();
  public static final CustomItem.Definition<CustomItem.Plain> MULTI_ARMOR =
      CustomItem.builder(Id.adapt("merged_armor"), Id.minecraft("netherite_chestplate"))
          .recognisedBy((ItemRef item) -> ARMOR.isMultiItem(item))
          .allow(VanillaUse.PLACE, VanillaUse.USE, VanillaUse.CONSUME, VanillaUse.DISPENSE, VanillaUse.WORKSTATION,
              VanillaUse.INSERT, VanillaUse.ENTITY, VanillaUse.TRADE)
          .build();

  private MergedItems() {
  }
}
