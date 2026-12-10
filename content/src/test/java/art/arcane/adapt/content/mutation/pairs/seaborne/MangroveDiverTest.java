package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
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

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Axes, third ability: Mangrove Diver sends wood cut underwater to your inventory. */
class MangroveDiverTest {
  /** Roots, not a log, so Axes' own drop catch leaves them to Mangrove Diver. */
  private static final Id ROOTS = Id.minecraft("mangrove_roots");

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void woodCutUnderwaterLandsInYourInventory() {
    sea.ability(AbilitySlot.THIRD, 1, MangroveDiver.class);
    sea.inWater(false);

    assertThat(chop()).isTrue();

    assertThat(sea.bench.player.inventory().contains(ROOTS, 1)).isTrue();
    assertThat(sea.bench.count(ROOTS)).isEqualTo(1);
  }

  @Test
  void woodCutOnLandPaysOnlyTheBlockItself() {
    sea.ability(AbilitySlot.THIRD, 3, MangroveDiver.class);

    assertThat(chop()).isTrue();

    assertThat(sea.bench.count(ROOTS)).isEqualTo(1);
  }

  @Test
  void aBreakCancelledAfterAdaptKeepsTheBlockAndGivesNothing() {
    sea.ability(AbilitySlot.THIRD, 3, MangroveDiver.class);
    sea.inWater(false);
    sea.bench.adapt.bus().register(this, BlockBreakEvent.class, EventPriority.HIGHEST, false,
        (BlockBreakEvent e) -> e.setCancelled(true));

    assertThat(chop()).isFalse();
    assertThat(chop()).isFalse();

    assertThat(sea.bench.world.blockAt(1, SignatureBench.Y, 0).type()).isEqualTo(ROOTS);
    assertThat(sea.bench.count(ROOTS)).isZero();
  }

  private boolean chop() {
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_axe", 250));
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("mangrove_roots"));
    BlockRef roots = sea.bench.world.blockAt(pos);
    return sea.bench.platform.protection().attemptBreak(sea.bench.player, roots);
  }
}
