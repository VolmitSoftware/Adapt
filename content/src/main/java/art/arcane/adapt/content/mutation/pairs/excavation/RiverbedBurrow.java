package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Excavation leading Seaborne, third ability: a Burrow dug under water marks the chests and barrels buried around the
 * shaft for a while, as Deep Salvager marks them.
 */
public final class RiverbedBurrow extends PairAbility<RiverbedBurrow.Config> {
  private static final Rgb CHEST_GLOW = new Rgb(120, 210, 230);
  private static final Id WATER = Id.minecraft("water");

  public RiverbedBurrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null && (player.isInWater() || WATER.equals(start.relative(BlockFace.UP).type()))) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> fire(player, null, start.location(), false, shaft));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Burrows.Shaft shaft = context(Burrows.Shaft.class);
    PlayerRef player = use.player();
    if (shaft == null || !player.world().uid().equals(shaft.world())) {
      return Outcome.MISSED;
    }
    List<BlockRef> found = containers(player.world(), shaft, byLevel(getConfig().radiusByLevel, use.level()));
    if (found.isEmpty()) {
      return Outcome.MISSED;
    }
    if (ExcavationFidelity.marks(player)) {
      for (BlockRef container : found) {
        ExcavationFidelity.outline(getId().toString(), "chest-" + container.x() + ":" + container.y() + ":"
            + container.z(), player, container.location(), CHEST_GLOW, getConfig().markTicks);
      }
      fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_BARREL_CLOSE, 0.6F, 1.2F);
      return Outcome.INSTANT;
    }
    for (BlockRef container : found) {
      BlockDisplayRef marker = container.world().spawnBlockDisplay(container.location(), container.state(),
          (BlockDisplayRef display) -> {
            display.setPersistent(false);
            display.setGlowing(true);
            display.setGravity(false);
            display.setSilent(true);
          });
      if (marker != null) {
        AdaptApi.scheduler().runAt(container.location(), marker::remove, getConfig().markTicks);
      }
    }
    fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_BARREL_CLOSE, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  /** Chests and barrels within {@code radius} of the shaft, nearest chunks first, at most the configured count. */
  private List<BlockRef> containers(WorldRef world, Burrows.Shaft shaft, double radius) {
    List<BlockRef> found = new ArrayList<>();
    Loc center = new Loc(world, shaft.x() + 0.5D, (shaft.topY() + shaft.bottomY()) / 2D, shaft.z() + 0.5D);
    int minX = (int) Math.floor((shaft.x() - radius) / 16D);
    int maxX = (int) Math.floor((shaft.x() + radius) / 16D);
    int minZ = (int) Math.floor((shaft.z() - radius) / 16D);
    int maxZ = (int) Math.floor((shaft.z() + radius) / 16D);
    for (int cx = minX; cx <= maxX; cx++) {
      for (int cz = minZ; cz <= maxZ; cz++) {
        if (!world.isChunkLoaded(cx, cz)) {
          continue;
        }
        for (BlockRef block : world.blockEntities(cx, cz)) {
          if (found.size() >= getConfig().maxMarks) {
            return found;
          }
          if (Digging.is(block.type(), "chest", "trapped_chest", "barrel")
              && block.center().distance(center) <= radius) {
            found.add(block);
          }
        }
      }
    }
    return found;
  }

  @ConfigDescription("A Burrow dug under water marks the chests and barrels buried around the shaft.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the shaft searched at levels 1, 2 and 3.", impact = "Higher values find more distant caches.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Most containers marked by one shaft.", impact = "Higher values mark more at a small cost.")
    int maxMarks = 8;
    @ConfigDoc(value = "Ticks the marks stay up.", impact = "Higher values keep the caches lit longer.")
    int markTicks = 200;
  }
}
