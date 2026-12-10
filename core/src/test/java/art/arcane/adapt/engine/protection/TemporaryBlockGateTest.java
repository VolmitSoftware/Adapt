package art.arcane.adapt.engine.protection;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A block an ability holds for a while cannot be broken, probed or removed by anything Adapt does for a player,
 * mining it by hand drops nothing, and pistons, explosions and mobs cannot move or take it.
 */
class TemporaryBlockGateTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private BlockRef glass;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of());
    ((FakeWorld) player.world()).set(1, 61, 0, "tinted_glass");
    glass = player.world().blockAt(1, 61, 0);
    TemporaryBlocks.hold(glass);
  }

  @AfterEach
  void stop() {
    TemporaryBlocks.release(glass);
    adapt.close();
  }

  @Test
  void everyBreakPathRefusesAHeldBlock() {
    assertThat(ProtectionProbes.attemptBlockBreak(player, glass)).isFalse();
    assertThat(ProtectionProbes.attemptBlockBreakProbe(player, glass)).isFalse();
    assertThat(ProtectionProbes.callBlockBreak(player, glass)).isFalse();
    assertThat(ProtectionProbes.callRemove(player, glass)).isFalse();
    assertThat(BonusBreaks.breakBlock(player, glass, 0)).isFalse();
    assertThat(AdaptCore.platform().protection().allows(player, ProtectionCheck.BLOCK_BREAK, glass.location(), null))
        .isFalse();
    assertThat(AdaptCore.platform().protection().attemptBreak(player, glass)).isFalse();

    assertThat(glass.type()).isEqualTo(Id.minecraft("tinted_glass"));
    assertThat(platform.protection().broken()).isEmpty();
  }

  @Test
  void aHeldBlockMinedByHandDropsNothing() {
    BlockBreakEvent mined = AdaptCore.get().getBus().post(new BlockBreakEvent(player, glass, true, 3));

    assertThat(mined.dropItems()).isFalse();
    assertThat(mined.experience()).isZero();
  }

  @Test
  void anOrdinaryBlockMinedByHandKeepsItsDrops() {
    ((FakeWorld) player.world()).set(2, 61, 0, "stone");

    BlockBreakEvent mined = AdaptCore.get().getBus()
        .post(new BlockBreakEvent(player, player.world().blockAt(2, 61, 0), true, 3));

    assertThat(mined.dropItems()).isTrue();
    assertThat(mined.experience()).isEqualTo(3);
  }

  @Test
  void aReleasedBlockBreaksAgain() {
    TemporaryBlocks.release(glass);

    assertThat(ProtectionProbes.attemptBlockBreakProbe(player, glass)).isTrue();
    assertThat(ProtectionProbes.attemptBlockBreak(player, glass)).isTrue();
    assertThat(glass.isAir()).isTrue();
  }

  @Test
  void placingAtAHeldBlockIsStillAskedNormally() {
    assertThat(AdaptCore.platform().protection().allows(player, ProtectionCheck.BLOCK_PLACE, glass.location(), null))
        .isTrue();
  }

  @Test
  void aPistonCannotMoveAHeldBlock() {
    ((FakeWorld) player.world()).set(2, 61, 0, "stone");
    BlockRef piston = player.world().blockAt(0, 61, 0);

    BlockPistonEvent pushed = AdaptCore.get().getBus().post(new BlockPistonEvent(piston, BlockFace.EAST, true,
        new ArrayList<>(List.of(glass, player.world().blockAt(2, 61, 0)))));

    assertThat(pushed.isCancelled()).isTrue();
  }

  @Test
  void aPistonMovingOnlyOrdinaryBlocksGoesAhead() {
    ((FakeWorld) player.world()).set(2, 61, 0, "stone");

    BlockPistonEvent pushed = AdaptCore.get().getBus().post(new BlockPistonEvent(player.world().blockAt(3, 61, 0),
        BlockFace.WEST, true, new ArrayList<>(List.of(player.world().blockAt(2, 61, 0)))));

    assertThat(pushed.isCancelled()).isFalse();
  }

  @Test
  void explosionsSpareAHeldBlockAndTakeTheRest() {
    ((FakeWorld) player.world()).set(2, 61, 0, "stone");
    BlockRef stone = player.world().blockAt(2, 61, 0);

    EntityExplodeEvent creeper = AdaptCore.get().getBus().post(new EntityExplodeEvent(player, glass.location(),
        new ArrayList<>(List.of(glass, stone)), 1F));
    BlockExplodeEvent bed = AdaptCore.get().getBus().post(new BlockExplodeEvent(stone, FakeBlockState.of("red_bed"),
        new ArrayList<>(List.of(glass, stone)), 1F));

    assertThat(creeper.blocks()).containsExactly(stone);
    assertThat(bed.blocks()).containsExactly(stone);
  }

  @Test
  void aMobCannotTakeAHeldBlock() {
    EntityChangeBlockEvent taken = AdaptCore.get().getBus()
        .post(new EntityChangeBlockEvent(player, glass, FakeBlockState.of("air")));

    assertThat(taken.isCancelled()).isTrue();
  }
}
