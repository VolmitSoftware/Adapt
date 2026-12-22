/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.golem.node.NodeRules;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Crafting masterwork, Workshop: a recipe book click at a crafting table moves the ingredients the inventory lacks out
 * of the carried Backpacks, the ender chest and the storage containers nearby into the inventory, just before vanilla
 * fills the grid from it. Vanilla then places and crafts as usual, so every craft consumes exactly what its recipe
 * needs; the perk only ever moves stacks that fit.
 */
public final class Workshop {
  private static final int GRID_SLOTS = 9;
  private static final int DEFAULT_STACK = 64;

  private Workshop() {
  }

  /**
   * Moves what the clicked recipe needs into the player's inventory; one craft more than the grid holds, or a full
   * stack of crafts with {@code makeAll}. Returns each move made, nothing when the inventory already has enough.
   */
  public static List<Move> supply(PlayerRef player, RecipeView recipe, boolean makeAll, double range,
                                  @Nullable Adaptation<?> guard) {
    return draw(player, recipe, makeAll, () -> {
      List<Source> sources = new ArrayList<>();
      for (InventoryRef store : CraftingRecipeSources.inventories(player)) {
        sources.add(new Source(store, null));
      }
      sources.add(new Source(player.enderChest(), null));
      sources.addAll(containers(player, range, guard));
      return sources;
    });
  }

  /**
   * {@link #supply} drawing on the given container blocks in place of the containers in range; each is checked with
   * {@link #mayOpen} as it is read, one another player has open is skipped, and a double chest counts once.
   */
  public static List<Move> pullFrom(PlayerRef player, RecipeView recipe, boolean makeAll, List<BlockRef> containers) {
    return draw(player, recipe, makeAll, () -> {
      List<Source> sources = new ArrayList<>();
      sources.add(new Source(player.enderChest(), null));
      Set<String> seen = new HashSet<>();
      Set<String> viewed = viewedByOthers(player);
      for (BlockRef block : containers) {
        List<BlockRef> halves = block.containerHalves();
        if (halves.isEmpty() || !seen.add(key(halves.getFirst())) || anyViewed(halves, viewed)
            || !mayOpen(player, halves, null)) {
          continue;
        }
        InventoryRef inventory = block.container();
        if (inventory != null) {
          sources.add(new Source(inventory, block.center()));
        }
      }
      return sources;
    });
  }

  private static List<Move> draw(PlayerRef player, RecipeView recipe, boolean makeAll, Supplier<List<Source>> found) {
    List<RecipeChoice> choices = CraftingIngredients.perCraftChoices(recipe);
    if (choices.isEmpty()) {
      return List.of();
    }
    PlayerInventoryRef inventory = player.inventory();
    ItemRef[] loose = CraftingBulkArtisan.storageContents(inventory);
    ItemRef[] grid = grid(player);
    ItemRef[] own = concat(loose, grid);
    List<CraftingBulkArtisan.PackDraw> draws = CraftingBulkArtisan.packDraws(inventory);
    ItemRef[] packed = CraftingBulkArtisan.withPacks(loose, draws);
    if (enough(choices, own, target(choices, concat(packed, grid), grid, makeAll))) {
      return List.of();
    }
    List<Source> sources = found.get();

    int sourceStart = packed.length + GRID_SLOTS;
    List<SourceSlot> slots = new ArrayList<>();
    for (Source source : sources) {
      for (int slot = 0; slot < source.inventory().size(); slot++) {
        ItemRef item = source.inventory().item(slot);
        if (item != null && !item.isEmpty() && !item.type().isAir()) {
          slots.add(new SourceSlot(source, slot, item.copy()));
        }
      }
    }
    ItemRef[] storage = new ItemRef[sourceStart + slots.size()];
    System.arraycopy(packed, 0, storage, 0, packed.length);
    System.arraycopy(grid, 0, storage, packed.length, GRID_SLOTS);
    for (int index = 0; index < slots.size(); index++) {
      storage[sourceStart + index] = slots.get(index).stack();
    }

    int target = target(choices, storage, grid, makeAll);
    if (enough(choices, own, target)) {
      return List.of();
    }
    CraftingIngredients.BatchPlan plan = CraftingIngredients.plan(choices, storage, target, 0);
    if (plan.crafts() <= 0) {
      return List.of();
    }
    List<Move> moves = new ArrayList<>();
    takeFromPacks(player, storage, plan, draws, moves);
    for (int index = 0; index < slots.size(); index++) {
      int cost = plan.costs()[sourceStart + index];
      if (cost > 0) {
        takeFromSource(player, slots.get(index), cost, moves);
      }
    }
    return moves;
  }

  private static boolean enough(List<RecipeChoice> choices, ItemRef[] own, int target) {
    return CraftingIngredients.plan(choices, own, target, 0).crafts() >= target;
  }

  /** Crafts the click should leave the grid able to make, capped by the smallest stack among the ingredients. */
  static int target(List<RecipeChoice> choices, ItemRef[] storage, ItemRef[] grid, boolean makeAll) {
    int stack = DEFAULT_STACK;
    for (RecipeChoice choice : choices) {
      for (ItemRef item : storage) {
        if (item != null && choice.test(item)) {
          stack = Math.min(stack, Math.max(1, item.maxStackSize()));
          break;
        }
      }
    }
    if (makeAll) {
      return stack;
    }
    int held = Integer.MAX_VALUE;
    for (ItemRef item : grid) {
      if (item != null) {
        held = Math.min(held, item.amount());
      }
    }
    return Math.min(stack, held == Integer.MAX_VALUE ? 1 : held + 1);
  }

  private static void takeFromPacks(PlayerRef player, ItemRef[] storage, CraftingIngredients.BatchPlan plan,
                                    List<CraftingBulkArtisan.PackDraw> draws, List<Move> moves) {
    if (draws.isEmpty()) {
      return;
    }
    PlayerInventoryRef inventory = player.inventory();
    Map<Integer, ItemRef[]> packs = CraftingBulkArtisan.packContents(inventory, storage, plan, draws);
    if (packs == null) {
      return;
    }
    for (int index = 0; index < draws.size(); index++) {
      int cost = plan.costs()[CraftingBulkArtisan.STORAGE_SLOTS + index];
      if (cost <= 0) {
        continue;
      }
      CraftingBulkArtisan.PackDraw draw = draws.get(index);
      ItemRef[] contents = packs.get(draw.packSlot());
      ItemRef stack = contents[draw.contentIndex()];
      int fits = cost - inventory.remainingAfterAdd(stack.copyWithAmount(cost));
      if (fits <= 0) {
        continue;
      }
      contents[draw.contentIndex()] = stack.amount() > fits ? stack.copyWithAmount(stack.amount() - fits) : null;
      CraftingBulkArtisan.writePack(inventory.item(draw.packSlot()), contents);
      ItemRef taken = stack.copyWithAmount(fits);
      for (ItemRef spill : inventory.addItem(taken.copy())) {
        drop(player, spill);
      }
      moves.add(new Move(null, taken));
    }
  }

  private static void takeFromSource(PlayerRef player, SourceSlot planned, int cost, List<Move> moves) {
    InventoryRef source = planned.source().inventory();
    ItemRef current = source.item(planned.slot());
    if (current == null || current.isEmpty() || !current.isSimilar(planned.stack()) || current.amount() < cost) {
      return;
    }
    PlayerInventoryRef inventory = player.inventory();
    int fits = cost - inventory.remainingAfterAdd(current.copyWithAmount(cost));
    if (fits <= 0) {
      return;
    }
    ItemRef taken = current.copyWithAmount(fits);
    if (current.amount() > fits) {
      source.setItem(planned.slot(), current.copyWithAmount(current.amount() - fits));
    } else {
      source.clear(planned.slot());
    }
    for (ItemRef spill : inventory.addItem(taken.copy())) {
      for (ItemRef back : source.addItem(spill)) {
        drop(player, back);
      }
    }
    moves.add(new Move(planned.source().at(), taken));
  }

  private static void drop(PlayerRef player, ItemRef item) {
    if (item != null && !item.isEmpty() && item.amount() > 0) {
      player.world().dropItemNaturally(player.location().position(), item);
    }
  }

  /** The grid of the open table, empty cells as null; all null when the platform shows no top inventory. */
  private static ItemRef[] grid(PlayerRef player) {
    ItemRef[] grid = new ItemRef[GRID_SLOTS];
    InventoryRef top = player.openMenuInventory();
    if (top == null || top.size() < GRID_SLOTS + 1) {
      return grid;
    }
    for (int slot = 0; slot < GRID_SLOTS; slot++) {
      ItemRef item = top.item(slot + 1);
      grid[slot] = item == null || item.isEmpty() || item.type().isAir() ? null : item.copy();
    }
    return grid;
  }

  /**
   * Storage containers within {@code range} blocks in loaded chunks this thread owns, nearest first, each double chest
   * once, keeping only those every protection lets the player open.
   */
  public static List<Source> containers(PlayerRef player, double range, @Nullable Adaptation<?> guard) {
    if (range <= 0) {
      return List.of();
    }
    Loc at = player.location();
    WorldRef world = at.world();
    int reach = (int) Math.ceil(range);
    double reachSquared = range * range;
    List<BlockRef> found = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (int chunkX = (at.blockX() - reach) >> 4; chunkX <= (at.blockX() + reach) >> 4; chunkX++) {
      for (int chunkZ = (at.blockZ() - reach) >> 4; chunkZ <= (at.blockZ() + reach) >> 4; chunkZ++) {
        if (!world.isChunkLoaded(chunkX, chunkZ)
            || AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(world, chunkX, chunkZ)) {
          continue;
        }
        for (BlockRef block : world.blockEntities(chunkX, chunkZ)) {
          if (NodeRules.isContainer(block.type()) && block.center().distanceSquared(at) <= reachSquared) {
            found.add(block);
          }
        }
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(at)));
    List<Source> sources = new ArrayList<>();
    for (BlockRef block : found) {
      List<BlockRef> halves = block.containerHalves();
      if (halves.isEmpty() || !seen.add(key(halves.getFirst())) || !mayOpen(player, halves, guard)) {
        continue;
      }
      InventoryRef inventory = block.container();
      if (inventory != null) {
        sources.add(new Source(inventory, block.center()));
      }
    }
    return sources;
  }

  /** Whether the player may open every half of a container: region ownership, the guard's chest access and protections. */
  public static boolean mayOpen(PlayerRef player, List<BlockRef> halves, @Nullable Adaptation<?> guard) {
    for (BlockRef half : halves) {
      if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(half.location())) {
        return false;
      }
      if (guard != null && !guard.canAccessChest(player, half.location())) {
        return false;
      }
    }
    return ProtectionProbes.attemptContainerOpen(player, halves);
  }

  private static Set<String> viewedByOthers(PlayerRef player) {
    Set<String> viewed = new HashSet<>();
    for (PlayerRef other : AdaptApi.platform().host().onlinePlayers()) {
      if (other.uuid().equals(player.uuid())) {
        continue;
      }
      Optional<BlockRef> open = other.openContainerBlock();
      if (open.isPresent() && open.get().world().name().equals(player.world().name())) {
        for (BlockRef half : open.get().containerHalves()) {
          viewed.add(key(half));
        }
        viewed.add(key(open.get()));
      }
    }
    return viewed;
  }

  private static boolean anyViewed(List<BlockRef> halves, Set<String> viewed) {
    for (BlockRef half : halves) {
      if (viewed.contains(key(half))) {
        return true;
      }
    }
    return false;
  }

  private static String key(BlockRef block) {
    return block.x() + ":" + block.y() + ":" + block.z();
  }

  private static ItemRef[] concat(ItemRef[] first, ItemRef[] second) {
    ItemRef[] joined = new ItemRef[first.length + second.length];
    System.arraycopy(first, 0, joined, 0, first.length);
    System.arraycopy(second, 0, joined, first.length, second.length);
    return joined;
  }

  /** Where ingredients may come from: the ender chest ({@code at} null) or a container block. */
  public record Source(InventoryRef inventory, @Nullable Loc at) {
  }

  private record SourceSlot(Source source, int slot, ItemRef stack) {
  }

  /** Items moved into the inventory, from the container at {@code at}, or from the ender chest or a Backpack (null). */
  public record Move(@Nullable Loc at, ItemRef item) {
  }
}
