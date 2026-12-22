package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.lang.reflect.Field;
import java.util.UUID;

/** Masterwork gear and private-state reads the Agility and Crafting ability tests share. */
final class CraftingGear {
  private static final DataKey<UUID> MAKER = DataKey.adapt("masterwork_maker", DataCodecs.UUID_STRING);
  private static final Id[] ARMOR = {Id.minecraft("iron_helmet"), Id.minecraft("iron_chestplate"),
      Id.minecraft("iron_leggings"), Id.minecraft("iron_boots")};

  private CraftingGear() {
  }

  /** Teaches Grand Artisan, which Masterwork needs to reforge. */
  static CraftingMasterwork masterwork(SignatureBench bench) {
    bench.upgrade("crafting", GrandArtisan.class, 1);
    bench.platform.items().durability("iron_helmet", 165);
    bench.platform.items().durability("iron_chestplate", 240);
    bench.platform.items().durability("iron_leggings", 225);
    bench.platform.items().durability("iron_boots", 195);
    bench.platform.items().durability("fishing_rod", 64);
    return (CraftingMasterwork) bench.registry.getAdaptation(CraftingMasterwork.ID);
  }

  /** A piece of {@code type} the bench player reforged into a Masterwork, so it carries their maker stamp and a Reserve. */
  static ItemRef forged(SignatureBench bench, CraftingMasterwork masterwork, Id type) {
    return masterwork.reforge(bench.player, FakeItem.tool(type, 240), CraftingMasterwork.ReforgeLock.NONE, () -> 0.99D);
  }

  /** Wears a reforged helmet, chestplate, leggings and boots, and returns them head to feet. */
  static ItemRef[] wearSet(SignatureBench bench, CraftingMasterwork masterwork, int pieces) {
    EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    ItemRef[] worn = new ItemRef[pieces];
    for (int i = 0; i < pieces; i++) {
      worn[i] = forged(bench, masterwork, ARMOR[i]);
      bench.player.inventory().setArmor(slots[i], worn[i]);
    }
    return worn;
  }

  /** Stamps someone else as the maker of {@code piece}. */
  static void madeBy(ItemRef piece, UUID maker) {
    piece.data().set(MAKER, maker);
  }

  /** The value of a private field, for state a test has no other way to read. */
  static Object field(Object owner, String name) {
    Class<?> type = owner.getClass();
    while (type != null) {
      try {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
      } catch (NoSuchFieldException missing) {
        type = type.getSuperclass();
      } catch (IllegalAccessException error) {
        throw new AssertionError(error);
      }
    }
    throw new AssertionError("No field " + name + " on " + owner.getClass().getSimpleName());
  }
}
