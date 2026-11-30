package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.event.block.CrafterCraftEvent;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Crafting, second ability: Conduit Crafter crafts what a Rift Conduit delivers and sends it back. */
class ConduitCrafterTest {
  private static final Id RECIPE = Id.minecraft("oak_planks");
  private static final Id LOG = Id.minecraft("oak_log");
  private static final Id PLANKS = Id.minecraft("oak_planks");

  @TempDir
  Path data;

  private SignatureBench bench;
  private BlockRef near;
  private BlockRef far;
  private BlockRef crafter;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillCrafting.class));
    bench.platform.recipes().serverRecipe(new EngineRecipeView(RECIPE, RecipeView.Kind.SHAPELESS, List.of(), Map.of(),
        List.of(RecipeChoice.ofTypes(List.of(LOG))), new FakeItem(PLANKS, 4)));
    RiftConduitLinks.learnConduit(bench);
    near = RiftConduitLinks.block(bench, "chest", 2, SignatureBench.Y, 0);
    far = RiftConduitLinks.block(bench, "chest", 20, SignatureBench.Y, 0);
    crafter = RiftConduitLinks.block(bench, "crafter", 21, SignatureBench.Y, 0);
    RiftConduitLinks.link(bench, near, far, bench.player.uuid());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLearnedCrafterCraftsOneDeliveryASecondAndSendsTheResultBack() {
    bench.ability("rift", "crafting", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "crafting", AbilitySlot.SECOND, ConduitCrafter.class)).isNotNull();
    teach();
    near.container().setItem(0, new FakeItem(LOG, 3));

    RiftConduitLinks.close(bench, near);
    bench.advance(6);

    assertThat(count(near, PLANKS)).isEqualTo(4);
    assertThat(count(far, LOG)).isEqualTo(2);
    bench.advance(20);
    assertThat(count(near, PLANKS)).isEqualTo(8);
  }

  @Test
  void theTopLevelCraftsThreeASecond() {
    bench.ability("rift", "crafting", AbilitySlot.SECOND, 3);
    teach();
    near.container().setItem(0, new FakeItem(LOG, 3));

    RiftConduitLinks.close(bench, near);
    bench.advance(6);

    assertThat(count(near, PLANKS)).isEqualTo(12);
    assertThat(count(far, LOG)).isZero();
  }

  @Test
  void aCrafterThatNeverCraftedLeavesTheDeliveryAlone() {
    bench.ability("rift", "crafting", AbilitySlot.SECOND, 3);
    near.container().setItem(0, new FakeItem(LOG, 3));

    RiftConduitLinks.close(bench, near);
    bench.advance(30);

    assertThat(count(far, LOG)).isEqualTo(3);
    assertThat(count(near, PLANKS)).isZero();
  }

  private void teach() {
    bench.adapt.post(new CrafterCraftEvent(crafter, RECIPE, new FakeItem(PLANKS, 4)));
  }

  private static int count(BlockRef block, Id type) {
    int total = 0;
    for (ItemRef item : block.container().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }
}
