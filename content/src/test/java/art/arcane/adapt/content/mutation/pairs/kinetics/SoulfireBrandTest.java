package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Nether, second ability: Soulfire Brand burns what a run or a smash hits, fire-immune or not. */
class SoulfireBrandTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aRunningSpearHitSetsAnOrdinaryTargetAblazeWithoutFireBlocks() {
    k.learn(AbilitySlot.SECOND, 1, SoulfireBrand.class);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 2.5D);

    runningHit(zombie, 10D);

    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(80);
    assertThat(NetherBurn.state(zombie)).isNull();
    assertThat(k.bench.world.blockAt(0, Y, 2).type()).isNotEqualTo(Id.minecraft("fire"));
  }

  @Test
  void aSlowSpearHitBrandsNothing() {
    k.learn(AbilitySlot.SECOND, 1, SoulfireBrand.class);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 2.5D);

    k.bench.kit.hit(k.bench.player, zombie, 10D, false);

    assertThat(zombie.fireTicks()).isZero();
  }

  @Test
  void aBlazeTakesTheSoulBurnThatItsImmunityDoesNotStop() {
    k.learn(AbilitySlot.SECOND, 1, SoulfireBrand.class);
    k.holdSpear();
    FakeLiving blaze = k.bench.world.add(new FakeLiving(Id.minecraft("blaze"), new Loc(k.bench.world, 0.5D, Y, 2.5D)));

    runningHit(blaze, 10D);

    assertThat(NetherBurn.state(blaze)).isNotNull();
    assertThat(NetherBurn.state(blaze).dps()).isCloseTo(1D, within(1.0E-9D));
    double health = blaze.health();
    k.bench.advance(25);
    assertThat(blaze.health()).isLessThan(health);
  }

  @Test
  void theTopLevelBurnsLongerAndHurtsImmuneCreaturesMore() {
    k.learn(AbilitySlot.SECOND, 3, SoulfireBrand.class);
    k.holdSpear();
    FakeLiving blaze = k.bench.world.add(new FakeLiving(Id.minecraft("blaze"), new Loc(k.bench.world, 0.5D, Y, 2.5D)));
    FakeLiving zombie = k.zombie(1.5D, 2.5D);

    runningHit(blaze, 10D);
    runningHit(zombie, 10D);

    assertThat(NetherBurn.state(blaze).dps()).isCloseTo(2D, within(1.0E-9D));
    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(160);
  }

  @Test
  void aLandedMaceSmashBrandsItsTarget() {
    k.learn(AbilitySlot.SECOND, 1, SoulfireBrand.class);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(80);
  }

  @Test
  void aBurningTargetTakesMoreFromMaceAndSpearButTheBrandingHitDoesNot() {
    k.learn(AbilitySlot.SECOND, 1, SoulfireBrand.class);
    k.holdSpear();
    FakeLiving burning = k.zombie(1.5D, 0.5D);
    FakeLiving clear = k.zombie(3.5D, 0.5D);
    burning.setFireTicks(100);

    double spear = k.bench.adapt.post(k.damage(burning, "player_attack", 10D)).damage();
    k.holdMace();
    double mace = k.bench.adapt.post(k.damage(burning, "player_attack", 10D)).damage();
    double unlit = k.bench.adapt.post(k.damage(clear, "player_attack", 10D)).damage();

    assertThat(spear).isCloseTo(12D, within(1.0E-9D));
    assertThat(mace).isCloseTo(12D, within(1.0E-9D));
    assertThat(unlit).isCloseTo(10D, within(1.0E-9D));
    k.holdSpear();
    FakeLiving branded = k.zombie(5.5D, 0.5D);
    assertThat(runningHit(branded, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aSeveredBrandNoLongerBoosts() {
    k.learn(AbilitySlot.SECOND, 1, SoulfireBrand.class);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    runningHit(zombie, 10D);
    k.bench.advance(2);
    zombie.setFireTicks(0);

    assertThat(k.bench.adapt.post(k.damage(zombie, "player_attack", 10D)).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aPlayerBurnsNormallyAndTakesAtMostFifteenPercentMore() {
    k.learn(AbilitySlot.SECOND, 3, SoulfireBrand.class);
    k.holdSpear();
    FakePlayer other = k.bench.platform.player("Other", 0.5D, Y, 2.5D);

    runningHit(other, 10D);
    k.bench.advance(2);
    double bonus = k.bench.adapt.post(k.damage(other, "player_attack", 10D)).damage();

    assertThat(other.fireTicks()).isGreaterThanOrEqualTo(160);
    assertThat(NetherBurn.state(other)).isNull();
    assertThat(bonus).isCloseTo(11.5D, within(1.0E-9D));
  }

  private EntityDamageByEntityEvent runningHit(FakeLiving target, double damage) {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));
    return k.bench.adapt.post(k.damage(target, "player_attack", damage));
  }
}
