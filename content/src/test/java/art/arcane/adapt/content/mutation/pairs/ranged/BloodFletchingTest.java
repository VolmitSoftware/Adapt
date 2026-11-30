package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Hunter, first ability: Blood Fletching marks wounded prey and seeks it from afar. */
class BloodFletchingTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHunter.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 28.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWoundingHitLetsTheNextArrowSeekThePreyFromAfar() {
    bench.ability("ranged", "hunter", AbilitySlot.FIRST, 1);
    BloodFletching fletching = bench.handler("ranged", "hunter", AbilitySlot.FIRST, BloodFletching.class);
    zombie.setHealth(zombie.maxHealth() * 0.25D);
    archery.hit(archery.loose(), zombie, 1D);
    bench.advance(2);

    FakeProjectile arrow = archery.loose();
    fletching.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void aHealthyTargetLeavesNoTrail() {
    bench.ability("ranged", "hunter", AbilitySlot.FIRST, 3);
    BloodFletching fletching = bench.handler("ranged", "hunter", AbilitySlot.FIRST, BloodFletching.class);
    archery.hit(archery.loose(), zombie, 1D);
    bench.advance(2);

    FakeProjectile arrow = archery.loose();
    fletching.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().x()).isZero();
  }

  @Test
  void anArrowAimedAwayFromThePreyFliesStraight() {
    bench.ability("ranged", "hunter", AbilitySlot.FIRST, 3);
    BloodFletching fletching = bench.handler("ranged", "hunter", AbilitySlot.FIRST, BloodFletching.class);
    zombie.setHealth(zombie.maxHealth() * 0.25D);
    archery.hit(archery.loose(), zombie, 1D);
    bench.advance(2);

    FakeProjectile arrow = archery.loose(1F, new Vec3(-1D, 0D, 0D));
    fletching.onTick();
    bench.advance(1);

    assertThat(arrow.velocity().z()).isZero();
  }
}
