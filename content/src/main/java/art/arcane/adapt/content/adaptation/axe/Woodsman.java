package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Mastery of the axe's tree work: a sneaking Wood-Miner break brings the tree's leaves down with its logs, and both
 * miners reach farther.
 */
public final class Woodsman {
  public static final Id ID = Id.adapt("axes/woodsman");
  public static final List<Id> MEMBERS = List.of(AxeChop.ID, AxeWoodVeinminer.ID, AxeLeafVeinminer.ID, AxeDropToInventory.ID,
      AxeCraftLogSwap.ID, AxeIrisFeller.ID);

  private Woodsman() {
  }

  /** The blocks {@code member}'s miner reaches farther for {@code player}: the configured reach with the Mastery, else 0. */
  static int reach(Adaptation<?> member, PlayerRef player) {
    return member.mastery(player, ID) && AdaptApi.content().adaptation(AxeWoodVeinminer.ID).orElse(null) instanceof AxeWoodVeinminer wood
        ? Math.max(0, wood.getConfig().masteryWoodsmanReach) : 0;
  }

  /**
   * The leaves touching {@code origin} and {@code logs}, the tree being felled, by leaf type: each type flooded within
   * {@code radius}, up to the masterworked Leaf-Miner's block cap. Empty without the Mastery.
   */
  static Map<Id, Set<BlockRef>> canopy(AxeWoodVeinminer wood, PlayerRef player, BlockRef origin, Set<BlockRef> logs, int radius) {
    if (!wood.mastery(player, ID) || !(AdaptApi.content().adaptation(AxeLeafVeinminer.ID).orElse(null) instanceof AxeLeafVeinminer leaves)) {
      return Map.of();
    }
    int cap = leaves.masterworkCap();
    Map<Id, Set<BlockRef>> crown = new LinkedHashMap<>();
    Set<BlockRef> felled = new HashSet<>();
    List<BlockRef> trunk = new ArrayList<>(logs);
    trunk.add(origin);
    for (BlockRef log : trunk) {
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            if (felled.size() >= cap) {
              return crown;
            }
            BlockRef seed = log.relative(x, y, z);
            Id type = seed.type();
            if (felled.contains(seed) || !AxeFelling.isFoliage(type)) {
              continue;
            }
            Set<BlockRef> found = AxeFelling.floodFoliage(wood, player, seed, radius, cap - felled.size());
            felled.addAll(found);
            crown.computeIfAbsent(type, (Id key) -> new HashSet<>()).addAll(found);
          }
        }
      }
    }
    return crown;
  }
}
