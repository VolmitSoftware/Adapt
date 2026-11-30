package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Axes, third ability: Death Swing turns the first axe swing after a save into a healing circle. */
class DeathSwingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAxes.class));
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstAxeSwingAfterASaveCleavesAroundYouAndHeals() {
    bench.ability("tragoul", "axes", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "axes", AbilitySlot.THIRD, DeathSwing.class)).isNotNull();
    bench.upgrade("tragoul", Deathless.class, 1);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2D);
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -1D);
    swing(struck, behind);
    RitesTestKit.lethal(bench);

    double circle = swing(struck, behind);
    assertThat(bench.player.health()).isCloseTo(3D, within(1.0E-9D));
    double plain = swing(struck, behind);

    assertThat(circle - plain).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aSwingWithoutASaveIsAnOrdinarySwing() {
    bench.ability("tragoul", "axes", AbilitySlot.THIRD, 3);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2D);
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -1D);
    swing(struck, behind);

    double first = swing(struck, behind);
    double second = swing(struck, behind);

    assertThat(first).isCloseTo(second, within(1.0E-9D));
  }

  @Test
  void aSwordSwingDoesNotSpendTheWindow() {
    bench.ability("tragoul", "axes", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2D);
    FakeLiving behind = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -1D);
    swing(struck, behind);
    RitesTestKit.lethal(bench);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    swing(struck, behind);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    double circle = swing(struck, behind);
    double plain = swing(struck, behind);

    assertThat(circle - plain).isCloseTo(6D, within(1.0E-9D));
  }

  /**
   * The damage {@code behind} takes from one swing at {@code struck}. Each test swings once first so Globe of Pain's
   * own share is on cooldown and the rest is this ability's.
   */
  private double swing(FakeLiving struck, FakeLiving behind) {
    double before = behind.damageTaken();
    bench.kit.hit(bench.player, struck, 10D, false);
    bench.advance(1);
    return behind.damageTaken() - before;
  }
}
