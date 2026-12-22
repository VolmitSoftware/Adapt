package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemComponents;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeUseTimes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Chronos, second ability: Practiced Hands hurries the food, crossbows and shields you crafted. */
class PracticedHandsTest {
  @TempDir
  Path data;

  private CraftingBench craft;
  private FakeUseTimes uses;
  private FakeItemComponents components;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillChronos.class, "chronos");
    craft.bench.platform.items().edible("golden_apple").edible("dried_kelp");
    uses = FakeUseTimes.install();
    components = FakeItemComponents.install();
  }

  @AfterEach
  void stop() {
    components.close();
    uses.close();
    craft.close();
  }

  @Test
  void craftedFoodEatsInTheTopLevelShare() {
    learn(3);
    use(marked("golden_apple"));

    assertThat(uses.useRemaining(craft.bench.player)).isEqualTo(13);
  }

  @Test
  void quickFoodNeverDropsBelowTheFloor() {
    learn(3);
    use(marked("dried_kelp"));

    assertThat(uses.useRemaining(craft.bench.player)).isEqualTo(12);
  }

  @Test
  void aHitMidMealPutsTheRestBackAtVanillaSpeed() {
    learn(3);
    use(marked("golden_apple"));
    craft.bench.advance(5);

    craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, FinalDamage.IDENTITY));

    assertThat(uses.useRemaining(craft.bench.player)).isEqualTo(32 - (int) Math.round(5D / 13D * 32D));
  }

  @Test
  void aCraftedCrossbowLoadsFaster() {
    learn(1);
    use(marked("crossbow"));

    assertThat(uses.useRemaining(craft.bench.player)).isEqualTo(28 - (25 - 20));
  }

  @Test
  void quickChargeShortensTheBaseTheShareAppliesTo() {
    learn(3);
    ItemRef crossbow = marked("crossbow");
    crossbow.setEnchantment(Id.minecraft("quick_charge"), 2);
    use(crossbow);

    assertThat(uses.useRemaining(craft.bench.player)).isEqualTo(18 - (15 - 9));
  }

  @Test
  void aCraftedShieldBlocksAtOnceFromTheSecondLevelUntilLowered() {
    learn(2);
    ItemRef shield = marked("shield");
    use(shield);

    ItemComponentPort.BlocksAttacksSpec spec = components.blocking(shield);
    assertThat(spec).isNotNull();
    assertThat(spec.blockDelaySeconds()).isZero();

    craft.bench.adapt.post(new PlayerStopUsingItemEvent(craft.bench.player, shield, 0));
    assertThat(components.blocking(shield)).isNull();
  }

  @Test
  void theFirstLevelLeavesTheShieldAlone() {
    learn(1);
    ItemRef shield = marked("shield");
    use(shield);

    assertThat(components.blocking(shield)).isNull();
  }

  @Test
  void foodSomeoneElseCraftedEatsAtVanillaSpeed() {
    learn(3);
    FakePlayer other = craft.bench.platform.player("Other", 0.5D, 61D, 2.5D);
    ItemRef apple = FakeItem.of("golden_apple");
    Forging.stamp(apple, other);
    use(apple);

    assertThat(uses.useRemaining(craft.bench.player)).isEqualTo(-1);
  }

  @Test
  void craftingFoodStampsTheCrafter() {
    learn(1);
    PrepareItemCraftEvent prepare = craft.bench.adapt.post(new PrepareItemCraftEvent(craft.bench.player,
        List.of(FakeItem.of("apple"), FakeItem.of("gold_ingot")), Id.minecraft("golden_apple"),
        CraftItemEvent.RecipeKind.SHAPED, false, FakeItem.of("golden_apple")));

    assertThat(Forging.craftedBy(prepare.result(), craft.bench.player)).isTrue();
  }

  private void learn(int level) {
    craft.ability(AbilitySlot.SECOND, level, PracticedHands.class);
  }

  private ItemRef marked(String type) {
    ItemRef item = FakeItem.of(type);
    Forging.stamp(item, craft.bench.player);
    return item;
  }

  private void use(ItemRef item) {
    craft.bench.player.holding(item);
    craft.bench.player.setActiveItem(item);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        item, null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
