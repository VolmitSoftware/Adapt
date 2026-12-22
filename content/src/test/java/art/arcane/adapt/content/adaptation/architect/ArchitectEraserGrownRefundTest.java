package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.world.BlockSlice;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Mason's Eraser on a grown stamp block returns what growing it cost, never the block. */
class ArchitectEraserGrownRefundTest {
  private static final int Y = 44;
  private static final Id SAPLING = Id.minecraft("oak_sapling");
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Builder", 0.5D, Y + 1D, 3.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new MemoryBlockStore());
    AdaptPlayer profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    profile.getData().getSkillLine("architect").setAdaptation((Adaptation<?>) registry.getAdaptation(ArchitectDemolition.ID), 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aGrownBlockReturnsItsPaymentAndNotItself() {
    world.set(0, Y - 1, 0, "grass_block");
    world.set(new BlockPos(0, Y, 0), new FakeBlockState(SAPLING));
    BlockRef spot = world.blockAt(0, Y, 0);
    FakeItem sapling = new FakeItem(SAPLING, 1);
    player.holding(sapling);
    adapt.post(new BlockPlaceEvent(player, spot, FakeBlockState.of("air"), world.blockAt(0, Y - 1, 0), sapling.copy(),
        Hand.MAIN_HAND));
    player.holding(FakeItem.empty());
    GrownLedger.recordBuild(spot, player.uuid(), Skyhook.ID, List.of(new FakeItem(BONE_MEAL, 1)));

    adapt.post(new BlockBreakEvent(player, spot, true, 0));
    platform.scheduler().advance(2);

    assertThat(count(BONE_MEAL)).isOne();
    assertThat(count(SAPLING)).isZero();
    assertThat(GrownLedger.build(spot)).isNull();
  }

  private int count(Id type) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  /** Keeps slice values in memory, enough for the block ledger. */
  private static final class MemoryBlockStore implements BlockStorePort {
    private final Map<Key, Object> values = new ConcurrentHashMap<>();

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(WorldRef world, int x, int y, int z, BlockSlice<T> slice) {
      return (T) values.get(new Key(world.uid(), x, y, z, slice.id()));
    }

    @Override
    public <T> void set(WorldRef world, int x, int y, int z, BlockSlice<T> slice, T value) {
      if (value == null) {
        remove(world, x, y, z, slice);
        return;
      }
      values.put(new Key(world.uid(), x, y, z, slice.id()), value);
    }

    @Override
    public <T> void remove(WorldRef world, int x, int y, int z, BlockSlice<T> slice) {
      values.remove(new Key(world.uid(), x, y, z, slice.id()));
    }

    @Override
    public <T> void iterateChunk(WorldRef world, int chunkX, int chunkZ, BlockSlice<T> slice, Visitor<T> visitor) {
    }

    @Override
    public boolean savePlate(WorldRef world, int x, int z) {
      return true;
    }

    private record Key(UUID world, int x, int y, int z, Id slice) {
    }
  }
}
