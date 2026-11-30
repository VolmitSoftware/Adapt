package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Excavation, second ability: Sand Bash blinds what a bash onto sand strikes. */
class SandBashTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "excavation", SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id BLINDNESS = Id.minecraft("blindness");

  @Test
  void aBashOntoSandBlindsTheTargetAndItsNeighbours() {
    shield.ability(AbilitySlot.SECOND, 1, SandBash.class);
    ground("sand");
    FakeLiving target = shield.zombie(0.5D, 2D);
    FakeLiving beside = shield.zombie(1.5D, 2.5D);

    shield.bash(target, 4D);

    assertThat(target.effect(BLINDNESS).durationTicks()).isEqualTo(20);
    assertThat(beside.hasEffect(BLINDNESS)).isTrue();
    assertThat(shield.bench.player.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void theTopLevelBlindsForThreeSeconds() {
    shield.ability(AbilitySlot.SECOND, 3, SandBash.class);
    ground("gravel");
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(target.effect(BLINDNESS).durationTicks()).isEqualTo(60);
  }

  @Test
  void aBashOntoStoneThrowsNoCloud() {
    shield.ability(AbilitySlot.SECOND, 3, SandBash.class);
    ground("stone");
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(target.hasEffect(BLINDNESS)).isFalse();
  }

  private void ground(String block) {
    shield.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 2), FakeBlockState.of(block));
  }
}
