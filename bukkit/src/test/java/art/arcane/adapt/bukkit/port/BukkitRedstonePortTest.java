package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.bukkit.platform.world.BukkitBlockRef;
import art.arcane.adapt.platform.AdaptScheduler;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.FaceAttachable;
import org.bukkit.block.data.type.Switch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A pulsed lever on Paper switches on, powers the wall it hangs on, and switches back off when the pulse ends. */
class BukkitRedstonePortTest {
  private final List<Block> updated = new ArrayList<>();
  private final List<Runnable> later = new ArrayList<>();
  private final Block lever = mock(Block.class);
  private final Block wall = mock(Block.class);
  private BlockData current;
  private BukkitRedstonePort port;

  @BeforeEach
  void start() {
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    when(scheduler.runAt(any(), any(), anyLong())).thenAnswer(invocation -> later.add(invocation.getArgument(1)));
    port = new BukkitRedstonePort((Block at, BlockData source) -> updated.add(at), () -> scheduler);
    when(lever.getBlockData()).thenAnswer(invocation -> current);
    doAnswer(invocation -> current = invocation.getArgument(0)).when(lever).setBlockData(any(), eq(true));
    when(lever.getRelative(BlockFace.SOUTH)).thenReturn(wall);
  }

  @Test
  void aPulsedLeverSwitchesOnAndPowersTheWallItHangsOn() {
    current = lever(false);

    boolean sent = port.pulse(ref(lever), 15, 4);

    assertThat(sent).isTrue();
    assertThat(((Switch) current).isPowered()).isTrue();
    assertThat(updated).containsExactly(wall);
  }

  @Test
  void theLeverSwitchesBackOffWhenThePulseEnds() {
    BlockData off = lever(false);
    current = off;
    port.pulse(ref(lever), 15, 4);

    later.forEach(Runnable::run);

    assertThat(current).isSameAs(off);
    assertThat(updated).containsExactly(wall, wall);
  }

  @Test
  void aLeverAlreadyOnIsLeftAlone() {
    BlockData on = lever(true);
    current = on;

    boolean sent = port.pulse(ref(lever), 15, 4);

    assertThat(sent).isTrue();
    assertThat(current).isSameAs(on);
    assertThat(updated).isEmpty();
  }

  @Test
  void aBlockThatIsNotALeverOrButtonIsLeftToContent() {
    BlockData lamp = mock(BlockData.class);
    current = lamp;

    boolean sent = port.pulse(ref(lever), 15, 4);

    assertThat(sent).isFalse();
    assertThat(current).isSameAs(lamp);
    assertThat(updated).isEmpty();
  }

  @Test
  void aServerWithoutMojangNamedInternalsHasNoRealPulses() {
    BukkitRedstonePort plain = new BukkitRedstonePort(BukkitRedstonePort.serverUpdates(getClass().getClassLoader()),
        () -> mock(AdaptScheduler.class));
    current = lever(false);

    assertThat(plain.available()).isFalse();
    assertThat(plain.pulse(ref(lever), 15, 4)).isFalse();
  }

  @Test
  void aServerWithTheCurrentMojangNamedInternalsHasRealPulses(@TempDir Path dir) throws Exception {
    Map<String, String> internals = Map.of(
        "org/bukkit/craftbukkit/CraftWorld", "package org.bukkit.craftbukkit; public class CraftWorld { public Object getHandle() { return null; } }",
        "org/bukkit/craftbukkit/block/data/CraftBlockData", "package org.bukkit.craftbukkit.block.data; public class CraftBlockData { public Object getState() { return null; } }",
        "net/minecraft/core/BlockPos", "package net.minecraft.core; public class BlockPos { public BlockPos(int x, int y, int z) { } }",
        "net/minecraft/world/level/block/Block", "package net.minecraft.world.level.block; public class Block { }",
        "net/minecraft/world/level/block/state/BlockBehaviour", "package net.minecraft.world.level.block.state; public class BlockBehaviour { public static class BlockStateBase { public net.minecraft.world.level.block.Block getBlock() { return null; } } }",
        "net/minecraft/world/level/redstone/Orientation", "package net.minecraft.world.level.redstone; public class Orientation { }",
        "net/minecraft/world/level/Level", "package net.minecraft.world.level; public class Level { public void updateNeighborsAt(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.Block block, net.minecraft.world.level.redstone.Orientation orientation) { } }");
    List<String> sources = new ArrayList<>();
    for (Map.Entry<String, String> entry : internals.entrySet()) {
      Path source = dir.resolve("src").resolve(entry.getKey() + ".java");
      Files.createDirectories(source.getParent());
      Files.writeString(source, entry.getValue());
      sources.add(source.toString());
    }
    Path classes = dir.resolve("classes");
    sources.addAll(0, List.of("-d", classes.toString()));
    assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, sources.toArray(new String[0]))).isZero();

    try (URLClassLoader server = new URLClassLoader(new URL[] {classes.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
      assertThat(BukkitRedstonePort.serverUpdates(server)).isNotNull();
    }
  }

  private static Switch lever(boolean powered) {
    Switch state = mock(Switch.class);
    when(state.isPowered()).thenReturn(powered);
    when(state.getAttachedFace()).thenReturn(FaceAttachable.AttachedFace.WALL);
    when(state.getFacing()).thenReturn(BlockFace.NORTH);
    when(state.clone()).thenAnswer(invocation -> lever(true));
    return state;
  }

  private static BukkitBlockRef ref(Block block) {
    BukkitBlockRef ref = mock(BukkitBlockRef.class);
    when(ref.block()).thenReturn(block);
    return ref;
  }
}
