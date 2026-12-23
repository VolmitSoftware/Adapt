package art.arcane.adapt.bukkit.platform.world;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Sapling;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.invocation.InvocationOnMock;

import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Vanilla's tree features grow only where the trunk cell is free, so a sapling has to make way as it does when it grows. */
class BukkitWorldRefTreesTest {
  private static final BlockPos SPOT = new BlockPos(4, 64, -3);
  private static final Id OAK = Id.minecraft("oak");

  private final World world = mock(World.class);
  private final Block spot = mock(Block.class);
  private final Sapling sapling = mock(Sapling.class);
  private Material standing = Material.OAK_SAPLING;
  private boolean room = true;

  @BeforeEach
  void start() {
    when(world.getUID()).thenReturn(UUID.randomUUID());
    when(world.getName()).thenReturn("world");
    when(world.getKey()).thenReturn(NamespacedKey.minecraft("overworld"));
    when(world.getBlockAt(SPOT.x(), SPOT.y(), SPOT.z())).thenReturn(spot);
    when(spot.getType()).thenAnswer((InvocationOnMock call) -> standing);
    when(spot.getBlockData()).thenAnswer((InvocationOnMock call) -> standing == Material.OAK_SAPLING ? sapling : mock(BlockData.class));
    doAnswer((InvocationOnMock call) -> standing = call.getArgument(0)).when(spot).setType(any(Material.class), anyBoolean());
    doAnswer((InvocationOnMock call) -> standing = Material.OAK_SAPLING).when(spot).setBlockData(eq(sapling), anyBoolean());
    when(world.generateTree(any(Location.class), any(Random.class), eq(TreeType.TREE)))
        .thenAnswer((InvocationOnMock call) -> grows(true));
    when(world.generateTree(any(Location.class), any(Random.class), eq(TreeType.TREE), ArgumentMatchers.<Predicate<BlockState>>any()))
        .thenAnswer((InvocationOnMock call) -> grows(false));
  }

  private boolean grows(boolean places) {
    boolean grew = room && standing == Material.AIR;
    if (grew && places) {
      standing = Material.OAK_LOG;
    }
    return grew;
  }

  @Test
  void aTreeGrowsWhereItsSaplingStands() {
    assertThat(new BukkitWorldRef(world).growTree(OAK, SPOT, 7L)).isTrue();
    assertThat(standing).isEqualTo(Material.OAK_LOG);
  }

  @Test
  void theSaplingStaysWhenNoTreeFits() {
    room = false;

    assertThat(new BukkitWorldRef(world).growTree(OAK, SPOT, 7L)).isFalse();
    assertThat(standing).isEqualTo(Material.OAK_SAPLING);
  }

  @Test
  void aPlanLeavesTheSaplingStanding() {
    new BukkitWorldRef(world).planTree(OAK, SPOT, 7L);

    assertThat(standing).isEqualTo(Material.OAK_SAPLING);
  }

  @Test
  void aBlockThatIsNoSaplingIsLeftAlone() {
    standing = Material.STONE;

    assertThat(new BukkitWorldRef(world).growTree(OAK, SPOT, 7L)).isFalse();
    assertThat(standing).isEqualTo(Material.STONE);
  }
}
