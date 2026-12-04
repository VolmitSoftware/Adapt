package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HerbalismHungryHippoFoodTest {
  @Test
  void honeyBottlesAndEnchantedGoldenApplesCountAsMeals() {
    assertThat(HerbalismHungryHippo.isFood(Id.minecraft("honey_bottle"))).isTrue();
    assertThat(HerbalismHungryHippo.isFood(Id.minecraft("enchanted_golden_apple"))).isTrue();
  }

  @Test
  void anUneatableHoneyBlockIsNoMeal() {
    assertThat(HerbalismHungryHippo.isFood(Id.minecraft("honey_block"))).isFalse();
  }
}
