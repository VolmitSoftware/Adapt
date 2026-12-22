package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.OwnedPlacementsTest;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityBreakDoorEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Chronos, first ability: Build Memory grows your blasted and burned blocks back and stops mobs. */
class BuildMemoryTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final int LEVEL_ONE_DELAY = 20 * 20 + 1;
  private static final int LEVEL_THREE_DELAY = 6 * 20 + 1;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private FakePlacements placements;
  private OwnedPlacementsTest.MemoryBlockStore store;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "chronos", SkillChronos.class);
    placements = new FakePlacements();
    store = new OwnedPlacementsTest.MemoryBlockStore();
    ports();
  }

  private void ports() {
    AdaptPorts.install(WorldDataPort.class, placements);
    AdaptPorts.install(BlockStorePort.class, store);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    rig.close();
  }

  private FakeLiving mob(String type) {
    return rig.bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(rig.bench.world, 3.5D, Y, 6.5D)));
  }

  private EntityExplodeEvent blast(FakeEntity source, BlockRef... blocks) {
    return rig.bench.adapt.post(new EntityExplodeEvent(source, blocks[0].location(), new ArrayList<>(List.of(blocks)), 1F));
  }

  private FakePlayer other() {
    return rig.bench.platform.player("Griefer", 3.5D, Y, 6.5D);
  }

  @Test
  void aCreeperBlastRestoresYourBlocksWithNoDrops() {
    rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");

    EntityExplodeEvent blast = blast(mob("creeper"), wall);

    assertThat(blast.blocks()).isEmpty();
    assertThat(wall.isAir()).isTrue();
    assertThat(rig.bench.world.items()).isEmpty();
    rig.bench.advance(LEVEL_ONE_DELAY - 2);
    assertThat(wall.isAir()).isTrue();
    rig.bench.advance(2);
    assertThat(wall.type()).isEqualTo(STONE);
  }

  @Test
  void theTopLevelRestoresInSixSeconds() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");

    blast(mob("creeper"), wall);
    rig.bench.advance(LEVEL_THREE_DELAY);

    assertThat(wall.type()).isEqualTo(STONE);
  }

  @Test
  void anEndermanCannotLiftYourBlock() {
    rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");
    BlockRef natural = rig.block(4, Y, 3, "stone");

    EntityChangeBlockEvent lift = rig.bench.adapt.post(new EntityChangeBlockEvent(mob("enderman"), wall, FakeBlockState.of("air")));
    EntityChangeBlockEvent wild = rig.bench.adapt.post(new EntityChangeBlockEvent(mob("enderman"), natural, FakeBlockState.of("air")));

    assertThat(lift.isCancelled()).isTrue();
    assertThat(wild.isCancelled()).isFalse();
  }

  @Test
  void aZombieCannotBreakYourDoorAndNoDoorDrops() {
    rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    BlockRef door = rig.place(3, Y, 3, "oak_door");

    EntityBreakDoorEvent broken = rig.bench.adapt.post(new EntityBreakDoorEvent(mob("zombie"), door));

    assertThat(broken.isCancelled()).isTrue();
    assertThat(door.type()).isEqualTo(Id.minecraft("oak_door"));
    assertThat(rig.bench.world.items()).isEmpty();
  }

  @Test
  void tntAnotherPlayerLitIsNotRestored() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");
    FakeEntity tnt = rig.bench.world.add(new FakeEntity(Id.minecraft("tnt"), new Loc(rig.bench.world, 3.5D, Y, 5.5D)));
    tnt.setResponsibleEntity(other());

    EntityExplodeEvent raid = blast(tnt, wall);

    assertThat(raid.blocks()).containsExactly(wall);
  }

  @Test
  void aBurnedBlockWaitsForTheFireAndReturnsAtMostTwiceAMinute() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef plank = rig.place(3, Y, 3, "oak_planks");
    BlockRef fire = rig.block(4, Y, 3, "fire");

    burn(plank, fire);
    rig.bench.advance(LEVEL_THREE_DELAY);
    assertThat(plank.isAir()).isTrue();
    fire.setType(Id.minecraft("air"), false);
    rig.bench.advance(21);
    assertThat(plank.type()).isEqualTo(Id.minecraft("oak_planks"));

    burn(plank, fire);
    rig.bench.advance(LEVEL_THREE_DELAY);
    assertThat(plank.type()).isEqualTo(Id.minecraft("oak_planks"));

    burn(plank, fire);
    rig.bench.advance(LEVEL_THREE_DELAY + 40);
    assertThat(plank.isAir()).isTrue();
  }

  private void burn(BlockRef block, BlockRef fire) {
    rig.bench.adapt.post(new BlockBurnEvent(block, fire));
    block.setType(Id.minecraft("air"), false);
  }

  @Test
  void theOwnerRecordSurvivesARestartAndFollowsAPistonMove() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");
    rig.bench.restart();
    ports();

    rig.bench.adapt.post(new BlockPistonEvent(rig.block(2, Y, 3, "piston"), BlockFace.EAST, true, List.of(wall)));
    BlockRef moved = rig.block(4, Y, 3, "stone");
    wall.setType(Id.minecraft("air"), false);
    EntityExplodeEvent blast = blast(mob("creeper"), moved);
    rig.bench.advance(LEVEL_THREE_DELAY);

    assertThat(blast.blocks()).isEmpty();
    assertThat(moved.type()).isEqualTo(STONE);
  }

  @Test
  void aMarkWhoseBlockTypeChangedIsDroppedOnRead() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");
    rig.block(3, Y, 3, "dirt");

    EntityExplodeEvent blast = blast(mob("creeper"), wall);

    assertThat(blast.blocks()).containsExactly(wall);
  }

  @Test
  void thePerEventCapHolds() {
    rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    List<BlockRef> wall = new ArrayList<>();
    for (int x = 0; x < 130; x++) {
      wall.add(rig.place(x, Y + 3, 3, "stone"));
    }

    EntityExplodeEvent blast = blast(mob("creeper"), wall.toArray(new BlockRef[0]));

    assertThat(blast.blocks()).hasSize(2);
    for (BlockRef left : blast.blocks()) {
      left.setType(Id.minecraft("air"), false);
    }
    rig.bench.advance(LEVEL_ONE_DELAY + 2);
    assertThat(rig.bench.placed(STONE, wall)).isEqualTo(128);
  }

  @Test
  void aBlastedChestIsLeftToTheBlastWithItsContents() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef chest = rig.place(3, Y, 3, "chest");
    chest.container().setItem(0, FakeItem.of("diamond"));

    EntityExplodeEvent blast = blast(mob("creeper"), chest);

    assertThat(blast.blocks()).containsExactly(chest);
  }

  @Test
  void aBlockBrokenByAPlayerIsNotRestored() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");

    rig.bench.adapt.post(new BlockBreakEvent(other(), wall, true, 0));
    wall.setType(Id.minecraft("air"), false);
    rig.bench.advance(LEVEL_THREE_DELAY);

    assertThat(wall.isAir()).isTrue();
  }

  @Test
  void aBlockIsNotRestoredWhereYouMayNoLongerBuild() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");

    blast(mob("creeper"), wall);
    rig.bench.platform.protection().deny(true);
    rig.bench.advance(LEVEL_THREE_DELAY);

    assertThat(wall.isAir()).isTrue();
  }
}
