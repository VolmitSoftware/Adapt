package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Crafting leading Axes, first ability: Hewn Salvage takes drops apart with an axe. */
class HewnSalvageTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAxes.class, "axes");
    SalvageRecipes.add(craft.bench.platform);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anAxeTakesABoatApartForMoreThanHalfItsPlanks() {
    craft.ability(AbilitySlot.FIRST, 1, HewnSalvage.class);
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(3);
  }

  @Test
  void theTopLevelGivesBackEveryPlank() {
    craft.ability(AbilitySlot.FIRST, 3, HewnSalvage.class);
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(5);
  }

  @Test
  void aRecipeThatTakesTheItemItselfDoesNotHideItsPlanks() {
    craft.ability(AbilitySlot.FIRST, 3, HewnSalvage.class);
    SalvageRecipes.addPackedAround(craft.bench.platform, "oak_boat");
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isEqualTo(5);
  }

  @Test
  void metalComesBackAtHalf() {
    craft.ability(AbilitySlot.FIRST, 3, HewnSalvage.class);
    craft.dropAhead(CraftingBench.item("iron_block"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
  }

  @Test
  void aDropThePlayerMayNotPickUpIsLeftWhole() {
    craft.ability(AbilitySlot.FIRST, 3, HewnSalvage.class);
    craft.dropAhead(CraftingBench.item("oak_boat"));

    try (MockedStatic<ProtectionProbes> probes = mockStatic(ProtectionProbes.class, CALLS_REAL_METHODS)) {
      probes.when(() -> ProtectionProbes.attemptItemPickup(any(PlayerRef.class), any(ItemEntityRef.class), anyInt()))
          .thenReturn(false);
      craft.sneakUse(FakeItem.tool("iron_axe", 250));
    }

    assertThat(craft.bench.count(Id.minecraft("oak_boat"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("oak_planks"))).isZero();
  }

  @Test
  void aTypeTheMaterialsPreferenceLeavesOutIsLeftWhole() {
    craft.ability(AbilitySlot.FIRST, 3, HewnSalvage.class);
    craft.learn("crafting", "crafting/deconstruction", 1, CraftingDeconstruction.class);
    craft.bench.profile.getData().getPreferences().set(CraftingDeconstruction.ID.toString(), "materials", "FOOD");
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_boat"))).isEqualTo(1);
  }

  @Test
  void withoutTheAbilityAnAxeLeavesTheDropWhole() {
    craft.mutateOnly();
    craft.dropAhead(CraftingBench.item("oak_boat"));

    craft.sneakUse(FakeItem.tool("iron_axe", 250));

    assertThat(craft.bench.count(Id.minecraft("oak_boat"))).isEqualTo(1);
  }
}
