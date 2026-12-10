package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Axes, third ability: Tree Taglock fells a tagged tree into the inventory when the pearl is thrown. */
class TreeTaglockTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final Id OAK_LOG = Id.minecraft("oak_log");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void throwingTheTaggedPearlFellsTheWholeTrunkIntoTheInventory() {
    bench.ability("rift", "axes", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "axes", AbilitySlot.THIRD, TreeTaglock.class)).isNotNull();
    BlockRef base = trunk(6, 5);

    assertThat(tag(base).isCancelled()).isTrue();
    PlayerInteractEvent toss = toss();

    assertThat(toss.useItem()).isEqualTo(UseResult.DENY);
    assertThat(bench.count(OAK_LOG)).isEqualTo(5);
    assertThat(base.isAir()).isTrue();
    assertThat(bench.count(PEARL)).isZero();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theFirstLevelStopsAtThirtyTwoLogs() {
    bench.ability("rift", "axes", AbilitySlot.THIRD, 1);
    tag(trunk(6, 40));

    toss();

    assertThat(bench.count(OAK_LOG)).isEqualTo(32);
  }

  @Test
  void theTopLevelFellsPastThirtyTwoLogs() {
    bench.ability("rift", "axes", AbilitySlot.THIRD, 3);
    tag(trunk(6, 40));

    toss();

    assertThat(bench.count(OAK_LOG)).isGreaterThan(32);
  }

  @Test
  void aSecondTreeWaitsForTheCooldown() {
    bench.ability("rift", "axes", AbilitySlot.THIRD, 3);
    tag(trunk(6, 3));
    toss();
    BlockRef second = trunk(-6, 3);
    tag(second);

    toss();

    assertThat(second.type()).isEqualTo(OAK_LOG);
    assertThat(bench.count(PEARL)).isEqualTo(1);
  }

  @Test
  void aPlainLeftClickWithoutSneakingTagsNothing() {
    bench.ability("rift", "axes", AbilitySlot.THIRD, 3);
    BlockRef base = trunk(6, 3);
    bench.player.holding(new FakeItem(PEARL, 1));

    PlayerInteractEvent click = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), base, BlockFace.NORTH, null, null, null));

    assertThat(click.isCancelled()).isFalse();
    toss();
    assertThat(base.type()).isEqualTo(OAK_LOG);
  }

  private BlockRef trunk(int z, int height) {
    for (int y = 0; y < height; y++) {
      bench.world.set(new BlockPos(0, SignatureBench.Y + y, z), FakeBlockState.of("oak_log"));
    }
    return bench.world.blockAt(0, SignatureBench.Y, z);
  }

  private PlayerInteractEvent tag(BlockRef block) {
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(PEARL, 1));
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.NORTH, null, null, null));
  }

  private PlayerInteractEvent toss() {
    bench.player.setSneaking(false);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
