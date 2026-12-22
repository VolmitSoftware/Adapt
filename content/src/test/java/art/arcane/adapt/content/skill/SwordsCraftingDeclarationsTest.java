package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.content.adaptation.crafting.CraftingCompactor;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.adaptation.ranged.RangedLungeShot;
import art.arcane.adapt.content.adaptation.ranged.RangedTrajectorySight;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SwordsCraftingDeclarationsTest {
  @Test
  void swordBindingsSitInTheSwordsCategory() {
    assertThat(SwordsDeclarations.BIND_KILLING_STEP.category()).isEqualTo(SkillSwords.ID);
  }

  @Test
  void craftingCompactFollowsSwapHandsInTheCraftingCategory() {
    assertThat(CraftingDeclarations.BIND_COMPACT.category()).isEqualTo(SkillCrafting.ID);
  }

  @Test
  void craftingCompactIsItsOnlyBinding() {
    assertThat(CraftingDeclarations.BIND_COMPACT.follows()).isEqualTo(VanillaAction.SWAP_HANDS);
    assertThat(CraftingDeclarations.BIND_COMPACT.nameKey()).isEqualTo("key.adapt.crafting.compact");
  }

  @Test
  void killingStepFollowsSneak() {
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
        Id.adapt("mutated/crafting/adapt/tragoul/signature/third"),
        Id.adapt("mutated/crafting/adapt/excavation/signature/second"));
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
