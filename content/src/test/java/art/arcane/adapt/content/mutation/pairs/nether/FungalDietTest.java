package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class FungalDietTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    nether.close();
  }
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  @Test
  void eatingANetherPlantGivesFireResistance() {
    nether.learn(AbilitySlot.FIRST, 1, FungalDiet.class);
    nether.bench.platform.host().effect(FIRE_RESISTANCE, EffectCategory.BENEFICIAL, false);
    nether.bench.player.setFoodLevel(6);

    nether.eat("crimson_fungus");

    assertThat(nether.bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(100);
  }

  @Test
  void theTopLevelLastsTenSeconds() {
    nether.learn(AbilitySlot.FIRST, 3, FungalDiet.class);
    nether.bench.platform.host().effect(FIRE_RESISTANCE, EffectCategory.BENEFICIAL, false);
    nether.bench.player.setFoodLevel(6);

    nether.eat("warped_roots");

    assertThat(nether.bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(200);
  }

  @Test
  void otherFoodDoesNothing() {
    nether.learn(AbilitySlot.FIRST, 3, FungalDiet.class);
    nether.bench.platform.host().effect(FIRE_RESISTANCE, EffectCategory.BENEFICIAL, false);
    nether.bench.player.setFoodLevel(6);

    nether.eat("apple");

    assertThat(nether.bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
  }
}
