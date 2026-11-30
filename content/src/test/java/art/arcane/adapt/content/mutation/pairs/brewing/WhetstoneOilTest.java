package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Swords, second ability: Whetstone Oil brews from Strength and flint and sharpens the sword. */
class WhetstoneOilTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillSwords.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void drinkingTheOilWithASwordAddsAttackDamage() {
    bench.ability("brewing", "swords", AbilitySlot.SECOND, 1);
    WhetstoneOil ability = bench.handler("brewing", "swords", AbilitySlot.SECOND, WhetstoneOil.class);
    assertThat(ability.getBrewingRecipes()).singleElement()
        .satisfies((BrewingRecipe r) -> assertThat(r.ingredient()).isEqualTo(Id.minecraft("flint")));
    bench.player.holding(FakeItem.of("iron_sword"));
    double before = bench.player.attributeValue(Id.minecraft("attack_damage"));

    BrewTestKit.drink(bench, ability.getBrewingRecipes().get(0).result().copy());

    assertThat(bench.player.attributeValue(Id.minecraft("attack_damage"))).isGreaterThan(before);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theOilDoesNothingWithoutASword() {
    bench.ability("brewing", "swords", AbilitySlot.SECOND, 3);
    WhetstoneOil ability = bench.handler("brewing", "swords", AbilitySlot.SECOND, WhetstoneOil.class);
    double before = bench.player.attributeValue(Id.minecraft("attack_damage"));

    BrewTestKit.drink(bench, ability.getBrewingRecipes().get(0).result().copy());

    assertThat(bench.player.attributeValue(Id.minecraft("attack_damage"))).isEqualTo(before);
  }

  @Test
  void aPlainPotionIsNoOil() {
    bench.ability("brewing", "swords", AbilitySlot.SECOND, 3);
    bench.player.holding(FakeItem.of("iron_sword"));
    double before = bench.player.attributeValue(Id.minecraft("attack_damage"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "strength"));

    assertThat(bench.player.attributeValue(Id.minecraft("attack_damage"))).isEqualTo(before);
  }
}
