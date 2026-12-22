package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.herbalism.blocks.HerbalismFuel;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks Herbalism's base adaptations and kit classes expose to pair abilities. */
class HerbalismBaseHooksTest {
  private static final int Y = SignatureBench.Y;
  private static final Id BREAD = Id.minecraft("bread");
  private static final Id SEEDS = Id.minecraft("wheat_seeds");
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakePlayer player;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    player = bench.player;
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void nutritionReadsVanillaFoodPointsAndNothingForOtherItems() {
    assertThat(HerbalismHungryHippo.nutrition(BREAD)).isEqualTo(5);
    assertThat(HerbalismHungryHippo.nutrition(Id.minecraft("honey_bottle"))).isEqualTo(6);
    assertThat(HerbalismHungryHippo.nutrition(STONE)).isZero();
  }

  @Test
  void fractionalFeedPutsWholePointsOnTheBarAndTheRestIntoSaturation() {
    fed(10, 0F);

    HerbalismHungryHippo.feed(player, 2.5D, 1D);

    assertThat(player.foodLevel()).isEqualTo(12);
    assertThat(player.saturation()).isEqualTo(1.5F);

    HerbalismHungryHippo.feed(player, 30D, 30D);

    assertThat(player.foodLevel()).isEqualTo(20);
    assertThat(player.saturation()).isEqualTo(20F);
  }

  @Test
  void drainSpendsFoodAboveTheFloorAndRefusesBelowIt() {
    Adaptation<?> hippo = learn(HerbalismHungryHippo.ID, 1);
    fed(10, 0F);

    assertThat(HerbalismHungryHippo.drain(player, hippo, 2D, 6)).isTrue();
    assertThat(player.foodLevel()).isEqualTo(8);

    assertThat(HerbalismHungryHippo.drain(player, hippo, 3D, 6)).isFalse();
    assertThat(player.foodLevel()).isEqualTo(8);
  }

  @Test
  void saturationBonusFollowsTheHippoLevelForFoodOnly() {
    assertThat(HerbalismHungryHippo.saturationBonus(player, BREAD)).isZero();

    learn(HerbalismHungryHippo.ID, 3);

    assertThat(HerbalismHungryHippo.saturationBonus(player, BREAD)).isEqualTo(5D);
    assertThat(HerbalismHungryHippo.saturationBonus(player, STONE)).isZero();
  }

  @Test
  void anEatenBoonMealCountsAsEatenAndTakesTheHippoBonus() {
    fed(4, 0F);
    HerbalismBoonFood.eat(player, BREAD, 5, 6F);

    assertThat(player.foodLevel()).isEqualTo(9);
    assertThat(HerbalismBoonFood.eaten(player)).isEqualTo(9);

    learn(HerbalismHungryHippo.ID, 1);
    HerbalismBoonFood.eat(player, BREAD, 5, 6F);

    assertThat(player.foodLevel()).isEqualTo(17);
  }

  @Test
  void fuelIsTakenOnlyWhenTheWholeAmountIsHeld() {
    Adaptation<?> payer = learn(HerbalismHungryHippo.ID, 1);
    player.inventory().setItem(0, new FakeItem(SEEDS, 2));
    player.inventory().setItem(1, new FakeItem(WHEAT, 2));

    assertThat(HerbalismFuel.take(player, payer, 5)).isFalse();
    assertThat(player.inventory().contains(SEEDS, 2)).isTrue();

    assertThat(HerbalismFuel.take(player, payer, 3)).isTrue();
    assertThat(count(SEEDS) + count(WHEAT)).isEqualTo(1);

    HerbalismFuel fuel = (HerbalismFuel) SkillHost.of(bench.registry.getSkill(SkillHerbalism.ID)).getFuel();
    assertThat(fuel.spend(player, payer, 1)).isTrue();
    assertThat(count(SEEDS) + count(WHEAT)).isZero();
  }

  @Test
  void takeFromEmptiesUpToTheAmountOfCropsFromAContainer() {
    FakeInventory chest = new FakeInventory();
    chest.setItem(0, new FakeItem(SEEDS, 2));
    chest.setItem(1, new FakeItem(STONE, 8));
    chest.setItem(2, new FakeItem(WHEAT, 4));

    assertThat(HerbalismFuel.takeFrom(chest, 5)).isEqualTo(5);
    assertThat(HerbalismFuel.takeFrom(chest, 5)).isEqualTo(1);
    assertThat(chest.contains(STONE, 8)).isTrue();
  }

  @Test
  void anEffectMarkLastsWhileTheEffectDoesAndEndsOnDeath() {
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 2D, Y, 0D));
    cow.addEffect(EffectInstance.of(REGENERATION, 200, 0));
    HerbalismEffectMarks.mark(cow, REGENERATION, System.currentTimeMillis() + 10_000L);

    assertThat(HerbalismEffectMarks.marked(cow, REGENERATION)).isTrue();
    assertThat(HerbalismEffectMarks.marked(cow, Id.minecraft("speed"))).isFalse();

    cow.removeEffect(REGENERATION);
    assertThat(HerbalismEffectMarks.marked(cow, REGENERATION)).isFalse();

    cow.addEffect(EffectInstance.of(REGENERATION, 200, 0));
    HerbalismEffectMarks.mark(cow, REGENERATION, System.currentTimeMillis() + 10_000L);
    cow.setDead(true);
    assertThat(HerbalismEffectMarks.marked(cow, REGENERATION)).isFalse();
  }

  @Test
  void anExpiredMarkIsNotKept() {
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 2D, Y, 0D));
    cow.addEffect(EffectInstance.of(REGENERATION, 200, 0));
    HerbalismEffectMarks.mark(cow, REGENERATION, System.currentTimeMillis() - 1L);

    assertThat(HerbalismEffectMarks.marked(cow, REGENERATION)).isFalse();
  }

  @Test
  void advanceGrowsCropsOnFarmlandAndNetherWartOnly() {
    Adaptation<?> aura = learn(HerbalismGrowthAura.ID, 1);
    bench.world.set(1, Y - 1, 0, "farmland");
    crop(1, 0, "wheat", 2);
    bench.world.set(2, Y - 1, 0, "stone");
    crop(2, 0, "wheat", 2);
    bench.world.set(3, Y - 1, 0, "soul_sand");
    crop(3, 0, "nether_wart", 0);

    assertThat(HerbalismGrowables.advance(aura, player, block(1, 0), 3)).isTrue();
    assertThat(block(1, 0).state().age()).isEqualTo(5);
    assertThat(HerbalismGrowables.advance(aura, player, block(2, 0), 3)).isFalse();
    assertThat(block(2, 0).state().age()).isEqualTo(2);
    assertThat(HerbalismGrowables.advance(aura, player, block(3, 0), 9)).isTrue();
    assertThat(block(3, 0).state().age()).isEqualTo(block(3, 0).state().maxAge());
    assertThat(HerbalismGrowables.advance(aura, player, block(3, 0), 1)).isFalse();
  }

  @Test
  void restoredFoodIsNotCountedAsEaten() {
    fed(14, 0F);

    HerbalismBoonFood.restored(player, 4);

    assertThat(HerbalismBoonFood.eaten(player)).isEqualTo(10);
  }

  @Test
  void mayGrowAndAdvanceFollowTheProtectionChecks() {
    Adaptation<?> aura = learn(HerbalismGrowthAura.ID, 1);
    bench.world.set(1, Y - 1, 0, "farmland");
    crop(1, 0, "wheat", 2);

    assertThat(HerbalismGrowthPulses.mayGrow(aura, player, block(1, 0))).isTrue();

    bench.platform.protection().deny(true);

    assertThat(HerbalismGrowthPulses.mayGrow(aura, player, block(1, 0))).isFalse();
    assertThat(HerbalismGrowables.advance(aura, player, block(1, 0), 3)).isFalse();
    assertThat(block(1, 0).state().age()).isEqualTo(2);
  }

  @Test
  void harvestTakesARipeCropAndLeavesAnUnripeOne() {
    Adaptation<?> replant = learn(HerbalismReplant.ID, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));
    crop(1, 0, "wheat", 7);
    crop(2, 0, "wheat", 3);

    assertThat(HerbalismReplant.harvest(replant, player, block(1, 0))).isTrue();
    assertThat(block(1, 0).state().age() == 0 || block(1, 0).type().isAir()).isTrue();
    assertThat(HerbalismReplant.harvest(replant, player, block(2, 0))).isFalse();
    assertThat(block(2, 0).state().age()).isEqualTo(3);
  }

  @Test
  void auraReportsTheRunningGrowthAuraAboveItsFoodFloor() {
    assertThat(HerbalismGrowthPulses.aura(player)).isNull();

    HerbalismGrowthAura aura = (HerbalismGrowthAura) learn(HerbalismGrowthAura.ID, 3);
    fed(20, 0F);
    HerbalismGrowthPulses.Aura running = HerbalismGrowthPulses.aura(player);

    assertThat(running).isNotNull();
    assertThat(running.radius()).isEqualTo(aura.plan(player, 3).radius());
    assertThat(running.growthScale()).isEqualTo(aura.plan(player, 3).strength());
    assertThat(running.center().sameWorld(player.location())).isTrue();

    fed(aura.foodFloor(player), 0F);

    assertThat(HerbalismGrowthPulses.aura(player)).isNull();
  }

  @Test
  void planAtKeepsTheAurasReachButCostsNoHunger() {
    HerbalismGrowthAura aura = (HerbalismGrowthAura) learn(HerbalismGrowthAura.ID, 2);
    HerbalismGrowthPulses.Pulse own = aura.plan(player, 2);

    HerbalismGrowthPulses.Pulse node = aura.planAt(player, new Loc(bench.world, 20D, Y, 20D), 2);

    assertThat(node.radius()).isEqualTo(own.radius());
    assertThat(node.strength()).isEqualTo(own.strength());
    assertThat(node.foodCost()).isZero();
    assertThat(own.foodCost()).isPositive();
    assertThat(aura.foodFloor(player)).isEqualTo(10);
    assertThat(aura.center(player).sameWorld(player.location())).isTrue();
  }

  private Adaptation<?> learn(Id id, int level) {
    Adaptation<?> adaptation = bench.registry.getAdaptation(id);
    bench.profile.getData().getSkillLine("herbalism").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void fed(int food, float saturation) {
    player.setFoodLevel(food);
    player.setSaturation(saturation);
  }

  private int count(Id type) {
    int total = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }

  private void crop(int x, int z, String type, int age) {
    bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of(type).with("age", Integer.toString(age)));
  }

  private BlockRef block(int x, int z) {
    return bench.world.blockAt(x, Y, z);
  }
}
