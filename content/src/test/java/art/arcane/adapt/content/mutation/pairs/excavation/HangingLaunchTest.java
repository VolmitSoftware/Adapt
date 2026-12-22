package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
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

class HangingLaunchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillRanged.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    Ground.setUp(bench, "ranged", AbilitySlot.SECOND, level, Map.of(ExcavationEarthMover.class, 1));
    if (level > 0) {
      assertThat(bench.handler("excavation", "ranged", AbilitySlot.SECOND, HangingLaunch.class)).isNotNull();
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
  void aThrownMobHangsAtTheTopOfTheArc() {
    FakeLiving zombie = learn(1);

    Ground.sneakUseAir(bench);
    bench.advance(10);

    assertThat(zombie.effect(Id.minecraft("levitation")).durationTicks()).isEqualTo(30);
  }

  @Test
  void aWavePaperPostsOnADeniedBlockStillHangs() {
    FakeLiving zombie = learn(1);

    Ground.sneakUseDeniedBlock(bench, UseResult.DEFAULT);
    bench.advance(10);

    assertThat(zombie.effect(Id.minecraft("levitation")).durationTicks()).isEqualTo(30);
  }

  @Test
  void theFirstLevelHangsThreeMobsOfAWave() {
    FakeLiving zombie = learn(1);
    FakeLiving second = extra(0.5D, 2.5D);
    FakeLiving third = extra(-1.5D, 0.5D);

    Ground.sneakUseAir(bench);
    bench.advance(10);

    int hung = 0;
    for (FakeLiving mob : List.of(zombie, second, third)) {
      hung += mob.effect(Id.minecraft("levitation")) != null ? 1 : 0;
    }
    assertThat(hung).isEqualTo(3);
  }

  @Test
  void withoutTheAbilityNothingHangs() {
    FakeLiving zombie = learn(0);

    Ground.sneakUseAir(bench);
    bench.advance(10);

    assertThat(zombie.effect(Id.minecraft("levitation"))).isNull();
  }
}
