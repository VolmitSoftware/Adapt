package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Hunter, third ability: Pit Trap slows a mob whose floor you mine out. */
class PitTrapTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillHunter.class));
    bench.kit.mutate("pickaxe", "hunter");
    PickaxeKit.pickaxe(bench);
    bench.world.set(0, 60, 3, "stone").set(2, 60, 3, "stone");
    zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 3.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void miningUnderTheMobSlowsIt() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 1);

    bench.breakBlock(bench.world.blockAt(0, 60, 3));

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void miningBesideTheMobLeavesIt() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.blockAt(2, 60, 3));

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }
}
