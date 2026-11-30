package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Crafting, third ability: Appraised Salvage breaks found gear into its materials. */
class AppraisedSalvageTest {
  private static final Id IRON = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillCrafting.class));
    bench.platform.recipes().serverRecipe(new EngineRecipeView(Id.minecraft("iron_sword"), RecipeView.Kind.SHAPED,
        List.of("I", "I", "S"), Map.of('I', RecipeChoice.ofTypes(List.of(IRON)), 'S',
        RecipeChoice.ofTypes(List.of(Id.minecraft("stick")))), List.of(), FakeItem.tool("iron_sword", 250)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void gearInAFreshChestIsMarkedAsFound() {
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("chest"));
    BlockRef chest = bench.world.blockAt(2, SignatureBench.Y, 0);
    chest.container().setItem(0, FakeItem.tool("iron_sword", 250));

    AppraisedSalvage.stamp(chest);

    assertThat(chest.container().item(0).data().has(AppraisedSalvage.FOUND)).isTrue();
  }

  @Test
  void theTopLevelGivesEveryMaterialBack() {
    bench.ability("discovery", "crafting", AbilitySlot.THIRD, 3);
    AppraisedSalvage salvage = bench.handler("discovery", "crafting", AbilitySlot.THIRD, AppraisedSalvage.class);

    assertThat(salvage.materialShare(3)).isEqualTo(1D);
    assertThat(salvage.experience(3)).isGreaterThan(salvage.experience(1));
  }

  @Test
  void gearYouDidNotFindStaysWhole() {
    bench.ability("discovery", "crafting", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    appraise();

    assertThat(bench.count(IRON)).isZero();
    assertThat(bench.count(Id.minecraft("iron_sword"))).isEqualTo(1);
  }

  private void appraise() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
