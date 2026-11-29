package art.arcane.adapt.util.common.misc;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * On Bukkit a look is the item meta's custom model data number (an integer before 1.21.4, float 0 after, which the
 * server maps), never an item model, so a client with neither the mod nor the pack draws the plain material.
 */
class ItemLookStampTest extends AdaptTestBase {
  @Test
  void aLookStampsItsNumberAndNoItemModel() {
    ItemStack stack = mock(ItemStack.class);
    ItemMeta meta = mock(ItemMeta.class);
    when(stack.getType()).thenReturn(Material.STICK);
    when(stack.getItemMeta()).thenReturn(meta);
    ItemLooks.apply(BukkitRefs.item(stack), "chalk-arc-bow");
    verify(meta).setCustomModelData(ItemLooks.number("chalk-arc-bow"));
    verify(meta, never()).setItemModel(any(NamespacedKey.class));
    verify(stack).setItemMeta(meta);
  }

  @Test
  void anUnknownLookLeavesTheStackAlone() {
    ItemStack stack = mock(ItemStack.class);
    ItemMeta meta = mock(ItemMeta.class);
    when(stack.getItemMeta()).thenReturn(meta);
    ItemLooks.apply(BukkitRefs.item(stack), "no-such-look");
    verify(meta, never()).setCustomModelData(anyInt());
  }
}
