package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Pickaxe, third ability: Hidey Hole veils you in a hole you just mined. */
class HideyHoleTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void crouchingInAFreshHoleVeilsYouAtOnce() {
    bench.ability("stealth", "pickaxe", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "pickaxe", AbilitySlot.THIRD, HideyHole.class)).isNotNull();
    dig();
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void anOpenSpotDoesNotHide() {
    bench.ability("stealth", "pickaxe", AbilitySlot.THIRD, 3);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(PairTests.veiled(bench)).isFalse();
  }

  private void dig() {
    for (int y = 0; y <= 1; y++) {
      BlockPos pos = new BlockPos(0, SignatureBench.Y + y, 0);
      bench.world.set(pos, FakeBlockState.of("stone"));
      bench.breakBlock(bench.world.blockAt(pos));
      bench.world.set(pos, FakeBlockState.of("air"));
      bench.world.set(1, SignatureBench.Y + y, 0, "stone");
      bench.world.set(-1, SignatureBench.Y + y, 0, "stone");
      bench.world.set(0, SignatureBench.Y + y, 1, "stone");
      bench.world.set(0, SignatureBench.Y + y, -1, "stone");
    }
  }
}
