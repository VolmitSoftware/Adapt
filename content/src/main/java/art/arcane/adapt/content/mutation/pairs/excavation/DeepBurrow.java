package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationMotion;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Excavation leading Pickaxes, third ability: when a Burrow shaft reaches stone it keeps going with the pickaxe in
 * your hotbar, a few blocks deeper, each block costing that pickaxe durability.
 */
public final class DeepBurrow extends PairAbility<DeepBurrow.Config> {
  private static final int HOTBAR = 9;
  private static final Id LAVA = Id.minecraft("lava");

  public DeepBurrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
    requires(Landshaper.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stoneByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> {
        BlockRef floor = shaft.bottom(player.world()).relative(BlockFace.DOWN);
        fire(player, null, floor.location(), Mutations.farmed(floor), shaft);
      });
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Burrows.Shaft shaft = context(Burrows.Shaft.class);
    PlayerRef player = use.player();
    if (shaft == null || !player.world().uid().equals(shaft.world())) {
      return Outcome.MISSED;
    }
    PlayerInventoryRef inventory = player.inventory();
    int slot = pickaxeSlot(inventory);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    int limit = byLevel(getConfig().stoneByLevel, use.level());
    BlockRef block = shaft.bottom(player.world()).relative(BlockFace.DOWN);
    int floor = player.world().minHeight() + getConfig().safeFloorMargin;
    if (stoneWave(player, inventory, slot, block, limit, floor, use.level())) {
      return Outcome.INSTANT;
    }
    int broken = 0;
    for (int i = 0; i < limit; i++) {
      ItemRef pickaxe = inventory.item(slot);
      BlockRef below = block.relative(BlockFace.DOWN);
      if (block.y() <= floor || pickaxe == null || !ItemKinds.isPickaxe(pickaxe) || block.isAir() || block.isLiquid()
          || !block.isPreferredTool(pickaxe) || below.type().equals(LAVA)
          || (below.isAir() && below.relative(BlockFace.DOWN).isAir()) || !canBlockBreak(player, block.location())
          || !wear(inventory, slot, pickaxe) || !block.breakNaturally(pickaxe)) {
        break;
      }
      broken++;
      block = below;
    }
    return broken > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** The stone below the shaft breaks as a staged wave that the predicted descent rides; false where waves are not drawn. */
  private boolean stoneWave(PlayerRef player, PlayerInventoryRef inventory, int slot, BlockRef start, int limit,
                            int floor, int level) {
    if (!ExcavationFidelity.waves()) {
      return false;
    }
    ItemRef pickaxe = inventory.item(slot);
    List<BlockRef> column = new ArrayList<>();
    BlockRef block = start;
    for (int i = 0; i < limit; i++) {
      BlockRef below = block.relative(BlockFace.DOWN);
      if (block.y() <= floor || pickaxe == null || block.isAir() || block.isLiquid() || !block.isPreferredTool(pickaxe)
          || below.type().equals(LAVA) || (below.isAir() && below.relative(BlockFace.DOWN).isAir())
          || !canBlockBreak(player, block.location())) {
        break;
      }
      column.add(block);
      block = below;
    }
    if (column.isEmpty()) {
      return false;
    }
    ExcavationFidelity.charge(player, ExcavationMotion.BURROW_DESCENT, level,
        Map.of("depth", (double) column.size(), "speed", 0.25D), 1);
    return ExcavationFidelity.breakWave(player, column, 1, 4, (BlockRef cell) -> {
      ItemRef held = inventory.item(slot);
      if (held != null && ItemKinds.isPickaxe(held) && cell.isPreferredTool(held) && wear(inventory, slot, held)) {
        cell.breakNaturally(held);
      }
    }, null);
  }

  private boolean wear(PlayerInventoryRef inventory, int slot, ItemRef pickaxe) {
    if (pickaxe.isUnbreakable()) {
      return true;
    }
    int max = AdaptApi.platform().host().items().maxDurability(pickaxe.type());
    int next = pickaxe.damage() + getConfig().durabilityPerBlock;
    if (max > 0 && next >= max) {
      return false;
    }
    pickaxe.setDamage(next);
    inventory.setItem(slot, pickaxe);
    return true;
  }

  private static int pickaxeSlot(PlayerInventoryRef inventory) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (ItemKinds.isPickaxe(inventory.item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Burrow shafts keep going through stone with the pickaxe in your hotbar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most stone blocks a shaft cuts past its soft ground at levels 1, 2 and 3.", impact = "Higher values dig deeper shafts.")
    int[] stoneByLevel = {4, 8, 12};
    @ConfigDoc(value = "Pickaxe durability spent per stone block.", impact = "Higher values wear the pickaxe faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Blocks above the world floor the shaft never cuts below.", impact = "Higher values keep shafts farther from the bottom.")
    int safeFloorMargin = 16;
  }
}
