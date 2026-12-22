package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GolemHandleHomeTest {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000c2a1");
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-00000000c2a2");

  private final FakeGolemPlatform platform = new FakeGolemPlatform();
  private final WorldRef world = mock(WorldRef.class);
  private final Adaptation<?> policy = mock(Adaptation.class);
  private GolemHandle handle;

  @BeforeEach
  void setUp() {
    lenient().when(world.uid()).thenReturn(WORLD);
    MobRef body = GolemTestEntities.golem(GolemBody.IRON);
    lenient().when(body.world()).thenReturn(world);
    lenient().when(body.location()).thenReturn(new Loc(world, 0, 64, 0));
    lenient().when(body.isValid()).thenReturn(true);
    PlayerRef owner = mock(PlayerRef.class);
    platform.players.put(OWNER, owner);
    platform.bindingPolicy = policy;
    lenient().when(policy.canAccessChest(any(PlayerRef.class), any(Loc.class))).thenReturn(true);
    handle = new GolemHandle(body, GolemState.create(new GolemState.Seed(UUID.randomUUID(), OWNER, GolemBody.IRON, GolemCoreType.BLANK,
        GolemAnchor.of(WORLD, 0, 64, 0))), platform);
  }

  @Test
  void modeReadsTheState() {
    handle.setMode(GolemMode.FOLLOW);

    assertThat(handle.mode()).isEqualTo(GolemMode.FOLLOW);
  }

  @Test
  void homeChestMovesItemsInAndOut() {
    InventoryRef chest = chestAt(3, 64, 0);
    ItemRef cobble = mock(ItemRef.class);
    ItemRef copy = mock(ItemRef.class);
    ItemRef rest = mock(ItemRef.class);
    when(cobble.amount()).thenReturn(10);
    when(cobble.copy()).thenReturn(copy);
    when(rest.amount()).thenReturn(4);
    when(chest.addItem(copy)).thenReturn(List.of(rest));
    when(chest.removeItem(Id.minecraft("cobblestone"), 5)).thenReturn(3);

    assertThat(handle.homeInventory()).isNull();
    assertThat(handle.depositHome(List.of(cobble))).isZero();

    handle.setHomeChest(GolemAnchor.of(WORLD, 3, 64, 0));

    assertThat(handle.homeInventory()).isSameAs(chest);
    assertThat(handle.depositHome(List.of(cobble))).isEqualTo(6);
    assertThat(handle.takeHome(Id.minecraft("cobblestone"), 5)).isEqualTo(3);
  }

  @Test
  void homeChestIsRefusedWhenTheOwnerMayNotOpenIt() {
    chestAt(3, 64, 0);
    handle.setHomeChest(GolemAnchor.of(WORLD, 3, 64, 0));
    when(policy.canAccessChest(any(PlayerRef.class), any(Loc.class))).thenReturn(false);

    assertThat(handle.homeInventory()).isNull();
  }

  @Test
  void nearestNodePicksTheClosestOwnedContainer() {
    InventoryRef near = chestAt(2, 64, 0);
    InventoryRef far = chestAt(6, 64, 0);
    InventoryRef foreign = chestAt(1, 64, 0);
    node(2, OWNER);
    node(6, OWNER);
    node(1, UUID.randomUUID());

    assertThat(handle.nearestNode(10D)).isSameAs(near);
    assertThat(handle.nearestNode(1.5D)).isNull();
    assertThat(far).isNotSameAs(foreign);
  }

  private void node(int x, UUID owner) {
    platform.nodes.put(new NodeKey(WORLD, x, 64, 0, BlockFace.UP), NodeRecord.builder(owner, NodeType.DEPOSIT, BlockFace.UP).build());
  }

  private InventoryRef chestAt(int x, int y, int z) {
    InventoryRef inventory = mock(InventoryRef.class);
    BlockRef block = mock(BlockRef.class);
    lenient().when(block.container()).thenReturn(inventory);
    lenient().when(world.blockAt(x, y, z)).thenReturn(block);
    return inventory;
  }
}
