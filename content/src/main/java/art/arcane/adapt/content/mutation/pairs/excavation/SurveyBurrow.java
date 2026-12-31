package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Discovery, third ability: a Burrow shaft near an underground structure runs on from its floor as
 * a sloping tunnel toward it, one block down for every two forward. Sixth Sense keeps its tracked target to itself
 * and is fused away inside a mutation, so the tunnel aims at the nearest structure in the loaded chunks around.
 */
public final class SurveyBurrow extends PairAbility<SurveyBurrow.Config> {
  private static final Rgb SURVEY = new Rgb(230, 200, 120);
  public SurveyBurrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(Landshaper.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lengthByLevel, level), 1);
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
    WorldRef world = player.world();
    Vec3 bearing = bearing(world, shaft);
    if (bearing == null) {
      return Outcome.MISSED;
    }
    int length = byLevel(getConfig().lengthByLevel, use.level());
    Loc mouth = new Loc(world, shaft.x() + 0.5D, shaft.bottomY() + 1.5D, shaft.z() + 0.5D);
    ExcavationFidelity.line(getId().toString(), "bearing", player, mouth,
        mouth.add(bearing.x() * 8D, 0D, bearing.z() * 8D), SURVEY, 60);
    double x = shaft.x() + 0.5D;
    double z = shaft.z() + 0.5D;
    int y = shaft.bottomY();
    int dug = 0;
    for (int step = 1; step <= length; step++) {
      x += bearing.x();
      z += bearing.z();
      if (step % 2 == 0) {
        y--;
      }
      BlockRef floor = world.blockAt((int) Math.floor(x), y, (int) Math.floor(z));
      if (y <= world.minHeight() + getConfig().safeFloorMargin || !carve(player, floor)
          || !carve(player, floor.relative(0, 1, 0))) {
        break;
      }
      dug++;
    }
    return dug > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean carve(PlayerRef player, BlockRef block) {
    if (block.isAir()) {
      return true;
    }
    if (!ExcavationBlocks.isShovelable(block.type()) || Mutations.farmed(block)
        || !canBlockBreak(player, block.location())) {
      return false;
    }
    return block.breakNaturally(player.inventory().mainHand());
  }

  /** A flat unit step toward the nearest structure below the shaft top in the loaded chunks around it, or null. */
  private @Nullable Vec3 bearing(WorldRef world, Burrows.Shaft shaft) {
    int radius = getConfig().chunkRadius;
    int cx = Math.floorDiv(shaft.x(), 16);
    int cz = Math.floorDiv(shaft.z(), 16);
    Vec3 from = new Vec3(shaft.x() + 0.5D, shaft.bottomY(), shaft.z() + 0.5D);
    Vec3 best = null;
    double bestDistance = Double.MAX_VALUE;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        if (!world.isChunkLoaded(cx + dx, cz + dz)) {
          continue;
        }
        for (GeneratedStructure structure : world.structuresAt(cx + dx, cz + dz)) {
          Vec3 center = structure.bounds().center();
          double distance = center.withY(0D).distanceSquared(from.withY(0D));
          if (structure.bounds().minY() < shaft.topY() && distance < bestDistance && distance > 1D) {
            best = center;
            bestDistance = distance;
          }
        }
      }
    }
    if (best == null) {
      return null;
    }
    Vec3 flat = best.subtract(from).withY(0D);
    return flat.normalize();
  }

  @ConfigDescription("A Burrow shaft runs on as a sloping tunnel toward the nearest underground structure.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Length of the sloping tunnel at levels 1, 2 and 3, in blocks.", impact = "Higher values dig farther toward the structure.")
    int[] lengthByLevel = {10, 16, 24};
    @ConfigDoc(value = "Chunks around the shaft searched for structures.", impact = "Higher values find farther structures at a small cost.")
    int chunkRadius = 3;
    @ConfigDoc(value = "Blocks above the world floor the tunnel never cuts below.", impact = "Higher values keep tunnels farther from the bottom.")
    int safeFloorMargin = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
