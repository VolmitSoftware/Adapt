package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Kinetics, second ability: Fed Spring makes you jump higher after a meal. */
class FedSpringTest {
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMealAddsAJumpForTwentySeconds() {
    bench.ability("herbalism", "kinetics", AbilitySlot.SECOND, 1);

    HerbalismG1Fixtures.eat(bench, "bread");

    EffectInstance jump = bench.player.effect(JUMP_BOOST);
    assertThat(jump.amplifier()).isEqualTo(1);
    assertThat(jump.durationTicks()).isEqualTo(400);
  }

  @Test
  void theTopLevelJumpsThreeBlocksHigher() {
    bench.ability("herbalism", "kinetics", AbilitySlot.SECOND, 3);

    HerbalismG1Fixtures.eat(bench, "cooked_beef");

    assertThat(bench.player.effect(JUMP_BOOST).amplifier()).isEqualTo(5);
  }

  @Test
  void aPotionIsNoMeal() {
    bench.ability("herbalism", "kinetics", AbilitySlot.SECOND, 3);

    HerbalismG1Fixtures.eat(bench, "potion");

    assertThat(bench.player.hasEffect(JUMP_BOOST)).isFalse();
  }
}
