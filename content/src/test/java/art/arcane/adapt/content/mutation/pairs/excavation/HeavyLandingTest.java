package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.platform.event.player.UseResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HeavyLandingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillKinetics.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    Ground.setUp(bench, "kinetics", AbilitySlot.FIRST, level, Map.of(ExcavationEarthMover.class, 1));
    if (level > 0) {
      assertThat(bench.handler("excavation", "kinetics", AbilitySlot.FIRST, HeavyLanding.class)).isNotNull();
    }
    return Ground.hostile(bench, Ground.find(bench, ExcavationEarthMover.class), 2.5D, 61D, 0.5D);
  }

  private FakeLiving extra(double x, double z) {
    return Ground.hostile(bench, Ground.find(bench, ExcavationEarthMover.class), x, 61D, z);
  }

  private EntityDamageEvent fall(FakeLiving mob, double damage) {
    return bench.adapt.post(new EntityDamageEvent(mob, DamageCause.FALL, Id.minecraft("fall"), damage, FinalDamage.IDENTITY));
  }

  @Test
  void aLaunchedMobTakesHalfAgainAsMuchFallDamage() {
    FakeLiving zombie = learn(1);

    Ground.sneakUseAir(bench);
    bench.advance(4);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(fall(zombie, 4D).damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(fall(zombie, 4D).damage()).isEqualTo(4D);
  }

  @Test
  void aWavePaperPostsOnADeniedBlockStillWeighsTheLanding() {
    FakeLiving zombie = learn(1);

    Ground.sneakUseDeniedBlock(bench, UseResult.DEFAULT);
    bench.advance(4);

    assertThat(fall(zombie, 4D).damage()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void fromTheSecondLevelTheLandingThrowsTheMobsAround() {
    FakeLiving zombie = learn(2);
    FakeLiving bystander = extra(12.5D, 0.5D);

    Ground.sneakUseAir(bench);
    bench.advance(4);
    bystander.teleport(new art.arcane.adapt.platform.value.Loc(bench.world, 4.5D, 61D, 0.5D),
        art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    bystander.setVelocity(art.arcane.adapt.platform.value.Vec3.ZERO);
    fall(zombie, 4D);

    assertThat(bystander.velocity().x()).isPositive();
  }

  @Test
  void aMobNobodyLaunchedFallsAsUsual() {
    FakeLiving zombie = learn(3);

    assertThat(fall(zombie, 4D).damage()).isEqualTo(4D);
  }
}
