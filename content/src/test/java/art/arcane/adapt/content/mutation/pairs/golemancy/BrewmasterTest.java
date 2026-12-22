package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.pairs.golemancy.BrewRecipes.Form;
import art.arcane.adapt.content.mutation.pairs.golemancy.BrewRecipes.State;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;

class BrewmasterTest extends GolemAbilityTest {
  private static final int Y = SignatureBench.Y;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBrewing.class;
  }

  @Override
  String partner() {
    return "brewing";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aRecipeSetFromSplashHealingTwoBrewsItFromWater() {
    learn(1);
    Brewmaster brewmaster = fast();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    stock(chest, 3, 3, 3, 3, 3, 3);
    FakeBrewingStand stand = stand(4, 1);

    PlayerInteractEvent set = setRecipe(4, 1, bottle("splash_potion", "strong_healing"));
    cycles(brewmaster, stand, 10);

    assertThat(set.useBlock()).isEqualTo(UseResult.DENY);
    assertThat(count(chest, "splash_potion", "strong_healing")).isEqualTo(3);
    assertThat(count(chest, "glistering_melon_slice", null)).isEqualTo(2);
    assertThat(count(chest, "gunpowder", null)).isEqualTo(2);
    assertThat(stand.bottle(0).isEmpty()).isTrue();
  }

  @Test
  void aWorkedStandIsStampedWithTheOwnerSoTheirBrewingPerksApply() {
    learn(1);
    Brewmaster brewmaster = fast();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    stock(chest, 3, 3, 3, 3, 3, 3);
    stand(4, 1);
    setRecipe(4, 1, bottle("splash_potion", "strong_healing"));
    try (MockedStatic<BlockOwners> owners = mockStatic(BlockOwners.class)) {
      brewmaster.pulse(bench.player);

      owners.verify(() -> BlockOwners.setOwner(any(BlockRef.class), eq(bench.player.uuid())));
    }
  }

  @Test
  void aLingeringRecipeWalksEveryStepToDragonBreath() {
    learn(1);
    Brewmaster brewmaster = fast();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    stock(chest, 3, 3, 3, 3, 3, 3);
    FakeBrewingStand stand = stand(4, 1);

    setRecipe(4, 1, bottle("lingering_potion", "long_poison"));
    cycles(brewmaster, stand, 12);

    assertThat(count(chest, "lingering_potion", "long_poison")).isEqualTo(3);
    assertThat(count(chest, "dragon_breath", null)).isEqualTo(2);
    assertThat(count(chest, "redstone", null)).isEqualTo(2);
  }

  @Test
  void aMissingIngredientPausesAtThatStepAndResumesWhenItArrives() {
    learn(1);
    Brewmaster brewmaster = fast();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    stock(chest, 3, 3, 0, 3, 3, 3);
    FakeBrewingStand stand = stand(4, 1);

    setRecipe(4, 1, bottle("potion", "strong_healing"));
    cycles(brewmaster, stand, 8);

    assertThat(stand.ingredient().isEmpty()).isTrue();
    assertThat(BrewRecipes.of(stand.bottle(0))).isEqualTo(new State(Form.POTION, "awkward"));
    assertThat(count(chest, "potion", "strong_healing")).isZero();

    chest.addItem(item("glistering_melon_slice", 3));
    cycles(brewmaster, stand, 8);

    assertThat(count(chest, "potion", "strong_healing")).isEqualTo(3);
  }

  @Test
  void aStandInsideAClaimYouCannotUseIsIgnored() {
    learn(1);
    Brewmaster brewmaster = fast();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    stock(chest, 3, 3, 3, 3, 3, 3);
    FakeBrewingStand stand = stand(4, 1);
    setRecipe(4, 1, bottle("splash_potion", "strong_healing"));
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      cycles(brewmaster, stand, 3);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(stand.bottle(0).isEmpty()).isTrue();
    assertThat(count(chest, "potion", "water")).isEqualTo(3);
  }

  @Test
  void levelOneTendsTwoStands() {
    learn(1);

    assertThat(tendedWithThreeStands()).isEqualTo(2);
  }

  @Test
  void levelThreeTendsAllThree() {
    learn(3);

    assertThat(tendedWithThreeStands()).isEqualTo(3);
  }

  private int tendedWithThreeStands() {
    Brewmaster brewmaster = fast();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    stock(chest, 9, 3, 3, 3, 3, 3);
    FakeBrewingStand[] stands = {stand(4, 1), stand(4, 3), stand(5, 2)};
    for (FakeBrewingStand stand : stands) {
      setRecipe(stand.block().pos().x(), stand.block().pos().z(), bottle("splash_potion", "strong_healing"));
    }
    brewmaster.pulse(bench.player);
    return filled(stands);
  }

  @Test
  void aPlainClickOrAWaterBottleSetsNothing() {
    learn(1);
    Brewmaster brewmaster = fast();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    stock(chest, 3, 3, 3, 3, 3, 3);
    FakeBrewingStand stand = stand(4, 1);

    bench.player.setSneaking(false);
    PlayerInteractEvent plain = click(4, 1, bottle("splash_potion", "strong_healing"));
    bench.player.setSneaking(true);
    PlayerInteractEvent water = click(4, 1, bottle("potion", "water"));
    brewmaster.pulse(bench.player);

    assertThat(plain.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(water.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(stand.bottle(0).isEmpty()).isTrue();
  }

  @Test
  void aStandOutOfAnyWorkingSorterReachIsNotSet() {
    learn(1);
    rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 30.5D, 0.5D);
    stand(4, 1);

    PlayerInteractEvent far = setRecipe(4, 1, bottle("splash_potion", "strong_healing"));

    assertThat(far.useBlock()).isEqualTo(UseResult.DEFAULT);
  }

  private Brewmaster fast() {
    Brewmaster brewmaster = handler(Brewmaster.class);
    brewmaster.getConfig().stepDelayMillis = 0L;
    return brewmaster;
  }

  /** The brewing stand's own work, as vanilla does it between two pulses: the ingredient turns every bottle and is used up. */
  private static void vanillaBrew(FakeBrewingStand stand) {
    ItemRef ingredient = stand.ingredient();
    if (ingredient.isEmpty()) {
      return;
    }
    for (int slot = 0; slot < FakeBrewingStand.BOTTLE_SLOTS; slot++) {
      State from = BrewRecipes.of(stand.bottle(slot));
      State to = from == null ? null : BrewRecipes.brew(from, ingredient.type());
      if (to != null) {
        stand.setBottle(slot, bottle(to.form().item().path(), to.potion()));
      }
    }
    stand.setIngredient(FakeItem.empty());
  }

  private void cycles(Brewmaster brewmaster, FakeBrewingStand stand, int count) {
    for (int i = 0; i < count; i++) {
      brewmaster.pulse(bench.player);
      vanillaBrew(stand);
    }
  }

  private PlayerInteractEvent setRecipe(int x, int z, ItemRef potion) {
    bench.player.setSneaking(true);
    return click(x, z, potion);
  }

  private PlayerInteractEvent click(int x, int z, ItemRef potion) {
    bench.player.holding(potion);
    BlockRef block = bench.world.blockAt(x, Y, z);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, potion, block,
        null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private FakeBrewingStand stand(int x, int z) {
    bench.world.set(x, Y, z, "brewing_stand");
    return bench.world.brewingStand(new BlockPos(x, Y, z));
  }

  private static int filled(FakeBrewingStand... stands) {
    int filled = 0;
    for (FakeBrewingStand stand : stands) {
      if (!stand.bottle(0).isEmpty()) {
        filled++;
      }
    }
    return filled;
  }

  /** Water, wart, melon, glowstone, gunpowder, blaze powder and the lingering extras, {@code amount} of each. */
  private static void stock(FakeContainer chest, int water, int wart, int melon, int glowstone, int gunpowder, int blaze) {
    chest.addItem(bottle("potion", "water", water));
    chest.addItem(item("nether_wart", wart));
    if (melon > 0) {
      chest.addItem(item("glistering_melon_slice", melon));
    }
    chest.addItem(item("glowstone_dust", glowstone));
    chest.addItem(item("gunpowder", gunpowder));
    chest.addItem(item("blaze_powder", blaze));
    chest.addItem(item("spider_eye", 3));
    chest.addItem(item("redstone", 3));
    chest.addItem(item("dragon_breath", 3));
  }

  private static int count(FakeContainer chest, String type, String potion) {
    int total = 0;
    for (ItemRef item : chest.contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(Id.minecraft(type))
          && (potion == null || Id.minecraft(potion).equals(item.potionContents().map(PotionContents::potion).orElse(null)))) {
        total += item.amount();
      }
    }
    return total;
  }

  private static FakeItem item(String type, int amount) {
    FakeItem item = FakeItem.of(type);
    item.setAmount(Math.max(1, amount));
    return item;
  }

  private static FakeItem bottle(String type, String potion) {
    return bottle(type, potion, 1);
  }

  private static FakeItem bottle(String type, String potion, int amount) {
    FakeItem bottle = item(type, amount);
    bottle.setPotionContents(PotionContents.of(Id.minecraft(potion)));
    return bottle;
  }

  /** A claim that keeps others out of what is inside it. */
  private static final class Claim implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.INTERACT && check != ProtectionCheck.ACCESS_CHEST;
    }
  }
}
