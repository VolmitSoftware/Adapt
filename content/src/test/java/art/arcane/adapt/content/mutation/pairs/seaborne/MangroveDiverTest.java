package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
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

    BlockBreakEvent cut = chop();

    assertThat(cut.dropItems()).isFalse();
    assertThat(sea.bench.count(Id.minecraft("mangrove_log"))).isEqualTo(1);
  }

  @Test
  void woodCutOnLandDropsAsUsual() {
    sea.ability(AbilitySlot.THIRD, 3, MangroveDiver.class);

    assertThat(chop().dropItems()).isTrue();
  }

  private BlockBreakEvent chop() {
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_axe", 250));
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("mangrove_log"));
    return sea.bench.breakBlock(sea.bench.world.blockAt(pos));
  }
}
