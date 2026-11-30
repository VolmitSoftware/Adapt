package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Seaborne, second ability: Sinker Arrows drag creatures in water down. */
class SinkerArrowsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillSeaborne.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.setInWater(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitInWaterDragsTheCreatureDown() {
    bench.ability("ranged", "seaborne", AbilitySlot.SECOND, 1);

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.velocity().y()).isLessThan(-0.4D);
  }

  @Test
  void theCreatureCannotSwimUpForAMoment() {
    bench.ability("ranged", "seaborne", AbilitySlot.SECOND, 1);
    SinkerArrows sinker = bench.handler("ranged", "seaborne", AbilitySlot.SECOND, SinkerArrows.class);
    archery.hit(archery.loose(), zombie, 2D);

    zombie.setVelocity(new Vec3(0D, 0.3D, 0D));
    sinker.onTick();
    bench.advance(1);

    assertThat(zombie.velocity().y()).isZero();
  }

  @Test
  void aHitOnLandDragsNothing() {
    bench.ability("ranged", "seaborne", AbilitySlot.SECOND, 3);
    zombie.setInWater(false);

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.velocity().y()).isZero();
  }
}
