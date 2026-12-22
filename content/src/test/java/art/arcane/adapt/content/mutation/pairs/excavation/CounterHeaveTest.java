package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Excavation leading Blocking, first ability: Counter Heave banks Braces on blocked hits and slams them back. */
class CounterHeaveTest {
  private static final int Y = SignatureBench.Y;
  private static final double EDGE = 1.0E-6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Landshaper landshaper;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBlocking.class));
    bench.player.holding(FakeItem.of("stick"));
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    for (int x = -4; x <= 4; x++) {
      for (int z = -3; z <= 20; z++) {
        bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "blocking", AbilitySlot.FIRST, level, Map.of());
    landshaper = Ground.landshaper(bench);
  }

  private FakeLiving zombie(double z) {
    return Ground.hostile(bench, landshaper, 0.5D, Y, z);
  }

  private double base() {
    return landshaper.slamDamage(bench.player);
  }

  /** The shield blocks a hit from the attacker. */
  private void block(LivingRef attacker) {
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setBlocking(true);
    BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY, base -> base));
  }

  /** The shield goes up and takes one hit from the attacker inside the perfect guard window. */
  private void parry(LivingRef attacker) {
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setBlocking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.OFF_HAND,
        bench.player.inventory().offHand(), bench.world.blockAt(0, Y - 1, 1), BlockFace.UP, new Vec3(0.5D, Y, 1.5D),
        UseResult.DEFAULT, UseResult.DEFAULT));
    BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY, base -> base));
  }

  private void lower() {
    bench.player.setBlocking(false);
    bench.adapt.post(new PlayerStopUsingItemEvent(bench.player, bench.player.inventory().offHand(), 40));
  }

  @Test
  void aPerfectGuardSlamsTheAttackerWithoutStartingTheSlamCooldown() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);

    parry(attacker);

    assertThat(attacker.damageTaken()).isCloseTo(base() * 1.4D, within(EDGE));
    assertThat(landshaper.slamRemaining(bench.player.uuid())).isZero();
  }

  @Test
  void eachBlockedHitAddsABraceAndTheSlamHitsFortyPercentHarderForEach() {
    learn(1);
    FakeLiving first = zombie(3.5D);
    block(first);
    block(first);

    FakeLiving attacker = zombie(5.5D);
    bench.advance(30);
    parry(attacker);

    assertThat(attacker.damageTaken()).as("two blocks and the parry's own hit make three Braces")
        .isCloseTo(base() * (1D + (0.4D * 3D)), within(EDGE));
  }

  @Test
  void theBankStopsAtTheLevelsCap() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);
    for (int hit = 0; hit < 6; hit++) {
      block(attacker);
    }
    FakeLiving target = zombie(6.5D);
    bench.advance(50);
    parry(target);

    assertThat(target.damageTaken()).isCloseTo(base() * (1D + (0.4D * 3D)), within(EDGE));
  }

  @Test
  void theTopLevelBanksFiveAndTheLineRunsTwoBlocksLongerForEach() {
    learn(3);
    FakeLiving feeder = zombie(3.5D);
    for (int hit = 0; hit < 6; hit++) {
      block(feeder);
    }
    FakeLiving near = zombie(3.5D);
    FakeLiving far = zombie(15.5D);
    bench.advance(50);

    parry(near);

    assertThat(near.damageTaken()).isCloseTo(base() * (1D + (0.4D * 5D)), within(EDGE));
    assertThat(far.damageTaken()).as("six base blocks and two per Brace reach sixteen").isGreaterThan(0D);
  }

  @Test
  void aLineWithoutBracesStopsAtLandshapersLength() {
    learn(1);
    FakeLiving near = zombie(3.5D);
    FakeLiving far = zombie(12.5D);

    parry(near);

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void loweringAFullShieldFiresTheSlam() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);
    block(attacker);
    block(attacker);
    block(attacker);
    assertThat(attacker.damageTaken()).isZero();

    lower();

    assertThat(attacker.damageTaken()).isCloseTo(base() * (1D + (0.4D * 3D)), within(EDGE));
  }

  @Test
  void loweringAShieldThatIsNotFullFiresNothing() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);
    block(attacker);
    block(attacker);

    lower();

    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void aFullBankDazesAMobTheSlamHits() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);
    block(attacker);
    block(attacker);
    FakeMob target = new FakeMob(Id.minecraft("zombie"), new Loc(bench.world, 0.5D, Y, 5.5D));
    target.trait(EntityTrait.MONSTER);
    target.trait(EntityTrait.ENEMY);
    bench.world.add(target);
    bench.advance(30);

    parry(attacker);

    assertThat(target.damageTaken()).isGreaterThan(0D);
    assertThat(Roots.dazed(target)).isTrue();
  }

  @Test
  void aFullBankSlowsAndWeakensAPlayerTheSlamHits() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);
    block(attacker);
    block(attacker);
    bench.advance(30);

    parry(attacker);

    assertThat(attacker.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(attacker.hasEffect(Id.minecraft("weakness"))).isTrue();
  }

  @Test
  void aBankThatIsNotFullDoesNotStagger() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);

    parry(attacker);

    assertThat(Roots.dazed(attacker)).isFalse();
  }

  @Test
  void farmedMobsBankNothing() {
    learn(1);
    FakeLiving farmed = zombie(3.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    block(farmed);
    block(farmed);
    block(farmed);
    FakeLiving attacker = zombie(5.5D);
    bench.advance(30);

    parry(attacker);

    assertThat(attacker.damageTaken()).isCloseTo(base() * 1.4D, within(EDGE));
  }

  @Test
  void aSecondPerfectGuardSlamWithinTwoSecondsDoesNotFire() {
    learn(1);
    FakeLiving first = zombie(3.5D);
    FakeLiving second = Ground.hostile(bench, landshaper, 3.5D, Y, 2.5D);

    parry(first);
    parry(second);

    assertThat(first.damageTaken()).isGreaterThan(0D);
    assertThat(second.damageTaken()).isZero();
  }

  @Test
  void aPerfectGuardSlamAgainOnceTheGapHasPassed() throws InterruptedException {
    learn(1);
    FakeLiving first = zombie(3.5D);
    FakeLiving second = Ground.hostile(bench, landshaper, 3.5D, Y, 2.5D);
    parry(first);

    Thread.sleep(2100L);
    parry(second);

    assertThat(second.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void bracesDecayOneEveryFourSecondsOnceYouStopBlocking() {
    learn(3);
    FakeLiving feeder = zombie(3.5D);
    for (int hit = 0; hit < 3; hit++) {
      block(feeder);
    }
    bench.advance(170);
    FakeLiving attacker = zombie(5.5D);

    parry(attacker);

    assertThat(attacker.damageTaken()).as("three banked, two decayed, one from the parry itself")
        .isCloseTo(base() * (1D + (0.4D * 2D)), within(EDGE));
  }

  @Test
  void placedGroundBanksNothingAndFiresNothing() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(0, Y - 1, 0), bench.player);

      parry(attacker);

      assertThat(attacker.damageTaken()).isZero();
    } finally {
      store.uninstall();
    }
  }

  @Test
  void theSlamWearsTheShieldFourPoints() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);

    parry(attacker);

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(4);
  }

  @Test
  void anAttackerBehindTheShieldIsStillSlammedFromTheFeet() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);

    parry(attacker);
    bench.advance(1);

    assertThat(attacker.damageTaken()).isGreaterThan(0D);
    assertThat(attacker.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void noHitsMeansNoSlamEvenWithTheShieldUp() {
    learn(1);
    FakeLiving attacker = zombie(3.5D);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setBlocking(true);

    lower();

    assertThat(attacker.damageTaken()).isZero();
  }
}
