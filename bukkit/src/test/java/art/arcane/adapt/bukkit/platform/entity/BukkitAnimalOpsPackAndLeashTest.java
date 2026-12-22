package art.arcane.adapt.bukkit.platform.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import org.bukkit.Material;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Donkey;
import org.bukkit.entity.Horse;
import org.bukkit.entity.LeashHitch;
import org.bukkit.entity.Llama;
import org.bukkit.inventory.AbstractHorseInventory;
import org.bukkit.inventory.HorseInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.LlamaInventory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BukkitAnimalOpsPackAndLeashTest {
  private final BukkitAnimalOps animals = new BukkitAnimalOps();

  @Test
  void aChestedDonkeysPackIsItsFifteenChestSlotsAfterTheSaddleAndArmor() {
    Donkey donkey = mock(Donkey.class);
    AbstractHorseInventory inventory = mock(AbstractHorseInventory.class);
    when(donkey.isCarryingChest()).thenReturn(true);
    when(donkey.getInventory()).thenReturn(inventory);
    when(inventory.getSize()).thenReturn(17);
    ItemStack cobble = mock(ItemStack.class);
    when(cobble.getType()).thenReturn(Material.COBBLESTONE);
    when(cobble.getAmount()).thenReturn(12);
    when(inventory.getItem(2)).thenReturn(cobble);

    InventoryRef pack = animals.packInventory(ref(donkey));

    assertThat(pack).isNotNull();
    assertThat(pack.size()).isEqualTo(15);
    assertThat(pack.item(0).amount()).isEqualTo(12);
    pack.clear(14);
    verify(inventory).setItem(16, null);
  }

  @Test
  void aLlamasPackIsThreeSlotsPerStrength() {
    Llama llama = mock(Llama.class);
    LlamaInventory inventory = mock(LlamaInventory.class);
    when(llama.isCarryingChest()).thenReturn(true);
    when(llama.getStrength()).thenReturn(4);
    when(llama.getInventory()).thenReturn(inventory);
    when(inventory.getSize()).thenReturn(14);

    InventoryRef pack = animals.packInventory(ref(llama));

    assertThat(pack).isNotNull();
    assertThat(pack.size()).isEqualTo(12);
  }

  @Test
  void anUnchestedDonkeyAHorseAndACowHaveNoPack() {
    Donkey donkey = mock(Donkey.class);
    when(donkey.isCarryingChest()).thenReturn(false);
    when(donkey.getInventory()).thenReturn(mock(AbstractHorseInventory.class));
    Horse horse = mock(Horse.class);
    when(horse.getInventory()).thenReturn(mock(HorseInventory.class));

    assertThat(animals.packInventory(ref(donkey))).isNull();
    assertThat(animals.packInventory(ref(horse))).isNull();
    assertThat(animals.packInventory(ref(mock(Cow.class)))).isNull();
    assertThat(animals.packInventory(null)).isNull();
  }

  @Test
  void aLeashedAnimalReportsTheKnotHoldingIt() {
    Cow cow = mock(Cow.class);
    LeashHitch knot = mock(LeashHitch.class);
    when(cow.isLeashed()).thenReturn(true);
    when(cow.getLeashHolder()).thenReturn(knot);

    EntityRef holder = animals.leashHolder(ref(cow));

    assertThat(holder).isNotNull();
    assertThat(holder.unwrap()).isSameAs(knot);
  }

  @Test
  void anUnleashedAnimalHasNoHolder() {
    Cow cow = mock(Cow.class);
    when(cow.isLeashed()).thenReturn(false);
    when(cow.getLeashHolder()).thenThrow(new IllegalStateException("not leashed"));

    assertThat(animals.leashHolder(ref(cow))).isNull();
    assertThat(animals.leashHolder(null)).isNull();
  }

  private static EntityRef ref(Object handle) {
    EntityRef ref = mock(EntityRef.class);
    when(ref.unwrap()).thenReturn(handle);
    return ref;
  }
}
