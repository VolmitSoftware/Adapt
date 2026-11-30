package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Brewing, first ability: Rain Dilution shortens harmful effects and stretches helpful ones while wet. */
class RainDilutionTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void poisonWearsOffFasterAndSpeedLastsLongerInTheRain() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 1, RainDilution.class);
    categories();
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("poison"), 200, 0));
    sea.drinkOwn(EffectInstance.of(Id.minecraft("speed"), 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(190);
    assertThat(sea.bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(205);
  }

  @Test
  void speedFromAPotionSomeoneElseBrewedGainsNoTime() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 1, RainDilution.class);
    categories();
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("speed"), 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(200);
  }

  @Test
  void dryEffectsAreLeftAlone() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    categories();
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("poison"), 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(200);
  }

  private void categories() {
    sea.bench.platform.host().effect(Id.minecraft("poison"), EffectCategory.HARMFUL, false);
    sea.bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
  }
}
