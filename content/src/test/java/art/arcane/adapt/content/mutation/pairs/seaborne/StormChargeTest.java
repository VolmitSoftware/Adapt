package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Golemancy, first ability: Storm Charge calls Storm Strike's bolt on what your golems hit. */
class StormChargeTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillGolemancy.class, "golemancy");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void everyThirdHitOfAnIronGolemCallsABoltInDryWeatherAtLevelOne() {
    learn(1);
    double storm = SeaborneKit.stormDamage(sea.bench.player);
    FakeLiving zombie = sea.zombie(3D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, 2.5D, 0.5D);

      hit(golem, zombie);
      hit(golem, zombie);
      sea.bench.advance(1);
      assertThat(sea.bench.world.lightningStrikes()).isEmpty();

      hit(golem, zombie);
      sea.bench.advance(1);

      assertThat(SeaborneWet.isWet(sea.bench.player)).isFalse();
      assertThat(storm).isPositive();
      assertThat(sea.bench.world.lightningStrikes()).hasSize(1);
      assertThat(zombie.damageTaken()).isCloseTo(storm * 0.5D, within(1.0E-6D));
    }
  }

  @Test
  void aHigherLevelStrikesEverySecondHitAndHarder() {
    learn(3);
    double storm = SeaborneKit.stormDamage(sea.bench.player);
    FakeLiving zombie = sea.zombie(3D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, 2.5D, 0.5D);

      hit(golem, zombie);
      hit(golem, zombie);
      sea.bench.advance(1);

      assertThat(sea.bench.world.lightningStrikes()).hasSize(1);
      assertThat(zombie.damageTaken()).isCloseTo(storm, within(1.0E-6D));
    }
  }

  @Test
  void aCopperGolemStrikesOnEveryHit() {
    learn(1);
    FakeLiving zombie = sea.zombie(3D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D);

      hit(golem, zombie);
      sea.bench.advance(1);

      assertThat(sea.bench.world.lightningStrikes()).hasSize(1);
    }
  }

  @Test
  void aGolemThatCallsABoltIsChargedWithSpeedAndHitsHarder() {
    learn(1);
    FakeLiving zombie = sea.zombie(3D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D);
      assertThat(hit(golem, zombie).damage()).isCloseTo(10D, within(1.0E-9D));

      sea.bench.advance(1);

      assertThat(golem.hasEffect(SPEED)).isTrue();
      assertThat(hit(golem, zombie).damage()).isCloseTo(15D, within(1.0E-9D));
    }
  }

  @Test
  void theChargeLastsLongerAtHigherLevels() {
    learn(3);
    FakeLiving zombie = sea.zombie(3D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D);

      hit(golem, zombie);
      sea.bench.advance(1);

      assertThat(speedTicks(golem)).isEqualTo(360);
    }
  }

  @Test
  void theFirstLevelChargeIsEightSeconds() {
    learn(1);
    FakeLiving zombie = sea.zombie(3D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D);

      hit(golem, zombie);
      sea.bench.advance(1);

      assertThat(speedTicks(golem)).isEqualTo(160);
    }
  }

  @Test
  void theOwnersBoltsAreCappedAtFourPerSecondAcrossGolems() {
    learn(1);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      for (int i = 0; i < 6; i++) {
        SeaMob golem = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D + i);
        hit(golem, sea.bench.world.add(mobAt(3D, 0.5D + i)));
      }
      sea.bench.advance(1);

      assertThat(sea.bench.world.lightningStrikes()).hasSize(4);
    }
  }

  @Test
  void farmedMobsAreNeverStruckAndTheGolemIsNotCharged() {
    learn(3);
    FakeLiving farmed = sea.zombie(3D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D);

      hit(golem, farmed);
      sea.bench.advance(1);

      assertThat(sea.bench.world.lightningStrikes()).isEmpty();
      assertThat(farmed.damageTaken()).isZero();
      assertThat(golem.hasEffect(SPEED)).isFalse();
    }
  }

  @Test
  void aGolemNeverStrikesAPlayerAndAStrangersGolemCallsNothing() {
    learn(3);
    FakePlayer rival = sea.bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = sea.zombie(5D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob own = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D);
      SeaMob stranger = fleet.stranger(GolemBody.COPPER, 4.5D, 0.5D);

      hit(own, rival);
      hit(stranger, zombie);
      sea.bench.advance(1);

      assertThat(sea.bench.world.lightningStrikes()).isEmpty();
      assertThat(rival.damageTaken()).isZero();
      assertThat(zombie.damageTaken()).isZero();
    }
  }

  @Test
  void withoutTheAbilityTheGolemHitsPlainly() {
    sea.mutateOnly();
    FakeLiving zombie = sea.zombie(3D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D);

      assertThat(hit(golem, zombie).damage()).isCloseTo(10D, within(1.0E-9D));
      sea.bench.advance(1);

      assertThat(sea.bench.world.lightningStrikes()).isEmpty();
    }
  }

  private void learn(int level) {
    sea.ability(AbilitySlot.FIRST, level, StormCharge.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
  }

  private SeaMob mobAt(double x, double z) {
    SeaMob zombie = new SeaMob(Id.minecraft("zombie"), new Loc(sea.bench.world, x, SignatureBench.Y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  private static int speedTicks(SeaMob golem) {
    return golem.effects().stream().filter((EffectInstance effect) -> effect.type().equals(SPEED))
        .mapToInt(EffectInstance::durationTicks).max().orElse(0);
  }

  private EntityDamageByEntityEvent hit(SeaMob golem, EntityRef victim) {
    return sea.bench.adapt.post(new EntityDamageByEntityEvent(victim, golem, golem, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
  }
}
