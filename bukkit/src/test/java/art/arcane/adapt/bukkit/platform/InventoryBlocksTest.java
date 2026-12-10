package art.arcane.adapt.bukkit.platform;

import org.bukkit.Location;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.Furnace;
import org.bukkit.block.Hopper;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Villager;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.MerchantInventory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.invocation.InvocationOnMock;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * A holder block is the open inventory's block only when that block's own inventory is the open one. Spigot builds a
 * plugin's dispenser or hopper menu on a detached block entity at the world origin, whose holder is whatever container
 * stands there: its inventory is another container, so the menu has no block.
 */
class InventoryBlocksTest {
  private static final Location ORIGIN = new Location(null, 0D, 0D, 0D);

  static Stream<Arguments> containers() {
    return Stream.of(
        Arguments.of(Chest.class, Inventory.class),
        Arguments.of(Barrel.class, Inventory.class),
        Arguments.of(Hopper.class, Inventory.class),
        Arguments.of(Furnace.class, FurnaceInventory.class),
        Arguments.of(BrewingStand.class, BrewerInventory.class),
        Arguments.of(ShulkerBox.class, Inventory.class));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("containers")
  void aContainerBlockReportsItselfWhenItsOwnInventoryIsTheOpenOne(Class<? extends BlockInventoryHolder> state,
      Class<? extends Inventory> view) {
    Location at = new Location(null, 12D, 64D, -3D);
    Block block = block(at);
    BlockInventoryHolder holder = mock(state);
    Contents contents = new Contents();
    lenient().when(holder.getBlock()).thenReturn(block);
    lenient().when(holder.getInventory()).thenAnswer((InvocationOnMock call) -> wrapper(view, contents, holder, at));
    Inventory open = wrapper(view, contents, holder, at);

    assertThat(InventoryBlocks.block(open)).isSameAs(block);
    assertThat(InventoryBlocks.location(open)).isSameAs(at);
  }

  /** A plugin's detached dispenser menu, whose holder on Spigot is the chest standing at the world origin. */
  @Test
  void aDetachedMenuReportsNoBlockWhereAChestStandsAtTheWorldOrigin() {
    Block originBlock = block(ORIGIN);
    Chest chest = mock(Chest.class);
    Contents chestContents = new Contents();
    lenient().when(chest.getBlock()).thenReturn(originBlock);
    lenient().when(chest.getInventory()).thenAnswer((InvocationOnMock call) ->
        wrapper(Inventory.class, chestContents, chest, ORIGIN));
    Inventory detached = wrapper(Inventory.class, new Contents(), chest, ORIGIN);

    assertThat(InventoryBlocks.block(detached)).isNull();
    assertThat(InventoryBlocks.location(detached)).isNull();
  }

  /**
   * A double chest opens as one inventory over both halves, whichever half was clicked; neither half's own inventory is
   * the open one, the double chest's is, and the left half is its block.
   */
  @ParameterizedTest(name = "opened from the {0} half")
  @ValueSource(strings = {"left", "right"})
  void aDoubleChestReportsItsLeftHalfFromEitherHalf(String clicked) {
    Location leftAt = new Location(null, 4D, 70D, 8D);
    Location rightAt = new Location(null, 5D, 70D, 8D);
    Chest left = half(leftAt);
    Chest right = half(rightAt);
    DoubleChest pair = mock(DoubleChest.class);
    Contents both = new Contents();
    Inventory open = wrapper(DoubleChestInventory.class, both, pair, clicked.equals("left") ? leftAt : rightAt);
    lenient().when(pair.getInventory()).thenReturn(open);
    lenient().when(pair.getLeftSide()).thenReturn(left);
    lenient().when(pair.getLeftSide(false)).thenReturn(left);
    lenient().when(pair.getRightSide()).thenReturn(right);
    lenient().when(pair.getRightSide(false)).thenReturn(right);

    assertThat(left.getInventory()).isNotEqualTo(open);
    assertThat(right.getInventory()).isNotEqualTo(open);
    assertThat(InventoryBlocks.block(open)).isSameAs(left.getBlock());
    assertThat(InventoryBlocks.location(open)).isNotNull();
  }

  @Test
  void aMerchantHasNoBlockAndKeepsItsLocation() {
    Location at = new Location(null, 1D, 2D, 3D);
    Villager villager = mock(Villager.class);
    Inventory trades = wrapper(MerchantInventory.class, new Contents(), villager, at);

    assertThat(InventoryBlocks.block(trades)).isNull();
    assertThat(InventoryBlocks.location(trades)).isSameAs(at);
  }

  @Test
  void aStorageMinecartHasNoBlockAndKeepsItsLocation() {
    Location at = new Location(null, 7D, 8D, 9D);
    StorageMinecart cart = mock(StorageMinecart.class);
    Inventory cargo = wrapper(Inventory.class, new Contents(), cart, at);

    assertThat(InventoryBlocks.block(cargo)).isNull();
    assertThat(InventoryBlocks.location(cargo)).isSameAs(at);
  }

  private static Chest half(Location at) {
    Chest half = mock(Chest.class);
    Block block = block(at);
    Contents own = new Contents();
    lenient().when(half.getBlock()).thenReturn(block);
    lenient().when(half.getBlockInventory()).thenAnswer((InvocationOnMock call) -> wrapper(Inventory.class, own, half, at));
    lenient().when(half.getInventory()).thenAnswer((InvocationOnMock call) -> wrapper(Inventory.class, own, half, at));
    return half;
  }

  private static Block block(Location at) {
    Block block = mock(Block.class);
    lenient().when(block.getLocation()).thenReturn(at);
    return block;
  }

  private static Inventory wrapper(Class<? extends Inventory> view, Contents contents, InventoryHolder holder, Location at) {
    return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(), new Class<?>[]{view},
        new Wrapper(contents, holder, at));
  }

  /** The server-side container behind the inventory wrappers plugins see. */
  private static final class Contents {
  }

  /** A CraftInventory over {@code contents}: equal to every other wrapper over the same container. */
  private record Wrapper(Contents contents, InventoryHolder holder, Location location) implements InvocationHandler {
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
      return switch (method.getName()) {
        case "equals" -> args[0] != null && Proxy.isProxyClass(args[0].getClass())
            && Proxy.getInvocationHandler(args[0]) instanceof Wrapper other && other.contents == contents;
        case "hashCode" -> System.identityHashCode(contents);
        case "toString" -> "inventory";
        case "getHolder" -> holder;
        case "getLocation" -> location;
        default -> throw new UnsupportedOperationException(method.getName());
      };
    }
  }
}
