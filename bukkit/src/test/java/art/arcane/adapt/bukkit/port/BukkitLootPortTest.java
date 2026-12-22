package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BrushableBlock;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.loot.LootContext;
import org.bukkit.loot.LootTable;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BukkitLootPortTest {
  private static final Id CHEST_TABLE = Id.minecraft("chests/simple_dungeon");
  private static final Id LOOTING = Id.minecraft("looting");

  private final BukkitLootPort port = new BukkitLootPort();
  private final World world = mock(World.class);

  @Test
  void aGeneratedChestReportsItsTableWithoutRollingIt() {
    BlockRef ref = mock(BlockRef.class);
    LootTable table = table(CHEST_TABLE);
    Chest chest = mock(Chest.class);
    when(chest.getLootTable()).thenReturn(table);
    Block block = block(chest);

    try (MockedStatic<BukkitRefs> refs = mockStatic(BukkitRefs.class);
         MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class)) {
      refs.when(() -> BukkitRefs.block(ref)).thenReturn(block);
      refs.when(() -> BukkitRefs.id(any(NamespacedKey.class))).thenReturn(CHEST_TABLE);
      provenance.when(() -> XpProvenance.wasPlaced(ref)).thenReturn(false);

      assertThat(port.available()).isTrue();
      assertThat(port.lootTable(ref)).isEqualTo(CHEST_TABLE);
    }
    verify(table, never()).populateLoot(any(Random.class), any(LootContext.class));
  }

  @Test
  void aPlacedChestReportsNoTable() {
    BlockRef ref = mock(BlockRef.class);
    LootTable table = table(CHEST_TABLE);
    Chest chest = mock(Chest.class);
    when(chest.getLootTable()).thenReturn(table);
    Block block = block(chest);

    try (MockedStatic<BukkitRefs> refs = mockStatic(BukkitRefs.class);
         MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class)) {
      refs.when(() -> BukkitRefs.block(ref)).thenReturn(block);
      provenance.when(() -> XpProvenance.wasPlaced(ref)).thenReturn(true);

      assertThat(port.lootTable(ref)).isNull();
    }
  }

  @Test
  void aMobRollHoldsLootingThreeForTheRollAndPutsTheHandBack() {
    LivingRef victimRef = mock(LivingRef.class);
    PlayerRef killerRef = mock(PlayerRef.class);
    Zombie zombie = mock(Zombie.class);
    when(zombie.getLocation()).thenReturn(new Location(world, 0, 64, 0));
    LootTable table = table(Id.minecraft("entities/zombie"));
    when(zombie.getLootTable()).thenReturn(table);
    Player killer = mock(Player.class);
    PlayerInventory inventory = mock(PlayerInventory.class);
    when(killer.getInventory()).thenReturn(inventory);
    ItemStack hand = mock(ItemStack.class);
    when(hand.getType()).thenReturn(Material.DIAMOND_SWORD);
    when(hand.getAmount()).thenReturn(1);
    ItemStack copy = mock(ItemStack.class);
    when(hand.clone()).thenReturn(copy);
    ItemStack enchanted = mock(ItemStack.class);
    ItemRef copyRef = mock(ItemRef.class);
    when(inventory.getItemInMainHand()).thenReturn(hand);
    ItemStack flesh = mock(ItemStack.class);
    when(flesh.getType()).thenReturn(Material.ROTTEN_FLESH);
    when(flesh.getAmount()).thenReturn(3);
    ItemRef fleshRef = mock(ItemRef.class);
    AtomicReference<ItemStack> heldDuringRoll = new AtomicReference<>();
    when(table.populateLoot(any(Random.class), any(LootContext.class))).thenAnswer(invocation -> {
      heldDuringRoll.set(enchanted);
      return List.of(flesh);
    });

    List<ItemRef> rolled;
    try (MockedStatic<BukkitRefs> refs = mockStatic(BukkitRefs.class)) {
      refs.when(() -> BukkitRefs.living(victimRef)).thenReturn(zombie);
      refs.when(() -> BukkitRefs.player(killerRef)).thenReturn(killer);
      refs.when(() -> BukkitRefs.item(copy)).thenReturn(copyRef);
      refs.when(() -> BukkitRefs.item(copyRef)).thenReturn(enchanted);
      refs.when(() -> BukkitRefs.item(flesh)).thenReturn(fleshRef);

      rolled = port.rollMob(victimRef, killerRef, 3);
    }

    assertThat(rolled).containsExactly(fleshRef);
    assertThat(heldDuringRoll.get()).isSameAs(enchanted);
    verify(copyRef).setEnchantment(LOOTING, 3);
    InOrder order = inOrder(inventory, table);
    order.verify(inventory).setItemInMainHand(enchanted);
    order.verify(table).populateLoot(any(Random.class), any(LootContext.class));
    order.verify(inventory).setItemInMainHand(hand);
  }

  @Test
  void aBrushRollUsesTheBlocksTableOnceAndClearsIt() {
    BlockRef ref = mock(BlockRef.class);
    LootTable table = table(Id.minecraft("archaeology/desert_pyramid"));
    BrushableBlock sand = mock(BrushableBlock.class);
    when(sand.getLootTable()).thenReturn(table);
    when(sand.getSeed()).thenReturn(42L);
    Block block = block(sand);
    when(block.getLocation()).thenReturn(new Location(world, 1, 60, 1));
    when(table.populateLoot(any(Random.class), any(LootContext.class))).thenReturn(List.of());

    try (MockedStatic<BukkitRefs> refs = mockStatic(BukkitRefs.class)) {
      refs.when(() -> BukkitRefs.block(ref)).thenReturn(block);

      assertThat(port.rollBrush(ref, null)).isEmpty();
    }
    verify(table).populateLoot(any(Random.class), any(LootContext.class));
    verify(sand).setLootTable(null);
    verify(sand).update(true, false);
  }

  private static Block block(org.bukkit.block.BlockState state) {
    Block block = mock(Block.class);
    when(block.getState(false)).thenReturn(state);
    when(block.getState()).thenReturn(state);
    return block;
  }

  private static LootTable table(Id id) {
    LootTable table = mock(LootTable.class);
    when(table.getKey()).thenReturn(new NamespacedKey(id.namespace(), id.path()));
    return table;
  }
}
