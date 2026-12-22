package art.arcane.adapt.bukkit.redstone;

import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.function.BiConsumer;

/** The server's own redstone neighbour updates. Resolved reflectively because the signature varies by version. */
public final class ServerNeighborUpdates {
  private ServerNeighborUpdates() {
  }

  /** Neighbour updates around a block from a source block's state, or null when internals are not Mojang-named. */
  public static @Nullable BiConsumer<Block, BlockData> find(ClassLoader loader) {
    try {
      Class<?> craftWorld = Class.forName("org.bukkit.craftbukkit.CraftWorld", false, loader);
      Class<?> craftData = Class.forName("org.bukkit.craftbukkit.block.data.CraftBlockData", false, loader);
      Class<?> level = Class.forName("net.minecraft.world.level.Level", false, loader);
      Class<?> blockPos = Class.forName("net.minecraft.core.BlockPos", false, loader);
      Class<?> nativeBlock = Class.forName("net.minecraft.world.level.block.Block", false, loader);
      Class<?> nativeState = Class.forName("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase", false, loader);
      Method handle = craftWorld.getMethod("getHandle");
      Method state = craftData.getMethod("getState");
      Method blockOf = nativeState.getMethod("getBlock");
      Class<?> orientation = Class.forName("net.minecraft.world.level.redstone.Orientation", false, loader);
      Method update = level.getMethod("updateNeighborsAt", blockPos, nativeBlock, orientation);
      Constructor<?> pos = blockPos.getConstructor(int.class, int.class, int.class);
      return (Block at, BlockData source) -> {
        try {
          // A null orientation is what a lever sends unless the redstone experiments are enabled.
          update.invoke(handle.invoke(at.getWorld()), pos.newInstance(at.getX(), at.getY(), at.getZ()),
              blockOf.invoke(state.invoke(source)), null);
        } catch (ReflectiveOperationException failed) {
          throw new IllegalStateException("Failed to update redstone neighbours at " + at, failed);
        }
      };
    } catch (ReflectiveOperationException | LinkageError missing) {
      return null;
    }
  }
}
