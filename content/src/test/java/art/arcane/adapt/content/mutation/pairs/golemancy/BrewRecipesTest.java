package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.content.mutation.pairs.golemancy.BrewRecipes.Form;
import art.arcane.adapt.content.mutation.pairs.golemancy.BrewRecipes.State;
import art.arcane.adapt.content.mutation.pairs.golemancy.BrewRecipes.Step;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BrewRecipesTest {
  private static final State WATER = new State(Form.POTION, "water");
  private static final List<String> VANILLA = List.of("night_vision", "long_night_vision", "invisibility",
      "long_invisibility", "leaping", "long_leaping", "strong_leaping", "fire_resistance", "long_fire_resistance",
      "swiftness", "long_swiftness", "strong_swiftness", "slowness", "long_slowness", "strong_slowness", "turtle_master",
      "long_turtle_master", "strong_turtle_master", "water_breathing", "long_water_breathing", "healing",
      "strong_healing", "harming", "strong_harming", "poison", "long_poison", "strong_poison", "regeneration",
      "long_regeneration", "strong_regeneration", "strength", "long_strength", "strong_strength", "weakness",
      "long_weakness", "slow_falling", "long_slow_falling", "wind_charged", "weaving", "oozing", "infested");

  @Test
  void everyVanillaPotionPlansFromWaterInEveryForm() {
    for (String potion : VANILLA) {
      for (Form form : Form.values()) {
        State target = new State(form, potion);
        List<Step> plan = BrewRecipes.plan(WATER, target);
        assertThat(plan).as(form + " " + potion).isNotNull().isNotEmpty();
        State at = WATER;
        for (Step step : plan) {
          at = BrewRecipes.brew(at, step.ingredient());
          assertThat(at).isEqualTo(step.result());
        }
        assertThat(at).isEqualTo(target);
      }
    }
  }

  @Test
  void aSplashStrongHealingIsWartMelonGlowstoneGunpowder() {
    List<Step> plan = BrewRecipes.plan(WATER, new State(Form.SPLASH, "strong_healing"));

    assertThat(plan).extracting(Step::ingredient).containsExactly(BrewRecipes.NETHER_WART, Id.minecraft("glistering_melon_slice"),
        BrewRecipes.GLOWSTONE, BrewRecipes.GUNPOWDER);
  }

  @Test
  void aLingeringBrewEndsWithGunpowderThenDragonBreath() {
    List<Step> plan = BrewRecipes.plan(WATER, new State(Form.LINGERING, "long_poison"));

    assertThat(plan).extracting(Step::ingredient).containsExactly(BrewRecipes.NETHER_WART, Id.minecraft("spider_eye"),
        BrewRecipes.REDSTONE, BrewRecipes.GUNPOWDER, BrewRecipes.DRAGON_BREATH);
  }

  @Test
  void aPlanResumesFromWhereTheStandIs() {
    List<Step> plan = BrewRecipes.plan(new State(Form.POTION, "awkward"), new State(Form.POTION, "swiftness"));

    assertThat(plan).extracting(Step::ingredient).containsExactly(Id.minecraft("sugar"));
    assertThat(BrewRecipes.plan(WATER, WATER)).isEmpty();
  }

  @Test
  void aBottleCannotGoBackToAPlainPotionOrLoseItsEffect() {
    assertThat(BrewRecipes.plan(new State(Form.SPLASH, "healing"), new State(Form.POTION, "healing"))).isNull();
    assertThat(BrewRecipes.plan(new State(Form.POTION, "healing"), new State(Form.POTION, "swiftness"))).isNull();
  }

  @Test
  void onlyAPlainVanillaPotionReadsAsAState() {
    FakeItem plain = FakeItem.of("splash_potion");
    plain.setPotionContents(PotionContents.of(Id.minecraft("strong_healing")));
    FakeItem custom = FakeItem.of("potion");
    custom.setPotionContents(PotionContents.of(Id.minecraft("swiftness"))
        .withCustomEffects(List.of(EffectInstance.of(Id.minecraft("speed"), 600, 0))));

    assertThat(BrewRecipes.of(plain)).isEqualTo(new State(Form.SPLASH, "strong_healing"));
    assertThat(BrewRecipes.of(custom)).isNull();
    assertThat(BrewRecipes.of(FakeItem.of("stone"))).isNull();
    assertThat(BrewRecipes.of(null)).isNull();
  }
}
