package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillNether;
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

class SlagBurstTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;
  private FakeLiving victim;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillNether.class));
    bench = axes.bench;
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    victim = MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theSameFullyShreddedKillOnlyScorchesNearbyCreaturesOnce() {
    bench.ability("axes", "nether", AbilitySlot.THIRD, 1);
    bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving near = MutationKit.zombie(bench.world, 1.5D, 61D, 2.5D);
    FakeLiving far = MutationKit.zombie(bench.world, 6.5D, 61D, 2.5D);
    AxesKit.addSunder(bench.player, victim, AxesKit.sunderCap(bench.player));
    assertThat(SlagBurst.fullShred(bench.player, victim)).isTrue();

    axes.kill(victim);
    double remaining = near.health();
    assertThat(remaining).isLessThan(near.maxHealth());
    assertThat(near.fireTicks()).isPositive();
    assertThat(far.health()).isEqualTo(far.maxHealth());
    assertThat(far.fireTicks()).isNotPositive();
    bench.advance(50);
    axes.kill(victim);
    assertThat(near.health()).isEqualTo(remaining);
  }

  @Test
  void anOrdinaryAxeKillDoesNotBurnItsNeighbors() {
    bench.ability("axes", "nether", AbilitySlot.THIRD, 3);
    bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving near = MutationKit.zombie(bench.world, 1.5D, 61D, 2.5D);
    axes.kill(victim);

    assertThat(near.health()).isEqualTo(near.maxHealth());
    assertThat(near.fireTicks()).isNotPositive();
  }
}
