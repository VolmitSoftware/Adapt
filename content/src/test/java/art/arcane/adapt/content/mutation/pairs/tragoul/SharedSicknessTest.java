package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Brewing, second ability: Shared Sickness passes your harmful effects to attackers. */
class SharedSicknessTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    hits.close();
  }


  private static final Id POISON = Id.minecraft("poison");

  @Test
  void anAttackerCatchesPartOfYourPoison() {
    hits.learn(AbilitySlot.SECOND, 1);
    hits.tide(1);
    hits.bench.player.addEffect(EffectInstance.of(POISON, 200, 1));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 2D);

    assertThat(attacker.hasEffect(POISON)).isTrue();
    assertThat(attacker.effect(POISON).durationTicks()).isEqualTo(60);
    assertThat(attacker.effect(POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void theTopLevelPassesMoreOfTheTime() {
    hits.learn(AbilitySlot.SECOND, 3);
    hits.tide(1);
    hits.bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 2D);

    assertThat(attacker.effect(POISON).durationTicks()).isEqualTo(140);
  }

  @Test
  void aHealthyPlayerPassesNothing() {
    hits.learn(AbilitySlot.SECOND, 3);
    hits.tide(1);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 2D);

    assertThat(attacker.hasEffect(POISON)).isFalse();
  }
}
