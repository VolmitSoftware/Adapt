package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Aims the Builder's Wand at a water spot for tests outside this package. The test world's ray trace ignores fluids,
 * so the water plan cannot be reached by aiming there.
 */
public final class WandWater {
  private WandWater() {
  }

  /** Lays the wand's water plan of {@code material} on {@code spot} for {@code player}, as aiming at it would. */
  public static void aim(PlayerRef player, BlockRef spot, Id material) {
    ArchitectPlacement wand = ArchitectBuilds.find(ArchitectPlacement.ID, ArchitectPlacement.class);
    if (wand == null) {
      throw new IllegalStateException("no Builder's Wand registered");
    }
    wand.runWaterViewport(player, spot, material);
  }
}
