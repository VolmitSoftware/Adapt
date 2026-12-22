package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.world.RedstonePort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.bukkit.redstone.ServerNeighborUpdates;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.world.BlockRef;
import org.bukkit.Server;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Switch;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Real pulses on Paper for a pulsed lever or button: it switches on as a pull or press would, powering what touches it
 * and, strongly, the block it hangs on, then switches back off when the pulse ends. Every other block reports false,
 * because a Bukkit server cannot make an arbitrary block a signal source, and content edits power states instead.
 */
final class BukkitRedstonePort implements RedstonePort {
  /** Neighbour updates around {@code at}, from {@code source}'s block, as the server sends when a signal changes. */
  interface NeighborUpdates {
    void around(Block at, BlockData source);
  }

  private final @Nullable NeighborUpdates updates;
  private final Supplier<AdaptScheduler> scheduler;

  BukkitRedstonePort(@Nullable NeighborUpdates updates, Supplier<AdaptScheduler> scheduler) {
    this.updates = updates;
    this.scheduler = scheduler;
  }

  static BukkitRedstonePort install(Server server) {
    return new BukkitRedstonePort(serverUpdates(server.getClass().getClassLoader()), AdaptApi::scheduler);
  }

  @Override
  public boolean available() {
    return updates != null;
  }

  @Override
  public boolean pulse(BlockRef target, int power, int ticks) {
    Block block = updates == null || power <= 0 || ticks <= 0 ? null : BukkitRefs.block(target);
    if (block == null || !(block.getBlockData() instanceof Switch original)) {
      return false;
    }
    if (original.isPowered()) {
      return true;
    }
    Switch powered = (Switch) original.clone();
    powered.setPowered(true);
    if (!scheduler.get().runAt(target.location(), () -> release(block, powered, original), ticks)) {
      return false;
    }
    switchTo(block, powered);
    return true;
  }

  private void release(Block block, Switch powered, Switch original) {
    if (block.getBlockData().equals(powered)) {
      switchTo(block, original);
    }
  }

  private void switchTo(Block block, Switch state) {
    block.setBlockData(state, true);
    updates.around(mount(block, state), state);
  }

  static Block mount(Block block, Switch state) {
    return switch (state.getAttachedFace()) {
      case FLOOR -> block.getRelative(BlockFace.DOWN);
      case CEILING -> block.getRelative(BlockFace.UP);
      case WALL -> block.getRelative(state.getFacing().getOppositeFace());
    };
  }

  /** The server's own neighbour updates, or null on a server whose internals are not Mojang-named. */
  static @Nullable NeighborUpdates serverUpdates(ClassLoader loader) {
    BiConsumer<Block, BlockData> server = ServerNeighborUpdates.find(loader);
    return server == null ? null : server::accept;
  }
}
