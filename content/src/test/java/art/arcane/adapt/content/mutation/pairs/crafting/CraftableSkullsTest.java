package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.adaptation.crafting.CraftingSkulls;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Craftable Skulls: taking a crafted head plays a bone knock and that mob's note-block voice, and draws nothing. */
class CraftableSkullsTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillStealth.class, "stealth");
    craft.learn("crafting", "crafting/skulls", 1, CraftingSkulls.class);
    recipe("crafting-witherskeletonskull", "nether_brick", "wither_skeleton_skull");
    recipe("crafting-zombieskull", "rotten_flesh", "zombie_head");
  }

  private void recipe(String key, String ring, String result) {
    craft.bench.platform.recipes().serverRecipe(new EngineRecipeView(Id.adapt(key), RecipeView.Kind.SHAPED,
        List.of("III", "IXI", "III"), Map.of('I', RecipeChoice.ofTypes(List.of(Id.minecraft(ring))),
            'X', RecipeChoice.ofTypes(List.of(Id.minecraft("bone_block")))), List.of(), FakeItem.of(result)));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aWitherSkullPlaysABoneKnockAndItsImitationWithoutTheBossRoar() {
    craft.bench.platform.fx().clear();

    craft.craft(FakeItem.of("wither_skeleton_skull"), Id.adapt("crafting-witherskeletonskull"));

    assertThat(craft.bench.player.heardSounds()).contains(Id.minecraft("block.bone_block.place"));
    assertThat(craft.bench.player.heardSounds().contains(Id.minecraft("block.note_block.imitate.wither_skeleton"))).isTrue();
    assertThat(craft.bench.player.heardSounds().contains(Id.minecraft("entity.wither.spawn"))).isFalse();
    assertThat(craft.bench.platform.fx().particles()).isEmpty();
  }

  @Test
  void aZombieHeadImitatesAZombie() {
    craft.bench.platform.fx().clear();

    craft.craft(FakeItem.of("zombie_head"), Id.adapt("crafting-zombieskull"));

    assertThat(craft.bench.player.heardSounds().contains(Id.minecraft("block.note_block.imitate.zombie"))).isTrue();
    assertThat(craft.bench.player.heardSounds().contains(Id.minecraft("entity.zombie.ambient"))).isFalse();
  }

  @Test
  void aPlayerStandingBesideTheCrafterHearsNothing() {
    FakePlayer beside = craft.bench.platform.player("Beside", 1.5D, SignatureBench.Y, 0.5D);
    craft.bench.platform.fx().clear();

    craft.craft(FakeItem.of("zombie_head"), Id.adapt("crafting-zombieskull"));

    assertThat(beside.heardSounds()).isEmpty();
    assertThat(craft.bench.platform.fx().sounds()).isEmpty();
  }
}
