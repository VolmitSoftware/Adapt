package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillStealth;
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

class AmbushLaunchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillStealth.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    Ground.setUp(bench, "stealth", AbilitySlot.THIRD, level, Map.of(ExcavationEarthMover.class, 1));
    if (level > 0) {
      assertThat(bench.handler("excavation", "stealth", AbilitySlot.THIRD, AmbushLaunch.class)).isNotNull();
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
  void aLaunchWhileUnseenHitsWithTheFullAssassinateMultiplierAtTheTopLevel() {
    FakeLiving zombie = learn(3);

    Ground.sneakUseAir(bench);
    double launched = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    assertThat(launched).isCloseTo(8D * 2.3D, within(1.0E-9D));
  }

  @Test
  void aWavePaperPostsOnADeniedBlockStillLaunches() {
    FakeLiving zombie = learn(3);

    Ground.sneakUseDeniedBlock(bench, UseResult.DEFAULT);
    double launched = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    assertThat(launched).isCloseTo(8D * 2.3D, within(1.0E-9D));
  }

  @Test
  void aDeniedItemUseSendsNoWave() {
    FakeLiving zombie = learn(3);

    Ground.sneakUseDeniedBlock(bench, UseResult.DENY);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isLessThan(8D * 1.65D);
  }

  @Test
  void theFirstLevelHitsWithHalfOfIt() {
    FakeLiving zombie = learn(1);

    Ground.sneakUseAir(bench);
    double launched = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    assertThat(launched).isCloseTo(8D * 1.65D, within(1.0E-9D));
  }

  @Test
  void withoutTheAbilityTheLaunchIsPlain() {
    FakeLiving zombie = learn(0);

    Ground.sneakUseAir(bench);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(8D);
  }
}
