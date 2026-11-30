package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Architect, second ability: Lifted Traps takes sensed traps back as items, a few per sneak. */
class LiftedTrapsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void twoPlatesComeBackPerSneakAtTheFirstLevel() {
    bench.ability("stealth", "architect", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "architect", AbilitySlot.SECOND, LiftedTraps.class)).isNotNull();
    bench.player.setSneaking(true);

    assertThat(mine(2).isCancelled()).isTrue();
    assertThat(mine(3).isCancelled()).isTrue();
    assertThat(mine(4).isCancelled()).as("third trap").isFalse();
    assertThat(bench.player.inventory().contains(Id.minecraft("stone_pressure_plate"), 2)).isTrue();
  }

  @Test
  void standingBreaksTheTrapAsUsual() {
    bench.ability("stealth", "architect", AbilitySlot.SECOND, 3);

    assertThat(mine(2).isCancelled()).isFalse();
  }

  private BlockBreakEvent mine(int x) {
    BlockPos pos = new BlockPos(x, SignatureBench.Y, 0);
    bench.world.set(pos, FakeBlockState.of("stone_pressure_plate"));
    return bench.breakBlock(bench.world.blockAt(pos));
  }
}
