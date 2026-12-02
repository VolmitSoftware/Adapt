package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.component.ComponentSupport;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Unarmed leading Crafting, first ability: Knuckle Breakdown punches dropped items apart. */
class KnuckleBreakdownTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillCrafting.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private KnuckleBreakdown learn(int level) {
    bench.ability("unarmed", "crafting", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "crafting", AbilitySlot.FIRST, KnuckleBreakdown.class);
  }

  private void cauldron() {
    bench.platform.recipes().serverRecipe(new EngineRecipeView(Id.minecraft("cauldron"), RecipeView.Kind.SHAPED,
        List.of("I I", "I I", "III"), Map.of('I', RecipeChoice.ofTypes(List.of(Id.minecraft("iron_ingot")))), List.of(),
        FakeItem.of("cauldron")));
    bench.world.dropItem(new Vec3(0.5D, SignatureBench.Y + 1.5D, 2D), FakeItem.of("cauldron"));
  }

  /** Swings with the cauldron worth more than its iron, as the real value table has it. */
  private void swingAtCauldron() {
    try (MockedStatic<ComponentSupport> values = mockStatic(ComponentSupport.class, CALLS_REAL_METHODS)) {
      values.when(() -> ComponentSupport.getValue(any(Id.class))).thenAnswer((invocation) ->
          Id.minecraft("cauldron").equals(invocation.getArgument(0)) ? 20D : 1D);
      moves.swing();
    }
  }

  @Test
  void punchingADroppedItemTakesItApartAtTheFirstLevel() {
    learn(1);
    cauldron();

    swingAtCauldron();

    assertThat(bench.count(Id.minecraft("cauldron"))).isZero();
    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(1);
  }

  @Test
  void titanFistsAtTheTopLevelReturnsMore() {
    learn(3);
    bench.upgrade("unarmed", TitanFists.class, 1);
    cauldron();

    swingAtCauldron();

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
  }

  @Test
  void anItemNobodyMayPickUpIsNeverTakenApart() {
    learn(3);
    cauldron();
    ItemEntityRef display = (ItemEntityRef) bench.world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof ItemEntityRef).findFirst().orElseThrow();
    display.setPickupDelay(Short.MAX_VALUE);

    swingAtCauldron();

    assertThat(display.isValid()).isTrue();
    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  @Test
  void anotherPlayersDropIsNeverTakenApart() {
    learn(3);
    cauldron();
    ItemEntityRef drop = (ItemEntityRef) bench.world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof ItemEntityRef).findFirst().orElseThrow();
    drop.setOwner(UUID.randomUUID());

    swingAtCauldron();

    assertThat(drop.isValid()).isTrue();
    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  @Test
  void aHoldingHandBreaksNothing() {
    learn(3);
    cauldron();
    bench.player.holding(FakeItem.of("stick"));

    swingAtCauldron();

    assertThat(bench.count(Id.minecraft("cauldron"))).isEqualTo(1);
  }
}
