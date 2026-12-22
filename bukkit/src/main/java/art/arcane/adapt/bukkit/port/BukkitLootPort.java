package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.util.common.compat.PaperCompat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrushableBlock;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootContext;
import org.bukkit.loot.LootTable;
import org.bukkit.loot.Lootable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/** Loot tables through Bukkit's {@link Lootable}; on Spigot the block state is a snapshot written back with update. */
public final class BukkitLootPort implements LootPort {
  private static final Id LOOTING = Id.minecraft("looting");

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public Id lootTable(BlockRef container) {
    if (container == null || XpProvenance.wasPlaced(container)) {
      return null;
    }
    Block block = BukkitRefs.block(container);
    BlockState state = block == null ? null : PaperCompat.liveState(block);
    if (!(state instanceof Lootable lootable)) {
      return null;
    }
    LootTable table = lootable.getLootTable();
    return table == null ? null : BukkitRefs.id(table.getKey());
  }

  @Override
  public List<ItemRef> roll(Id lootTable, Loc at, PlayerRef looter, int luck) {
    LootTable table = lootTable == null ? null : table(lootTable);
    Location location = at == null ? null : BukkitRefs.location(at);
    if (table == null || location == null) {
      return List.of();
    }
    LootContext.Builder context = new LootContext.Builder(location).luck(luck);
    Player player = looter == null ? null : BukkitRefs.player(looter);
    if (player != null) {
      context.lootedEntity(player).killer(player);
    }
    return rolled(table.populateLoot(random(), context.build()));
  }

  @Override
  public List<ItemRef> rollBrush(BlockRef suspicious, PlayerRef player) {
    Block block = suspicious == null ? null : BukkitRefs.block(suspicious);
    BlockState state = block == null ? null : PaperCompat.liveState(block);
    if (!(state instanceof BrushableBlock brushable)) {
      return List.of();
    }
    LootTable table = brushable.getLootTable();
    if (table == null) {
      return List.of();
    }
    LootContext.Builder context = new LootContext.Builder(block.getLocation().add(0.5D, 0.5D, 0.5D));
    Player looter = player == null ? null : BukkitRefs.player(player);
    if (looter != null) {
      context.lootedEntity(looter).killer(looter);
    }
    List<ItemRef> items = rolled(table.populateLoot(new Random(brushable.getSeed()), context.build()));
    brushable.setLootTable(null);
    brushable.update(true, false);
    return items;
  }

  @Override
  public List<ItemRef> rollMob(LivingRef victim, PlayerRef killer, int looting) {
    LivingEntity entity = victim == null ? null : BukkitRefs.living(victim);
    if (!(entity instanceof Lootable lootable) || lootable.getLootTable() == null) {
      return List.of();
    }
    LootContext.Builder context = new LootContext.Builder(entity.getLocation()).lootedEntity(entity);
    Player player = killer == null ? null : BukkitRefs.player(killer);
    if (player == null) {
      return rolled(lootable.getLootTable().populateLoot(random(), context.build()));
    }
    context.killer(player);
    // Looting reads the killer's main hand, so the roll holds a copy enchanted to the asked level for its length.
    ItemStack hand = player.getInventory().getItemInMainHand();
    player.getInventory().setItemInMainHand(withLooting(hand, looting));
    try {
      return rolled(lootable.getLootTable().populateLoot(random(), context.build()));
    } finally {
      player.getInventory().setItemInMainHand(hand);
    }
  }

  private static ItemStack withLooting(ItemStack hand, int looting) {
    ItemRef copy = BukkitRefs.item(hand == null || empty(hand) ? new ItemStack(Material.STICK) : hand.clone());
    if (looting > 0) {
      copy.setEnchantment(LOOTING, looting);
    } else {
      copy.removeEnchantment(LOOTING);
    }
    return BukkitRefs.item(copy);
  }

  private static LootTable table(Id id) {
    NamespacedKey key = BukkitRefs.key(id);
    return key == null ? null : Bukkit.getLootTable(key);
  }

  private static List<ItemRef> rolled(Collection<ItemStack> stacks) {
    List<ItemRef> items = new ArrayList<>(stacks.size());
    for (ItemStack stack : stacks) {
      if (stack != null && !empty(stack)) {
        items.add(BukkitRefs.item(stack));
      }
    }
    return items;
  }

  /** Compares with AIR rather than asking the registry, so an empty hand reads as empty on every version. */
  private static boolean empty(ItemStack stack) {
    return stack.getType() == Material.AIR || stack.getAmount() <= 0;
  }

  private static Random random() {
    return new Random(ThreadLocalRandom.current().nextLong());
  }
}
