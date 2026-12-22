package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Herbalism, third ability: Threshing Wind spends produce to launch the player for a smash. */
class ThreshingWindTest {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id SEEDS = Id.minecraft("wheat_seeds");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "herbalism", SkillHerbalism.class);
    k.holdMace();
    k.bench.player.setOnGround(true);
    k.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aLaunchSpendsEightProduceAtTheFirstLevel() {
    k.learn(AbilitySlot.THIRD, 1, ThreshingWind.class);
    give(5, "wheat", 10);

    launch();

    assertThat(k.bench.count(WHEAT)).isEqualTo(2);
    assertThat(k.bench.player.velocity().y()).isCloseTo(ThreshingWind.launchSpeed(7D), within(1.0E-9D));
  }

  @Test
  void theTopLevelCostsFourAndThrowsHigher() {
    k.learn(AbilitySlot.THIRD, 3, ThreshingWind.class);
    give(5, "wheat", 10);

    launch();

    assertThat(k.bench.count(WHEAT)).isEqualTo(6);
    double speed = k.bench.player.velocity().y();
    assertThat(speed).isCloseTo(ThreshingWind.launchSpeed(11D), within(1.0E-9D));
    assertThat(ThreshingWind.apex(speed)).isCloseTo(11D, within(0.01D));
    assertThat(speed).isGreaterThan(ThreshingWind.launchSpeed(7D));
  }

  @Test
  void seedsCountAsHalf() {
    k.learn(AbilitySlot.THIRD, 3, ThreshingWind.class);
    give(5, "wheat_seeds", 8);

    launch();

    assertThat(k.bench.count(SEEDS)).isZero();
    assertThat(k.bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void tooLittleProduceLaunchesNothingAndSpendsNothing() {
    ThreshingWind ability = k.learn(AbilitySlot.THIRD, 3, ThreshingWind.class);
    give(5, "wheat_seeds", 7);

    launch();

    assertThat(k.bench.count(SEEDS)).isEqualTo(7);
    assertThat(k.bench.player.velocity().y()).isZero();
    assertThat(k.bench.ready(ability)).isTrue();
  }

  @Test
  void thePlanTakesProduceBeforeSeeds() {
    List<Id> produce = List.of(WHEAT);
    List<Id> seeds = List.of(SEEDS);
    List<ItemRef> items = new ArrayList<>(List.of(
        FakeItem.of("wheat_seeds").copyWithAmount(10), FakeItem.of("wheat").copyWithAmount(3)));

    Map<Id, Integer> take = ThreshingWind.plan(items, produce, seeds, 4);

    assertThat(take).containsEntry(WHEAT, 3).containsEntry(SEEDS, 2);
    assertThat(ThreshingWind.plan(items, produce, seeds, 9)).isNull();
  }

  @Test
  void theLandingAfterALaunchTakesNoFallDamageOnce() {
    k.learn(AbilitySlot.THIRD, 1, ThreshingWind.class);
    give(5, "wheat", 16);

    launch();
    move(false);
    move(true);

    assertThat(fall().isCancelled()).isTrue();
    k.bench.advance(1);
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void aLaunchKeepsTheFallHeightForTheSmash() {
    k.learn(AbilitySlot.THIRD, 1, ThreshingWind.class);
    give(5, "wheat", 16);
    k.bench.player.setFallDistance(3F);

    launch();

    assertThat(k.bench.player.fallDistance()).isEqualTo(3F);
  }

  @Test
  void dyingDropsTheWaiver() {
    k.learn(AbilitySlot.THIRD, 1, ThreshingWind.class);
    give(5, "wheat", 16);
    launch();

    k.bench.adapt.post(new PlayerDeathEvent(k.bench.player, null, null, null, DamageCause.VOID, new ArrayList<>(), 0,
        false, false, 0, 0, 0));

    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void changingWorldDropsTheWaiver() {
    k.learn(AbilitySlot.THIRD, 1, ThreshingWind.class);
    give(5, "wheat", 16);
    launch();

    k.bench.adapt.post(new PlayerChangedWorldEvent(k.bench.player, k.bench.world));

    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void noLaunchWhileGlidingSwimmingOrRiding() {
    k.learn(AbilitySlot.THIRD, 3, ThreshingWind.class);
    give(5, "wheat", 16);

    k.bench.player.setGliding(true);
    launch();
    k.bench.player.setGliding(false);
    k.bench.player.setSwimming(true);
    launch();
    k.bench.player.setSwimming(false);
    FakeLiving horse = k.bench.world.add(new FakeLiving(Id.minecraft("horse"), k.bench.player.location()));
    horse.addPassenger(k.bench.player);
    launch();

    assertThat(k.bench.count(WHEAT)).isEqualTo(16);
    assertThat(k.bench.player.velocity().y()).isZero();
  }

  @Test
  void standingUpLaunchesNothing() {
    k.learn(AbilitySlot.THIRD, 1, ThreshingWind.class);
    give(5, "wheat", 16);
    k.bench.player.setSneaking(false);

    launch();

    assertThat(k.bench.count(WHEAT)).isEqualTo(16);
  }

  @Test
  void theCooldownHoldsTheNextLaunch() {
    ThreshingWind ability = k.learn(AbilitySlot.THIRD, 1, ThreshingWind.class);
    give(5, "wheat", 32);

    launch();
    k.bench.player.setVelocity(Vec3.ZERO);
    launch();

    assertThat(k.bench.ready(ability)).isFalse();
    assertThat(k.bench.count(WHEAT)).isEqualTo(24);
    assertThat(k.bench.player.velocity().y()).isZero();
  }

  @Test
  void theGustPushesACreatureButNotAnotherPlayersPet() {
    k.learn(AbilitySlot.THIRD, 1, ThreshingWind.class);
    give(5, "wheat", 16);
    FakeLiving zombie = k.zombie(2D, 0.5D);
    FakePlayer stranger = k.bench.platform.player("Stranger", 20D, SignatureBench.Y, 0D);
    FakeLiving pet = k.bench.world.add(new FakeLiving(Id.minecraft("wolf"),
        new Loc(k.bench.world, -1.5D, SignatureBench.Y, 0.5D)));
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(stranger.uuid());

    launch();
    k.bench.advance(1);

    assertThat(zombie.velocity().x()).isGreaterThan(0D);
    assertThat(pet.velocity().lengthSquared()).isZero();
  }

  private void launch() {
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private void give(int slot, String item, int count) {
    k.bench.player.inventory().setItem(slot, FakeItem.of(item).copyWithAmount(count));
  }

  private void move(boolean onGround) {
    k.bench.player.setOnGround(onGround);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at.add(0D, onGround ? -1D : 1D, 0D)));
  }

  private EntityDamageEvent fall() {
    return k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D, null));
  }
}
