package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Unarmed Power, Iron Fists and Glass Cannon: Glass Cannon ignores leather and chainmail armor and an elytra. */
public final class HeavyHands {
  public static final Id ID = Id.adapt("unarmed/heavy_hands");
  public static final List<Id> MEMBERS = List.of(UnarmedPower.ID, UnarmedIronFists.ID, UnarmedGlassCannon.ID);
  private static final List<EquipmentSlot> ARMOR_SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  private HeavyHands() {
  }

  /**
   * The armor value Glass Cannon reads for {@code p}: the full value, or with the Mastery only the share of it that worn
   * pieces other than leather and chainmail give. An elytra gives no armor points, so it never counts.
   */
  static double armor(UnarmedGlassCannon cannon, PlayerRef p) {
    double armor = cannon.getArmorValue(p);
    if (armor == 0D || !cannon.mastery(p, ID)) {
      return armor;
    }
    double worn = 0D;
    double counted = 0D;
    for (EquipmentSlot slot : ARMOR_SLOTS) {
      ItemRef item = p.inventory().armor(slot);
      if (item == null || item.isEmpty()) {
        continue;
      }
      double points = Armor.points(item, slot);
      worn += points;
      if (!light(item.type())) {
        counted += points;
      }
    }
    return worn <= 0D ? armor : armor * (counted / worn);
  }

  private static boolean light(Id type) {
    return type.path().startsWith("leather_") || type.path().startsWith("chainmail_");
  }
}
