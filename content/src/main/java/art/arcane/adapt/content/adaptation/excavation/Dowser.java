package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The Mastery of Super-Seeing Spelunker and Seismic Ping: a ping outlines the whole vein of the ore it found. */
public final class Dowser {
  public static final Id ID = Id.adapt("excavation/dowser");
  public static final List<Id> MEMBERS = List.of(ExcavationSpelunker.ID, ExcavationSeismicPing.ID);

  private Dowser() {
  }

  /** Ticks the player's ping markers stay lit: the vein outline time with the Mastery, else the plain glow. */
  static int glowTicks(ExcavationSeismicPing ping, PlayerRef player) {
    return ping.mastery(player, ID) && ping.getSkill() instanceof SkillExcavation skill
        ? skill.dowserOutlineTicks() : ExcavationSeismicPing.GLOW_DURATION_TICKS;
  }

  /**
   * The other blocks of the vein holding {@code origin}: blocks of its type touching it, edges and corners included,
   * nearest first and at most the Mastery's cap. Empty without the Mastery. Runs on the origin's region and skips
   * blocks it does not own or whose chunk is unloaded.
   */
  static List<BlockPos> vein(ExcavationSeismicPing ping, PlayerRef player, WorldRef world, BlockPos origin, Id type) {
    if (!ping.mastery(player, ID) || !(ping.getSkill() instanceof SkillExcavation skill)) {
      return List.of();
    }
    int cap = skill.dowserVeinBlocks();
    List<BlockPos> vein = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    ArrayDeque<BlockPos> open = new ArrayDeque<>();
    seen.add(origin);
    open.add(origin);
    while (!open.isEmpty() && vein.size() < cap) {
      BlockPos at = open.poll();
      for (int dx = -1; dx <= 1 && vein.size() < cap; dx++) {
        for (int dy = -1; dy <= 1 && vein.size() < cap; dy++) {
          for (int dz = -1; dz <= 1 && vein.size() < cap; dz++) {
            BlockPos next = new BlockPos(at.x() + dx, at.y() + dy, at.z() + dz);
            if (!seen.add(next) || !world.isChunkLoaded(next.x() >> 4, next.z() >> 4)
                || (AdaptApi.scheduler().isRegionized()
                && !AdaptApi.scheduler().owns(new Loc(world, next.x(), next.y(), next.z())))
                || !world.blockAt(next.x(), next.y(), next.z()).type().equals(type)) {
              continue;
            }
            vein.add(next);
            open.add(next);
          }
        }
      }
    }
    return vein;
  }
}
