package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Kinetics, third ability: Vein Burst throws mobs away from the last ore of a vein. */
class VeinBurstTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillKinetics.class));
    bench.kit.mutate("pickaxe", "kinetics");
    PickaxeKit.pickaxe(bench);
    bench.world.set(0, 60, 4, "iron_ore");
    zombie = MutationKit.zombie(bench.world, 0.5D, 60D, 5.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theLastVeinOreThrowsTheMobAway() {
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.THIRD, 1);

    PickaxeKit.veinBreak(bench, bench.world.blockAt(0, 60, 4), 0);
    bench.advance(2);

    assertThat(zombie.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void withoutTheAbilityTheMobStays() {

    PickaxeKit.veinBreak(bench, bench.world.blockAt(0, 60, 4), 0);
    bench.advance(2);

    assertThat(zombie.velocity().lengthSquared()).isZero();
  }
}
