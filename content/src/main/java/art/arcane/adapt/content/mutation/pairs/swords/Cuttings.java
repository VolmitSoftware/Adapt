package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import java.util.function.Consumer;

/** The blocks a Machete swing reaches and the items it hands over, shared by the Machete abilities. */
final class Cuttings {
  /** Widest sphere any Machete ability scans, in blocks. */
  static final double MAX_RADIUS = 6D;

  private Cuttings() {
  }

  /**
   * The blocks within {@code radius} of {@code center} that pass {@code pick}, nearest first, at most {@code limit}.
   * The radius is capped at {@link #MAX_RADIUS}.
   */
  static List<BlockRef> sphere(Loc center, double radius, int limit, Predicate<BlockRef> pick) {
    double reach = Math.max(0.5D, Math.min(MAX_RADIUS, radius));
    int span = (int) Math.ceil(reach);
    double reachSquared = reach * reach;
    WorldRef world = center.world();
    int cx = center.blockX();
    int cy = center.blockY();
    int cz = center.blockZ();
    List<BlockRef> found = new ArrayList<>();
    for (int x = cx - span; x <= cx + span; x++) {
      for (int y = cy - span; y <= cy + span; y++) {
        for (int z = cz - span; z <= cz + span; z++) {
          int dx = x - cx;
          int dy = y - cy;
          int dz = z - cz;
          if ((dx * dx) + (dy * dy) + (dz * dz) > reachSquared) {
            continue;
          }
          BlockRef block = world.blockAt(x, y, z);
          if (pick.test(block)) {
            found.add(block);
          }
        }
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(center)));
    return found.size() > limit ? List.copyOf(found.subList(0, Math.max(0, limit))) : found;
  }

  /** Whether the player may break {@code block}: the protection checks every Machete cut runs. */
  static boolean mayCut(Adaptation<?> owner, PlayerRef player, BlockRef block) {
    return owner.canBlockBreak(player, block.location()) && ProtectionProbes.callBlockBreak(player, block);
  }

  /** Puts {@code items} in the player's inventory, dropping what does not fit at their feet. */
  static void give(PlayerRef player, List<ItemRef> items) {
    for (ItemRef item : items) {
      if (item == null || item.isEmpty()) {
        continue;
      }
      for (ItemRef left : player.inventory().addItem(item)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
  }

  /** As {@link #give(PlayerRef, List)}, with the items shown flying to the player from {@code from}. */
  static void give(PlayerRef player, List<ItemRef> items, Loc from) {
    for (ItemRef item : items) {
      FidelityKit.fly(item, from, player);
    }
    give(player, items);
  }

  /**
   * Cuts {@code blocks} with {@code cut}: as a staged wave in swing order where staged breaking runs, else all at
   * once as before.
   */
  static void each(PlayerRef player, List<BlockRef> blocks, Consumer<BlockRef> cut) {
    if (!SwordsMachete.wave(player, blocks, cut)) {
      for (BlockRef block : blocks) {
        cut.accept(block);
      }
    }
  }

  static ItemRef item(Id type, int amount) {
    return AdaptApi.platform().host().items().create(type, amount);
  }

  /** Breaks {@code block} without spilling: its drops for {@code tool} go to the player and the block becomes air. */
  static void harvest(PlayerRef player, BlockRef block, ItemRef tool) {
    List<ItemRef> drops = new ArrayList<>(block.drops(tool, player));
    Loc from = block.center();
    block.setType(Id.minecraft("air"), true);
    give(player, drops, from);
  }
}
