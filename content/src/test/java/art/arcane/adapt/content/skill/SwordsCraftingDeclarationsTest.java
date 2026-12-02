package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.content.adaptation.crafting.CraftingCompactor;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.adaptation.ranged.RangedLungeShot;
import art.arcane.adapt.content.adaptation.ranged.RangedTrajectorySight;
import art.arcane.adapt.content.adaptation.sword.SwordsDualWield;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SwordsCraftingDeclarationsTest {
  @Test
  void swordBindingsSitInTheSwordsCategory() {
    assertThat(SwordsDeclarations.BIND_LUNGE.category()).isEqualTo(SkillSwords.ID);
    assertThat(SwordsDeclarations.BIND_KILLING_STEP.category()).isEqualTo(SkillSwords.ID);
  }

  @Test
  void craftingCompactFollowsSwapHandsInTheCraftingCategory() {
    assertThat(CraftingDeclarations.BIND_COMPACT.category()).isEqualTo(SkillCrafting.ID);
  }

  @Test
  void craftingActivationsFollowTodaysKeys() {
    assertThat(CraftingDeclarations.BIND_COMPACT.follows()).isEqualTo(VanillaAction.SWAP_HANDS);
    for (Binding binding : List.of(CraftingDeclarations.BIND_DECONSTRUCTION, CraftingDeclarations.BIND_HEWN_SALVAGE,
        CraftingDeclarations.BIND_PORTABLE_STATION, CraftingDeclarations.BIND_PET_RECALL,
        CraftingDeclarations.BIND_POCKET_WHETSTONE, CraftingDeclarations.BIND_WALKING_WORKSHOP)) {
      assertThat(binding.follows()).isEqualTo(VanillaAction.USE);
      assertThat(binding.gesture()).isEqualTo(Gesture.PRESS);
      assertThat(binding.category()).isEqualTo(SkillCrafting.ID);
      assertThat(binding.nameKey()).isEqualTo("key.adapt.crafting." + binding.id().path().substring("crafting/".length()));
    }
  }

  @Test
  void stonecutterHoneFollowsUseAndKillingStepFollowsSneak() {
    assertThat(SwordsDeclarations.BIND_STONECUTTER_HONE.follows()).isEqualTo(VanillaAction.USE);
    assertThat(SwordsDeclarations.BIND_STONECUTTER_HONE.category()).isEqualTo(SkillSwords.ID);
    assertThat(SwordsDeclarations.BIND_KILLING_STEP.follows()).isEqualTo(VanillaAction.SNEAK);
  }

  @Test
  void trajectorySightHoldsSneak() {
    assertThat(RangedDeclarations.BIND_TRAJECTORY_SIGHT.follows()).isEqualTo(VanillaAction.SNEAK);
    assertThat(RangedDeclarations.BIND_TRAJECTORY_SIGHT.gesture()).isEqualTo(Gesture.HOLD);
    assertThat(RangedDeclarations.BIND_TRAJECTORY_SIGHT.nameKey()).isEqualTo("key.adapt.ranged.trajectory_sight");
  }

  @Test
  void bindingsNameTheAdaptationsTheyActivate() {
    assertThat(CraftingDeclarations.BIND_COMPACT.owners()).containsExactly(CraftingCompactor.ID, Unmaker.ID,
        Id.adapt("mutated/crafting/adapt/tragoul/signature/third"));
    assertThat(CraftingDeclarations.BIND_DECONSTRUCTION.owners()).containsExactly(CraftingDeconstruction.ID,
        Id.adapt("mutated/crafting/adapt/chronos/signature/first"),
        Id.adapt("mutated/crafting/adapt/enchanting/signature/second"),
        Id.adapt("mutated/crafting/adapt/discovery/signature/third"));
    assertThat(CraftingDeclarations.BIND_PORTABLE_STATION.owners()).containsExactly(CraftingStations.ID);
    assertThat(SwordsDeclarations.BIND_LUNGE.owners()).containsExactly(SwordsLungeStrike.ID);
    assertThat(SwordsDeclarations.BIND_DUAL_WIELD.owners()).containsExactly(SwordsDualWield.ID);
    assertThat(SwordsDeclarations.BIND_KILLING_STEP.owners())
        .containsExactly(Id.adapt("mutated/swords/adapt/rift/signature/second"));
    assertThat(RangedDeclarations.BIND_TRAJECTORY_SIGHT.owners()).containsExactly(RangedTrajectorySight.ID);
    assertThat(RangedLungeShot.ID).isEqualTo(Id.adapt("ranged/lunge_shot"));
  }

  @Test
  void heirloomCodecRoundTripsSpecies() {
    SwordsDeclarations.Heirloom heirloom = new SwordsDeclarations.Heirloom(3, 1.5D, List.of("minecraft:zombie"));
    assertThat(SwordsDeclarations.HEIRLOOM_CODEC.decode(SwordsDeclarations.HEIRLOOM_CODEC.encode(heirloom)))
        .isEqualTo(heirloom);
  }

  @Test
  void masterworkCodecRoundTrips() {
    CraftingDeclarations.Masterwork roll = new CraftingDeclarations.Masterwork(40, true, 2);
    assertThat(CraftingDeclarations.MASTERWORK_CODEC.decode(CraftingDeclarations.MASTERWORK_CODEC.encode(roll)))
        .isEqualTo(roll);
  }
}
