package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Architect leading Kinetics, third ability: Braced Block braces the placed blocks around a landed smash. */
class BracedBlockTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "kinetics", SkillKinetics.class);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    zombie = rig.zombie(0.5D, Y, 2.5D);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  /** A stamped block set without a place event, as one placed before the ability was learned. */
  private BlockRef built(int x, int z) {
    rig.bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of("oak_planks"));
    BlockRef block = rig.bench.world.blockAt(x, Y, z);
    XpProvenance.recordPlacement(block, null);
    return block;
  }

  private BlockRef natural(int x, int z) {
    rig.bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of("stone"));
    return rig.bench.world.blockAt(x, Y, z);
  }

  private void smash(boolean lands) {
    rig.bench.player.holding(FakeItem.of("mace"));
    rig.bench.adapt.post(new EntityAttemptSmashAttackEvent(rig.bench.player, zombie, FakeItem.of("mace"), lands, UseResult.DEFAULT));
  }

  private List<BlockRef> blast(BlockRef... blocks) {
    List<BlockRef> blasted = new ArrayList<>(List.of(blocks));
    return rig.bench.adapt.post(new EntityExplodeEvent(zombie, blocks[0].location(), blasted, 1F)).blocks();
  }

  private boolean pushed(BlockRef block) {
    BlockRef piston = rig.bench.world.blockAt(block.x() - 1, Y, block.z());
    return !rig.bench.adapt.post(new BlockPistonEvent(piston, BlockFace.EAST, true, List.of(block))).isCancelled();
  }

  @Test
  void aLandedSmashLaunchesEnemiesOffBuiltFloors() {
    rig.learn(AbilitySlot.THIRD, 3, BracedBlock.class);
        rig.block(0, Y - 1, 2, "stone");
        XpProvenance.recordPlacement(rig.bench.world.blockAt(0, Y - 1, 2), null);
        smash(false);
        rig.bench.advance(2);
        assertThat(zombie.velocity().y()).isZero();
        smash(true);
        rig.bench.advance(2);
        assertThat(zombie.velocity().y()).isGreaterThan(0.9D);
  }

  @Test
  void aLandedSmashBracesBlocksBuiltBeforeAndTheBlastSparesThem() {
    rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
    BlockRef wall = built(2, 0);

    smash(true);

    assertThat(blast(wall)).isEmpty();
  }

  @Test
  void naturalBlocksInRangeAndBuiltBlocksBeyondItAreNotBraced() {
    rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
    BlockRef stone = natural(1, 0);
    BlockRef far = built(5, 0);

    smash(true);

    assertThat(blast(stone, far)).containsExactly(stone, far);
  }

  @Test
  void aBlockTheBreakProbeDeniesIsNotBraced() {
    rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
    BlockRef wall = built(2, 0);
    rig.bench.platform.protection().deny(true);

    smash(true);
    rig.bench.platform.protection().deny(false);

    assertThat(blast(wall)).containsExactly(wall);
  }

  @Test
  void aBlockPlacedWhereABracedOneStoodIsNotBraced() {
    rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
    BlockRef own = rig.place(2, Y, 0, "oak_planks");
    XpProvenance.recordPlacement(own, null);
    smash(true);
    assertThat(pushed(own)).isFalse();

    BlockRef fresh = rig.place(2, Y, 0, "oak_planks");

    assertThat(pushed(fresh)).isTrue();
    assertThat(blast(fresh)).containsExactly(fresh);
  }

  @Test
  void onlyABlockTheSmasherPlacedThisSessionStopsAPiston() {
    rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
    BlockRef own = rig.place(2, Y, 0, "oak_planks");
    XpProvenance.recordPlacement(own, null);
    BlockRef older = built(-2, 0);

    smash(true);

    assertThat(pushed(own)).isFalse();
    assertThat(pushed(older)).isTrue();
    assertThat(blast(older)).isEmpty();
  }

  @Test
  void theBraceExpires() {
    BracedBlock braced = rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
    braced.getConfig().bracedMillisByLevel = new long[]{-1L, -1L, -1L};
    BlockRef wall = built(2, 0);

    smash(true);

    assertThat(blast(wall)).containsExactly(wall);
  }

  @Test
  void aSmashThatDoesNotLandBracesNothing() {
    rig.learn(AbilitySlot.THIRD, 3, BracedBlock.class);
    BlockRef wall = built(2, 0);

    smash(false);

    assertThat(blast(wall)).containsExactly(wall);
  }

  @Test
  void offTheAreaThreadNothingIsBraced() throws InterruptedException {
    rig.learn(AbilitySlot.THIRD, 3, BracedBlock.class);
    BlockRef wall = built(2, 0);

    Thread other = new Thread(() -> smash(true));
    other.start();
    other.join();

    assertThat(blast(wall)).containsExactly(wall);
  }

  @Test
  void atMostBlocksByLevelAreBracedNearestFirst() {
    rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
    List<BlockRef> near = new ArrayList<>();
    for (int z = -2; z <= 1; z++) {
      near.add(built(1, z));
    }
    BlockRef farther = built(3, 0);

    smash(true);

    List<BlockRef> all = new ArrayList<>(near);
    all.add(farther);
    assertThat(blast(all.toArray(new BlockRef[0]))).containsExactly(farther);
  }

  @Test
  void withoutASmashBlocksAreNotBraced() {
    rig.learn(AbilitySlot.THIRD, 3, BracedBlock.class);
    BlockRef wall = rig.place(3, Y, 3, "stone");
    XpProvenance.recordPlacement(wall, null);

    assertThat(blast(wall)).containsExactly(wall);
  }

  @Test
  void eachStrapAnchorClampsOnATickPerBlockOfDistanceWithItsOpenFaces() {
    try (RecordingAnchors anchors = new RecordingAnchors()) {
      rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
      BlockRef wall = built(2, 0);
      int delay = BracedBlock.delay(wall, rig.bench.player.location());

      smash(true);
      rig.bench.advance(delay - 1);
      assertThat(anchors.live()).isEmpty();
      rig.bench.advance(2);

      assertThat(anchors.live()).hasSize(1);
      RecordingAnchors.Placed strap = anchors.live().get(0);
      assertThat(strap.key()).isEqualTo("2:" + Y + ":0");
      assertThat(strap.args.integer("faces", 0)).isEqualTo(ArchitectPlain.openFaces(wall));
      assertThat(strap.args.integer("faces", 0) & 1).isEqualTo(1);
    }
  }

  @Test
  void miningABracedBlockTakesItsStrapsAndItsBrace() {
    try (RecordingAnchors anchors = new RecordingAnchors()) {
      rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
      BlockRef wall = built(2, 0);
      smash(true);
      rig.bench.advance(4);
      assertThat(anchors.live()).hasSize(1);

      rig.bench.breakBlock(wall);

      assertThat(anchors.live()).isEmpty();
      assertThat(blast(wall)).containsExactly(wall);
    }
  }

  @Test
  void anIronBandLiesFlatAcrossEachFace() {
    Transform top = BracedBlock.band(BlockFace.UP);
    Transform east = BracedBlock.band(BlockFace.EAST);

    assertThat(top.scale()).isEqualTo(new Vec3(1D, 0.02D, 0.08D));
    assertThat(top.translation().y() + top.scale().y() * 0.5D).isCloseTo(0.51D, within(1.0E-9D));
    assertThat(east.scale()).isEqualTo(new Vec3(0.02D, 0.08D, 1D));
    assertThat(east.translation().x() + east.scale().x() * 0.5D).isCloseTo(0.51D, within(1.0E-9D));
  }
}
