package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Crafting, third ability: Green Poultice is crafted from flowers and heals over a second. */
class GreenPoulticeTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id HUNGER = Id.minecraft("hunger");

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean learned;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theRecipeYieldsTwoPoulticesAtLevelOneAndThreeAtLevelThree() {
    learn(1);
    assertThat(craft().amount()).isEqualTo(2);
    assertThat(GreenPoultice.is(craft())).isTrue();

    learn(3);
    assertThat(craft().amount()).isEqualTo(3);
  }

  @Test
  void theRecipeIsPaperTwoFlowersAndBoneMeal() {
    learn(1);

    RecipeSpec recipe = bench.platform.recipes().spec(GreenPoultice.RECIPE);

    assertThat(recipe).isInstanceOf(RecipeSpec.Shapeless.class);
    assertThat(((RecipeSpec.Shapeless) recipe).ingredients()).hasSize(4);
  }

  @Test
  void pressingHealsTheLevelAmountOverTwentyTicks() {
    learn(2);
    bench.player.setHealth(5D);
    bench.player.holding(craft());

    press(bench.player.inventory().mainHand());

    assertThat(bench.player.health()).isLessThan(11D);
    bench.advance(20);
    assertThat(bench.player.health()).isEqualTo(11D);
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(1);
  }

  @Test
  void pressingClearsPoisonWitherAndHunger() {
    learn(1);
    bench.player.addEffect(EffectInstance.of(POISON, 400, 0));
    bench.player.addEffect(EffectInstance.of(WITHER, 400, 0));
    bench.player.addEffect(EffectInstance.of(HUNGER, 400, 0));
    bench.player.holding(craft());

    press(bench.player.inventory().mainHand());

    assertThat(bench.player.hasEffect(POISON)).isFalse();
    assertThat(bench.player.hasEffect(WITHER)).isFalse();
    assertThat(bench.player.hasEffect(HUNGER)).isFalse();
  }

  @Test
  void aSecondPressInsideTheCooldownIsRefused() {
    learn(1);
    bench.player.setHealth(2D);
    ItemRef stack = craft();
    bench.player.holding(stack);

    press(bench.player.inventory().mainHand());
    bench.advance(20);
    double afterFirst = bench.player.health();
    press(bench.player.inventory().mainHand());
    bench.advance(20);

    assertThat(bench.player.health()).isEqualTo(afterFirst);
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(1);
    assertThat(bench.player.hasCooldown(GreenPoultice.PAPER)).isTrue();
  }

  @Test
  void aPoulticeDoesNothingWithoutTheAbility() {
    learn(1);
    ItemRef poultice = craft();
    learn(0);
    bench.player.setHealth(5D);
    bench.player.holding(poultice);

    PlayerInteractEvent click = press(poultice);
    bench.advance(20);

    assertThat(click.useItem()).isNotEqualTo(UseResult.DENY);
    assertThat(bench.player.health()).isEqualTo(5D);
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(poultice.amount());
  }

  @Test
  void plainPaperIsNotAPoultice() {
    learn(1);
    bench.player.setHealth(5D);
    ItemRef paper = new FakeItem(GreenPoultice.PAPER, 4);
    bench.player.holding(paper);

    press(paper);
    bench.advance(20);

    assertThat(bench.player.health()).isEqualTo(5D);
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(4);
  }

  private void learn(int level) {
    if (learned) {
      bench.kit.learn("herbalism", "crafting", AbilitySlot.THIRD, level);
    } else {
      bench.ability("herbalism", "crafting", AbilitySlot.THIRD, level);
      learned = true;
    }
  }

  private ItemRef craft() {
    ItemRef shown = bench.platform.recipes().spec(GreenPoultice.RECIPE).result().copy();
    List<ItemRef> grid = List.of(new FakeItem(GreenPoultice.PAPER, 1), FakeItem.of("poppy"), FakeItem.of("dandelion"),
        FakeItem.of("bone_meal"));
    return bench.adapt.post(new PrepareItemCraftEvent(bench.player, grid, GreenPoultice.RECIPE,
        CraftItemEvent.RecipeKind.SHAPELESS, false, shown)).result();
  }

  private PlayerInteractEvent press(ItemRef held) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, held,
        null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
