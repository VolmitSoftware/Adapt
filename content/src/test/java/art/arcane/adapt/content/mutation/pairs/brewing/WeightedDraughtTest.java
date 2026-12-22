package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Kinetics, third ability: Weighted Draught braces you when drunk with a mace on the hotbar. */
class WeightedDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillKinetics.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void drinkingWithAMaceGivesKnockbackResistance() {
    bench.ability("brewing", "kinetics", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "kinetics", AbilitySlot.THIRD, WeightedDraught.class);
    bench.player.holding(FakeItem.of("mace"));
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isGreaterThan(before);
  }

  @Test
  void theBraceWearsOffAfterTwentySeconds() {
    bench.ability("brewing", "kinetics", AbilitySlot.THIRD, 1);
    bench.player.holding(FakeItem.of("mace"));
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.advance(401);

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isEqualTo(before);
  }

  @Test
  void drinkingFromTheMainHandWithAMaceInSlotFiveBraces() {
    bench.ability("brewing", "kinetics", AbilitySlot.THIRD, 1);
    bench.player.inventory().setItem(5, FakeItem.of("mace"));
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isGreaterThan(before);
  }

  @Test
  void aSpearInTheOffHandBraces() {
    bench.ability("brewing", "kinetics", AbilitySlot.THIRD, 1);
    bench.player.inventory().setOffHand(FakeItem.of("iron_spear"));
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isGreaterThan(before);
  }

  @Test
  void aMaceOutsideTheHotbarBracesNothing() {
    bench.ability("brewing", "kinetics", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(9, FakeItem.of("mace"));
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isEqualTo(before);
  }

  @Test
  void anotherPlayersPotionBracesNothing() {
    bench.ability("brewing", "kinetics", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.of("mace"));
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));
    ItemRef theirs = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"));
    Brews.stamp(theirs, UUID.randomUUID());

    BrewTestKit.drink(bench, theirs);

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isEqualTo(before);
  }

  @Test
  void aSwordInHandBracesNothing() {
    bench.ability("brewing", "kinetics", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.of("iron_sword"));
    double before = bench.player.attributeValue(Id.minecraft("knockback_resistance"));

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    assertThat(bench.player.attributeValue(Id.minecraft("knockback_resistance"))).isEqualTo(before);
  }
}
