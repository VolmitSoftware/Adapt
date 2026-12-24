package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Kinetics, first ability: Vine Lash pulls a creature in and pays the next hit from food. */
class VineLashTest {
  @TempDir
  Path data;

  private HerbalismKineticsBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismKineticsBench(data);
    pair.mace();
    pair.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void theLashPullsACreatureToOneAndAHalfBlocksInFront() {
    pair.learn(AbilitySlot.FIRST, 1, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 7.5D);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      lash();

      assertThat(cues.sent(VineLash.CUE)).isTrue();
    }

    Vec3 pull = zombie.velocity();
    assertThat(pull.z() * 8D).isCloseTo(2D - 7.5D, within(0.01D));
    assertThat(pull.x()).isCloseTo(0D, within(0.01D));
  }

  @Test
  void aCreatureStandingInFrontOfABlockIsLashedToo() {
    pair.learn(AbilitySlot.FIRST, 1, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 3.5D);
    BlockRef wall = pair.bench.world.set(0, 62, 4, "stone").blockAt(0, 62, 4);

    pair.bench.adapt.post(new PlayerInteractEvent(pair.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        pair.bench.player.inventory().mainHand(), wall, BlockFace.NORTH, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(zombie.velocity().z()).isNegative();
  }

  @Test
  void aCreatureOutOfRangeIsNotLashedUntilTheRangeGrows() {
    pair.learn(AbilitySlot.FIRST, 1, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 11.5D);
    lash();
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);

    pair.learn(AbilitySlot.FIRST, 2, VineLash.class);
    lash();

    assertThat(zombie.velocity().z()).isLessThan(0D);
  }

  @Test
  void theSmashHeightIsBoughtWithFoodAndCappedByLevel() {
    pair.learn(AbilitySlot.FIRST, 1, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    lash();
    double before = pair.food();

    pair.bench.adapt.post(new PrePlayerAttackEntityEvent(pair.bench.player, zombie, true));

    assertThat(pair.bench.player.fallDistance()).isEqualTo(3F);
    assertThat(before - pair.food()).isCloseTo(6D, within(0.01D));
  }

  @Test
  void theTopLevelSmashesFromSevenBlocksOnAFullStomach() {
    VineLash lash = pair.learn(AbilitySlot.FIRST, 3, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    lash();

    pair.bench.adapt.post(new PrePlayerAttackEntityEvent(pair.bench.player, zombie, true));

    assertThat(pair.bench.player.fallDistance()).isEqualTo((float) lash.getConfig().maxHeightByLevel[2]);
  }

  @Test
  void aThinStomachBuysOnlyTheHeightItsSpareFoodPays() {
    pair.learn(AbilitySlot.FIRST, 3, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    pair.feed(12, 0F);
    lash();

    pair.bench.adapt.post(new PrePlayerAttackEntityEvent(pair.bench.player, zombie, true));

    assertThat(pair.bench.player.fallDistance()).isEqualTo(2F);
    assertThat(pair.food()).isCloseTo(8D, within(0.01D));
  }

  @Test
  void theFallIsResetOnceTheHitLandsSoNoFallDamageFollows() {
    pair.learn(AbilitySlot.FIRST, 2, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    lash();

    pair.attack(zombie, MaceSmash.MACE_DAMAGE);

    pair.bench.advance(1);
    assertThat(pair.bench.player.fallDistance()).isZero();
  }

  @Test
  void withoutAPreAttackEventTheSmashBonusIsAddedToTheHit() {
    pair.learn(AbilitySlot.FIRST, 1, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    lash();

    EntityDamageByEntityEvent hit = pair.hit(zombie, MaceSmash.MACE_DAMAGE);

    assertThat(hit.damage()).isCloseTo(MaceSmash.MACE_DAMAGE + MaceSmash.bonus(3D, 0), within(0.01D));
    assertThat(pair.bench.player.fallDistance()).isZero();
  }

  @Test
  void anUnmarkedHitIsPlainAndCostsNoFood() {
    pair.learn(AbilitySlot.FIRST, 3, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    double before = pair.food();

    EntityDamageByEntityEvent hit = pair.hit(zombie, MaceSmash.MACE_DAMAGE);

    assertThat(hit.damage()).isEqualTo(MaceSmash.MACE_DAMAGE);
    assertThat(pair.food()).isEqualTo(before);
  }

  @Test
  void aSmashOfTwoAndAHalfBlocksOrMoreReleasesCometOnTheModAndPaperPath() {
    pair.learn(AbilitySlot.FIRST, 3, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    FakeLiving bystander = pair.zombie(2.5D, 0.5D);
    lash();
    pair.bench.adapt.post(new PrePlayerAttackEntityEvent(pair.bench.player, zombie, true));

    pair.bench.adapt.post(new EntityAttemptSmashAttackEvent(pair.bench.player, zombie, pair.bench.player.inventory().mainHand(),
        true, UseResult.DEFAULT));
    pair.bench.advance(4);

    assertThat(bystander.velocity()).isNotEqualTo(Vec3.ZERO);
  }

  @Test
  void aSmashOfTwoAndAHalfBlocksOrMoreReleasesCometWhereNoSmashIsPosted() {
    pair.learn(AbilitySlot.FIRST, 3, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    FakeLiving bystander = pair.zombie(2.5D, 0.5D);
    lash();

    pair.hit(zombie, MaceSmash.MACE_DAMAGE);
    pair.bench.advance(4);

    assertThat(bystander.velocity()).isNotEqualTo(Vec3.ZERO);
    assertThat(pair.bench.player.fallDistance()).isZero();
  }

  @Test
  void aSmashOnAPlayerCountsAsAtMostFourBlocks() {
    pair.learn(AbilitySlot.FIRST, 3, VineLash.class);
    FakePlayer rival = pair.other("Rival", 0.5D, 5.5D);
    lash();

    assertThat(rival.velocity().z()).isLessThan(0D);
    pair.bench.adapt.post(new PrePlayerAttackEntityEvent(pair.bench.player, rival, true));

    assertThat(pair.bench.player.fallDistance()).isEqualTo(4F);
  }

  @Test
  void aRaisedShieldFacingTheLashBlocksIt() {
    pair.learn(AbilitySlot.FIRST, 3, VineLash.class);
    FakePlayer rival = pair.other("Rival", 0.5D, 5.5D);
    rival.moveTo(new Loc(pair.bench.world, 0.5D, 61D, 5.5D, 180F, 0F));
    rival.setBlocking(true);
    lash();

    assertThat(rival.velocity()).isEqualTo(Vec3.ZERO);
    pair.bench.adapt.post(new PrePlayerAttackEntityEvent(pair.bench.player, rival, true));
    assertThat(pair.bench.player.fallDistance()).isZero();
  }

  @Test
  void anotherPlayersPetIsNeverLashed() {
    pair.learn(AbilitySlot.FIRST, 3, VineLash.class);
    FakePlayer owner = pair.other("Owner", 5.5D, 0.5D);
    HerbalismMob wolf = HerbalismMob.pet(pair.bench.platform, owner, 0.5D, 5.5D);
    lash();

    assertThat(wolf.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theCooldownHoldsTheNextLash() {
    VineLash vine = pair.learn(AbilitySlot.FIRST, 1, VineLash.class);
    FakeLiving zombie = pair.zombie(0.5D, 5.5D);
    lash();
    zombie.setVelocity(Vec3.ZERO);

    lash();

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(pair.bench.ready(vine)).isFalse();
  }

  @Test
  void aWardenIsNotPulledButTheHitIsStillPaid() {
    pair.learn(AbilitySlot.FIRST, 1, VineLash.class);
    FakeLiving warden = pair.mob("warden", 0.5D, 5.5D, EntityTrait.MONSTER);
    lash();

    assertThat(warden.velocity()).isEqualTo(Vec3.ZERO);
    pair.bench.adapt.post(new PrePlayerAttackEntityEvent(pair.bench.player, warden, true));
    assertThat(pair.bench.player.fallDistance()).isEqualTo(3F);
  }

  @Test
  void aLashedSpearHitScoresAtLancersCap() {
    pair.learn(AbilitySlot.FIRST, 1, VineLash.class);
    pair.spear();
    FakeLiving first = pair.zombie(0.5D, 5.5D);
    double plain = pair.attack(first, 10D).damage();
    FakeLiving second = pair.zombie(0.5D, 5.5D);
    first.remove();
    double before = pair.food();
    lash();

    double charged = pair.attack(second, 10D).damage();

    assertThat(charged).isCloseTo(10D * (1D + pair.lancer.getBonusCap(1)), within(0.01D));
    assertThat(charged).isGreaterThan(plain);
    assertThat(before - pair.food()).isCloseTo(4D, within(0.01D));
  }

  private void lash() {
    pair.bench.adapt.post(new PlayerInteractEvent(pair.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        pair.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
