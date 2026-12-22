package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Axes, second ability: Cleaving Shot splits an arrow hit through the creatures around the target. */
class CleavingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private GolemFixture golems;
  private FakeLiving zombie;
  private final List<FakeLiving> crowd = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAxes.class));
    archery = new Archery(bench);
    golems = new GolemFixture(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  private FakeLiving beside(double dx, double dz) {
    FakeLiving mob = MutationKit.zombie(bench.world, 0.5D + dx, SignatureBench.Y, 8.5D + dz);
    mob.setAttributeBase(Attributes.ARMOR, 10D);
    crowd.add(mob);
    return mob;
  }

  private long hurt() {
    return crowd.stream().filter((FakeLiving mob) -> mob.damageTaken() > 0D).count();
  }

  @Test
  void aHalfDrawHitCleavesToNeighboursAtTheLevelShare() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 1);
    FakeLiving behind = beside(0D, 2D);
    FakeLiving side = beside(-2D, 0D);

    archery.hit(archery.loose(0.5F, new Vec3(0D, 0D, 1D)), zombie, 10D);

    assertThat(behind.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(side.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aLevelChangeScalesTheShare() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 3);
    FakeLiving behind = beside(0D, 2D);

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(behind.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aShortDrawDoesNotCleave() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 3);
    FakeLiving behind = beside(0D, 2D);

    archery.hit(archery.loose(0.4F, new Vec3(0D, 0D, 1D)), zombie, 10D);

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void theTargetCapAndReachAreRespected() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 1);
    beside(0D, 1D);
    beside(1D, 0D);
    beside(-1D, 0D);
    FakeLiving far = beside(0D, 4D);

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(hurt()).isEqualTo(2);
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aFullDrawKillCleavesOnceMoreAndNoFurther() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 1);
    for (int i = 0; i < 5; i++) {
      beside(0.5D * (i + 1), 0D);
    }
    zombie.setHealth(5D);

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(hurt()).isEqualTo(4);
  }

  @Test
  void aHalfDrawKillDoesNotChain() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 1);
    for (int i = 0; i < 5; i++) {
      beside(0.5D * (i + 1), 0D);
    }
    zombie.setHealth(5D);

    archery.hit(archery.loose(0.6F, new Vec3(0D, 0D, 1D)), zombie, 10D);

    assertThat(hurt()).isEqualTo(2);
  }

  @Test
  void yourGolemIsNeverCleaved() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 3);
    FakeLiving golem = golems.golem(0.5D, 10.5D);

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(golem.damageTaken()).isZero();
  }

  @Test
  void aCleavedCreatureGainsAShredStackWhenSplittingArrowsIsLearned() {
    bench.ability("ranged", "axes", AbilitySlot.SECOND, 1);
    bench.kit.learn("ranged", "axes", AbilitySlot.FIRST, 1);
    FakeLiving behind = beside(0D, 2D);

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(behind.attributeValue(Attributes.ARMOR)).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void anUnlearnedArcherCleavesNothing() {
    bench.kit.mutate("ranged", "axes");
    FakeLiving behind = beside(0D, 2D);

    archery.hit(archery.loose(), zombie, 10D);

    assertThat(behind.damageTaken()).isZero();
  }
}
