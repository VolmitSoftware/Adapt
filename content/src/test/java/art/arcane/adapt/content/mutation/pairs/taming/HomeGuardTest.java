package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockSlice;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.taming.TamePetRoles;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/** Taming leading Architect, second ability: a spot guard saves its owner's placed blocks from explosions. */
class HomeGuardTest {
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final int Y = 61;
  private static final int SETTLED = 90;

  @TempDir
  Path data;

  private PetBench pets;
  private FakeWorld world;
  private PetMob wolf;
  private PetMob creeper;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillArchitect.class, "architect", AbilitySlot.SECOND);
    world = pets.bench.world;
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new MemoryBlockStore());
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 2);
    pets.upgrade("architect", MasterBuilder.class, 1);
    wolf = pets.wolf(0.5D, 0.5D);
    wolf.setCustomName("Rex", true);
    TamePetRoles.assign(wolf, TamePetRoles.Role.GUARD_SPOT, new Loc(world, 0D, Y, 0D));
    creeper = pets.enemy("creeper", 10.5D, 0.5D);
    enlist();
  }

  @AfterEach
  void stop() {
    pets.close();
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
  }

  @Test
  void theOwnersBlocksLeaveTheBlastAndAreRebuilt() {
    BlockRef low = placed(10, Y, 0, PLANKS, pets.player);
    BlockRef high = placed(10, Y + 1, 0, PLANKS, pets.player);

    List<BlockRef> blast = explode(10, low, high);

    assertThat(blast).isEmpty();
    assertThat(low.isAir()).isTrue();
    pets.bench.advance(SETTLED);
    assertThat(low.type()).isEqualTo(PLANKS);
    assertThat(high.type()).isEqualTo(PLANKS);
  }

  @Test
  void containersAndSignsStayWholeAndOutOfTheBlast() {
    BlockRef chest = placed(10, Y, 0, Id.minecraft("chest"), pets.player);
    world.blockEntity(new BlockPos(10, Y, 0));

    List<BlockRef> blast = explode(10, chest);

    assertThat(blast).isEmpty();
    assertThat(chest.type()).isEqualTo(Id.minecraft("chest"));
  }

  @Test
  void bothHalvesOfADoorComeBack() {
    world.set(new BlockPos(10, Y, 0), new FakeBlockState(Id.minecraft("oak_door"), Map.of("half", "lower")));
    world.set(new BlockPos(10, Y + 1, 0), new FakeBlockState(Id.minecraft("oak_door"), Map.of("half", "upper")));
    BlockRef lower = world.blockAt(10, Y, 0);
    BlockRef upper = world.blockAt(10, Y + 1, 0);
    XpProvenance.recordPlacement(lower, pets.player);

    List<BlockRef> blast = explode(10, lower);

    assertThat(blast).isEmpty();
    assertThat(upper.isAir()).isTrue();
    pets.bench.advance(SETTLED);
    assertThat(lower.state().property("half")).isEqualTo("lower");
    assertThat(upper.state().property("half")).isEqualTo("upper");
  }

  @Test
  void blocksSomeoneElsePlacedAreLeftToTheBlast() {
    FakePlayer stranger = pets.bench.platform.player("Stranger", 20.5D, 61D, 20.5D);
    BlockRef theirs = placed(10, Y, 0, PLANKS, stranger);
    BlockRef wild = world.blockAt(11, Y, 0);
    world.set(new BlockPos(11, Y, 0), FakeBlockState.of("stone"));

    List<BlockRef> blast = explode(10, theirs, wild);

    assertThat(blast).containsExactly(theirs, wild);
  }

  @Test
  void aBlastThroughNaturalTerrainSkipsTheGuardSearch() {
    PetMob bystander = world.add(spy(new PetMob(Id.minecraft("cow"), new Loc(world, 5D, Y, 0D))));
    world.set(10, Y, 0, "stone");
    BlockRef natural = world.blockAt(10, Y, 0);
    List<BlockRef> blocks = new ArrayList<>(List.of(natural));

    pets.handler(HomeGuard.class).blast(natural.location(), blocks);

    assertThat(blocks).containsExactly(natural);
    verify(bystander, never()).location();
  }

  @Test
  void anUnownedFirstBlockDoesNotHidePlacedBlocksLaterInTheBlast() {
    BlockRef natural = world.set(9, Y, 0, "stone").blockAt(9, Y, 0);
    BlockRef placed = placed(10, Y, 0, PLANKS, pets.player);

    assertThat(explode(10, natural, placed)).containsExactly(natural);
    pets.bench.advance(SETTLED);
    assertThat(placed.type()).isEqualTo(PLANKS);
  }

  @Test
  void whereTheOwnerMayNotBuildTheBlockIsLeftToTheBlast() {
    BlockRef low = placed(10, Y, 0, PLANKS, pets.player);
    pets.bench.platform.protection().deny(true);

    assertThat(explode(10, low)).containsExactly(low);
  }

  @Test
  void aDeadGuardSavesNothing() {
    BlockRef low = placed(10, Y, 0, PLANKS, pets.player);
    wolf.setDead(true);

    assertThat(explode(10, low)).containsExactly(low);
  }

  @Test
  void theGuardRadiusWidensWithLevel() {
    BlockRef far = placed(28, Y, 0, PLANKS, pets.player);
    assertThat(explode(28, far)).containsExactly(far);

    pets.bench.kit.learn("taming", "architect", AbilitySlot.SECOND, 2);
    enlist();

    assertThat(explode(28, far)).isEmpty();
  }

  @Test
  void eachSpotRebuildsAtMostItsBudgetInAWindow() {
    List<BlockRef> wall = new ArrayList<>();
    for (int x = 6; x <= 15; x++) {
      for (int y = Y; y < Y + 30; y++) {
        wall.add(placed(x, y, 4, PLANKS, pets.player));
      }
    }

    List<BlockRef> blast = explode(10, wall.toArray(new BlockRef[0]));

    assertThat(blast).hasSize(300 - 256);
  }

  @Test
  void blocksLostWhileTheOwnerIsAwayComeBackWhenTheyReturn() {
    BlockRef low = placed(10, Y, 0, PLANKS, pets.player);
    pets.player.setOnline(false);

    assertThat(explode(10, low)).isEmpty();
    pets.bench.advance(SETTLED);
    assertThat(low.isAir()).isTrue();

    pets.player.setOnline(true);
    pets.bench.adapt.post(new PlayerJoinEvent(pets.player));
    pets.bench.advance(60 + SETTLED);

    assertThat(low.type()).isEqualTo(PLANKS);
  }

  private void enlist() {
    pets.handler(HomeGuard.class).enlist(pets.player);
    pets.bench.advance(1);
  }

  private BlockRef placed(int x, int y, int z, Id type, FakePlayer placer) {
    world.set(new BlockPos(x, y, z), new FakeBlockState(type));
    BlockRef block = world.blockAt(x, y, z);
    XpProvenance.recordPlacement(block, placer);
    return block;
  }

  /** A creeper blast at {@code x} taking {@code blocks}; returns what is left in the blast list. */
  private List<BlockRef> explode(int x, BlockRef... blocks) {
    return pets.bench.adapt.post(new EntityExplodeEvent(creeper, new Loc(world, x + 0.5D, Y, 0.5D), List.of(blocks), 1F))
        .blocks();
  }

  /** Keeps slice values in memory, enough for the placement ledger. */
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
