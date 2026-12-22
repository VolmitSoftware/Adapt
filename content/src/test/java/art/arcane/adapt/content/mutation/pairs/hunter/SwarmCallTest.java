package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Herbalism, first ability: Swarm Call conjures bees out of a plant to sting whoever hits you. */
class SwarmCallTest {
  private static final Id BEE = Id.minecraft("bee");
  private static final Id POISON = Id.minecraft("poison");
  private static final int FIRST_SECOND = 20;
  private static final int WHOLE_SWARM = 130;

  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "herbalism", SkillHerbalism.class);
    hunter.bench.world.spawns(BEE, (Loc at) -> {
      HunterMob bee = new HunterMob(BEE, at);
      bee.setHealth(10D);
      return bee;
    });
  }

  @AfterEach
  void stop() {
    SummonedBees.forget(hunter.bench.player.uuid());
    hunter.close();
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.FIRST, level);
    hunter.bench.upgrade("herbalism", Wildgrowth.class, 1);
  }

  private void plant() {
    hunter.bench.world.set(2, 60, 0, "grass_block");
  }

  private HunterMob target(double x, double z) {
    HunterMob zombie = hunter.zombie(x, z);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 500D);
    zombie.setHealth(500D);
    return zombie;
  }

  private List<HunterMob> conjured() {
    List<HunterMob> bees = new ArrayList<>();
    for (EntityRef entity : hunter.bench.player.nearbyEntities(40D, 40D, 40D)) {
      if (entity instanceof HunterMob mob && SummonedBees.isSummoned(mob) && mob.isValid()) {
        bees.add(mob);
      }
    }
    return bees;
  }

  @Test
  void aMobHitNearAPlantConjuresBeesThatStingItThreeTimesASecond() {
    learn(1);
    plant();
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(FIRST_SECOND);

    assertThat(conjured()).hasSize(3);
    assertThat(zombie.damageTaken()).isCloseTo(6D, within(0.001D));
    assertThat(zombie.hasEffect(POISON)).isTrue();
  }

  @Test
  void aSwarmAtLevelOneIsThreeBeesCappedAtTwentyFourDamage() {
    learn(1);
    plant();
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    int bees = conjured().size();
    hunter.bench.advance(WHOLE_SWARM);

    assertThat(bees).isEqualTo(3);
    assertThat(zombie.damageTaken()).isCloseTo(24D, within(0.001D));
  }

  @Test
  void aSwarmAtLevelThreeIsEightBeesCappedAtThirtySixDamage() {
    learn(3);
    plant();
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    int bees = conjured().size();
    hunter.bench.advance(WHOLE_SWARM);

    assertThat(bees).isEqualTo(8);
    assertThat(zombie.damageTaken()).isGreaterThan(24D).isLessThanOrEqualTo(36D);
  }

  @Test
  void aWildBeeIsNeverRecruitedOrHurt() {
    learn(1);
    plant();
    HunterMob wild = hunter.mob("bee", 1.5D, 1.5D);
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(WHOLE_SWARM);

    assertThat(SummonedBees.isSummoned(wild)).isFalse();
    assertThat(wild.target()).isNull();
    assertThat(wild.velocity().lengthSquared()).isZero();
    assertThat(wild.damageTaken()).isZero();
    assertThat(wild.isInvulnerable()).isFalse();
  }

  @Test
  void aConjuredBeeHasTwoHealthAndDiesToOneHit() {
    learn(1);
    plant();
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    List<HunterMob> bees = conjured();

    assertThat(bees).allSatisfy((HunterMob bee) -> {
      assertThat(bee.isInvulnerable()).isFalse();
      assertThat(bee.health()).isCloseTo(2D, within(0.001D));
    });
    for (HunterMob bee : bees) {
      bee.damage(2D, hunter.bench.player);
    }
    hunter.bench.advance(WHOLE_SWARM);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theBeesVanishAfterSixSeconds() {
    learn(1);
    plant();
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(WHOLE_SWARM);

    assertThat(conjured()).isEmpty();
  }

  @Test
  void aPlayerAttackerTakesOneStingASecondUpToSixDamageAndNoPoison() {
    learn(1);
    plant();
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D, 61D, 2.5D)));

    hunter.bench.adapt.post(new EntityDamageByEntityEvent(hunter.bench.player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
    hunter.bench.advance(FIRST_SECOND);
    double afterOneSecond = rival.damageTaken();
    hunter.bench.advance(WHOLE_SWARM);

    assertThat(afterOneSecond).isCloseTo(1D, within(0.001D));
    assertThat(rival.damageTaken()).isCloseTo(6D, within(0.001D));
    assertThat(rival.hasEffect(POISON)).isFalse();
  }

  @Test
  void withoutAPlantWithinEightBlocksNothingHappens() {
    learn(1);
    hunter.bench.world.set(12, 60, 0, "grass_block");
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(FIRST_SECOND);

    assertThat(conjured()).isEmpty();
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void withoutWildgrowthNothingHappens() {
    hunter.learn(AbilitySlot.FIRST, 3);
    plant();
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(FIRST_SECOND);

    assertThat(conjured()).isEmpty();
  }

  @Test
  void theCooldownHoldsASecondSwarmBackAndShortensWithLevel() {
    learn(1);
    plant();
    SwarmCall swarm = hunter.bench.handler("hunter", "herbalism", AbilitySlot.FIRST, SwarmCall.class);
    HunterMob zombie = target(0.5D, 2.5D);
    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(WHOLE_SWARM);
    double afterFirst = zombie.damageTaken();

    hunter.struckBy(zombie, 2D);
    hunter.bench.advance(FIRST_SECOND);

    assertThat(hunter.bench.ready(swarm)).isFalse();
    assertThat(conjured()).isEmpty();
    assertThat(zombie.damageTaken()).isEqualTo(afterFirst);
    assertThat(swarm.cooldownMillis(1)).isEqualTo(15_000L);
    assertThat(swarm.cooldownMillis(2)).isEqualTo(12_000L);
    assertThat(swarm.cooldownMillis(3)).isEqualTo(10_000L);
  }

  @Test
  void aProtectedAttackerIsLeftAlone() {
    learn(3);
    plant();
    HunterMob zombie = target(0.5D, 2.5D);
    Protector noPve = new Protector() {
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
        return check != ProtectionCheck.PVE;
      }
    };
    AdaptApi.protection().register(noPve);
    try {
      hunter.struckBy(zombie, 2D);
      hunter.bench.advance(FIRST_SECOND);

      assertThat(conjured()).isEmpty();
      assertThat(zombie.damageTaken()).isZero();
    } finally {
      AdaptApi.protection().unregister(noPve);
    }
  }

  @Test
  void aHitThatDidNoDamageConjuresNothing() {
    learn(3);
    plant();
    HunterMob zombie = target(0.5D, 2.5D);

    hunter.struckBy(zombie, 0D);
    hunter.bench.advance(FIRST_SECOND);

    assertThat(conjured()).isEmpty();
  }
}
