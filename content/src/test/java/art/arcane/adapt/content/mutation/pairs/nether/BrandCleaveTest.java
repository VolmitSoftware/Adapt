package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Nether leading Axes, first ability: Brand Cleave sears what Sundering Cleave reaches. */
class BrandCleaveTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private FakeLiving primary;
  private FakeLiving beside;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAxes.class, "axes");
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    primary = nether.zombie(0.5D, 2D);
    beside = nether.zombie(1.2D, 2.2D);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void theCleavesSecondaryTargetsAreSeared() {
    learn(1);

    swing(primary);

    assertThat(NetherBurn.state(beside)).isNotNull();
    assertThat(NetherBurn.state(beside).dps()).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(NetherBurn.state(primary)).isNotNull();
  }

  @Test
  void aHigherLevelSearsHarder() {
    learn(3);

    swing(primary);

    assertThat(NetherBurn.state(beside).dps()).isCloseTo(2.5D, within(1.0E-9D));
  }

  @Test
  void aFireImmuneWitherSkeletonStillBurns() {
    learn(1);
    FakeLiving skeleton = nether.mob("wither_skeleton", 0.9D, 2.4D);
    skeleton.trait(EntityTrait.MONSTER);
    skeleton.trait(EntityTrait.UNDEAD);

    swing(primary);
    double afterSwing = skeleton.damageTaken();
    nether.bench.advance(45);

    assertThat(NetherBurn.state(skeleton)).isNotNull();
    assertThat(skeleton.damageTaken()).isGreaterThan(afterSwing);
  }

  @Test
  void anExtraShredLandsOnlyOnABurningTarget() {
    SunderingCleave sunder = learn(1);

    swing(primary);
    int cold = sunder.stacks(nether.bench.player, primary);
    swing(primary);
    int burning = sunder.stacks(nether.bench.player, primary);

    assertThat(cold).isEqualTo(1);
    assertThat(burning).isEqualTo(cold + 1 + 1);
  }

  @Test
  void withoutSunderingCleaveNothingIsSeared() {
    nether.learn(AbilitySlot.FIRST, 3, BrandCleave.class);

    swing(primary);

    assertThat(NetherBurn.state(primary)).isNull();
    assertThat(NetherBurn.state(beside)).isNull();
  }

  @Test
  void theSearRefreshesInsteadOfStacking() {
    learn(1);

    swing(primary);
    nether.bench.advance(30);
    swing(primary);

    assertThat(NetherBurn.state(beside).dps()).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(NetherBurn.state(beside).ticksLeft()).isGreaterThan(60);
  }

  private SunderingCleave learn(int level) {
    nether.learn(AbilitySlot.FIRST, level, BrandCleave.class);
    return nether.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private void swing(FakeLiving target) {
    nether.bench.kit.hit(nether.bench.player, target, 4D, false);
  }
}
