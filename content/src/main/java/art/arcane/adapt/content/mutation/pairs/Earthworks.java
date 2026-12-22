package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Real, permanent digging as the player, paced through a build batch: soft cells with a hotbar shovel, the rest with
 * a hotbar pickaxe when the rules allow it. Player-placed blocks, containers, block entities, suspicious blocks and
 * held temporary blocks are never dug; protection is checked per block and drops go to the inventory.
 */
public final class Earthworks {
  private static final Predicate<ItemRef> SHOVEL = (ItemRef item) -> item.type().path().endsWith("_shovel");
  private static final Predicate<ItemRef> PICKAXE = (ItemRef item) -> item.type().path().endsWith("_pickaxe");

  /**
   * {@code pickaxeForHard} digs cells a shovel cannot with a hotbar pickaxe (else they are skipped);
   * {@code stopAtPlaced} ends the dig at the first player-placed cell (else it is skipped); {@code durabilityPerBlock}
   * is charged to the tool used; {@code pace} is cells per tick before the server-wide cap.
   */
  public record Rules(boolean pickaxeForHard, boolean stopAtPlaced, int durabilityPerBlock, int pace) {
  }

  private Earthworks() {
  }

  /**
   * Digs {@code cells} in order for {@code player} as a batch of {@code owner}; {@code done} hears the result on the
   * player's thread. False when no cell is left to dig or the player already runs a batch.
   */
  public static boolean dig(Adaptation<?> owner, PlayerRef player, List<BlockRef> cells, Rules rules,
                            Consumer<BuildResult> done) {
    BuildBatch.Builder batch = BuildBatch.of(owner, player).pace(Math.max(1, rules.pace())).onDone(done);
    int planned = 0;
    for (BlockRef cell : cells) {
      if (cell.isAir() || cell.isLiquid()) {
        continue;
      }
      if (XpProvenance.isPlayerPlaced(cell)) {
        if (rules.stopAtPlaced()) {
          break;
        }
        continue;
      }
      if (kept(cell)) {
        continue;
      }
      boolean soft = ExcavationBlocks.isShovelable(cell.type());
      if (!soft && !rules.pickaxeForHard()) {
        continue;
      }
      batch.breakWithHotbar(cell, rules.durabilityPerBlock(), soft ? SHOVEL : PICKAXE);
      planned++;
    }
    return planned > 0 && BuildBatches.start(batch.build());
  }

  private static boolean kept(BlockRef cell) {
    String path = cell.type().path();
    return TemporaryBlocks.isHeld(cell) || cell.hardness() < 0F || path.startsWith("suspicious_")
        || cell.blockEntityData() != null || cell.container() != null || cell.blockInventory() != null;
  }
}
