package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Agility, third ability: Running Bench banks armor for crafts taken mid sprint. */
class RunningBenchTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aCraftFromATableOpenedMidSprintAddsArmorThoughTheScreenStoppedTheSprint() {
    craft.ability(AbilitySlot.THIRD, 1, RunningBench.class);
    craft.learn("agility", "agility/armor_up", 1, AgilityArmorUp.class);
    double before = craft.bench.player.attributeValue(Attributes.ARMOR);
    craft.bench.player.setSprinting(true);
    PortableBench.open(craft);
    craft.bench.player.setSprinting(false);

    craft.craft(CraftingBench.item("stick", 4), Id.minecraft("stick"), CraftingBench.item("oak_planks"));

    assertThat(craft.bench.player.attributeValue(Attributes.ARMOR)).isGreaterThan(before);
  }

  @Test
  void aTableOpenedOnADeniedBlockMidSprintStillAddsArmor() {
    craft.ability(AbilitySlot.THIRD, 1, RunningBench.class);
    craft.learn("agility", "agility/armor_up", 1, AgilityArmorUp.class);
    double before = craft.bench.player.attributeValue(Attributes.ARMOR);
    craft.bench.player.setSprinting(true);
    PortableBench.openOnDeniedBlock(craft);
    craft.bench.player.setSprinting(false);

    craft.craft(CraftingBench.item("stick", 4), Id.minecraft("stick"), CraftingBench.item("oak_planks"));

    assertThat(craft.bench.player.attributeValue(Attributes.ARMOR)).isGreaterThan(before);
  }

  @Test
  void aRefusedTableBanksNothing() {
    craft.ability(AbilitySlot.THIRD, 3, RunningBench.class);
    craft.learn("agility", "agility/armor_up", 1, AgilityArmorUp.class);
    double before = craft.bench.player.attributeValue(Attributes.ARMOR);
    craft.bench.player.setSprinting(true);
    PortableBench.refused(craft);

    craft.craft(CraftingBench.item("stick", 4), Id.minecraft("stick"), CraftingBench.item("oak_planks"));

    assertThat(craft.bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(before);
  }

  @Test
  void aCraftStandingStillAddsNothing() {
    craft.ability(AbilitySlot.THIRD, 3, RunningBench.class);
    craft.learn("agility", "agility/armor_up", 1, AgilityArmorUp.class);
    double before = craft.bench.player.attributeValue(Attributes.ARMOR);
    PortableBench.open(craft);

    craft.craft(CraftingBench.item("stick", 4), Id.minecraft("stick"), CraftingBench.item("oak_planks"));

    assertThat(craft.bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(before);
  }

  @Test
  void aPlacedTableAddsNothing() {
    craft.ability(AbilitySlot.THIRD, 3, RunningBench.class);
    craft.learn("agility", "agility/armor_up", 1, AgilityArmorUp.class);
    double before = craft.bench.player.attributeValue(Attributes.ARMOR);
    craft.bench.player.setSprinting(true);

    craft.craft(CraftingBench.item("stick", 4), Id.minecraft("stick"), CraftingBench.item("oak_planks"));

    assertThat(craft.bench.player.attributeValue(Attributes.ARMOR)).isEqualTo(before);
  }
}
