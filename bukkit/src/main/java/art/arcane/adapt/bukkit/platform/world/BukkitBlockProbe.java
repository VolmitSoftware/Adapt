package art.arcane.adapt.bukkit.platform.world;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.bukkit.section.ServerBlockProbe;
import art.arcane.adapt.platform.world.BlockProbe;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.util.common.compat.PaperApi;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Section reads on Paper and its forks. A linkage failure, on opening or on a later call, turns them off for the rest of
 * the run; the running sweep then reads every block through Bukkit, and later sweeps get no probe.
 */
final class BukkitBlockProbe implements BlockProbe {
  private static volatile boolean supported = PaperApi.isPaper();

  private @Nullable ServerBlockProbe sections;

  private BukkitBlockProbe(ServerBlockProbe sections) {
    this.sections = sections;
  }

  static @Nullable BlockProbe open(World world, Predicate<BlockStateRef> filter) {
    if (!supported) {
      return null;
    }
    try {
      ServerBlockProbe sections = ServerBlockProbe.open(world, (BlockData data) -> filter.test(new BukkitBlockStateRef(data)));
      return sections == null ? null : new BukkitBlockProbe(sections);
    } catch (LinkageError failure) {
      disable(failure);
      return null;
    }
  }

  @Override
  public boolean sectionMayMatch(int chunkX, int sectionY, int chunkZ) {
    ServerBlockProbe linked = sections;
    if (linked == null) {
      return true;
    }
    try {
      return linked.sectionMayMatch(chunkX, sectionY, chunkZ);
    } catch (LinkageError failure) {
      sections = null;
      disable(failure);
      return true;
    }
  }

  @Override
  public boolean matches(int x, int y, int z) {
    ServerBlockProbe linked = sections;
    if (linked == null) {
      return true;
    }
    try {
      return linked.matches(x, y, z);
    } catch (LinkageError failure) {
      sections = null;
      disable(failure);
      return true;
    }
  }

  private static void disable(LinkageError failure) {
    supported = false;
    AdaptLog.warn("Field sweeps read every block through Bukkit on this server build", failure);
  }
}
