package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Blood Reserve banks Will of Pain drain only from natural attackers, at a limited rate. */
class TragoulBloodReserveDrainTest {
  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Bleeder", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    AdaptPlayer profile = adapt.join(player);
    Skill<?> tragoul = adapt.core().getAdaptServer().getSkillRegistry().getSkill("tragoul");
    PlayerSkillLine line = profile.getData().getSkillLine("tragoul");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), tragoul)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
    assertThat(Masteries.buy(profile.getData(), tragoul, Masteries.group(tragoul, BloodReserve.ID)))
        .isEqualTo(Masteries.Purchase.BOUGHT);
    Adaptation<?> healing = tragoul.getAdaptations().stream().filter(TragoulHealing.class::isInstance).findFirst()
        .orElseThrow();
    line.setAdaptation(healing, healing.getMaxLevel());
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSpawnerMobHittingYouBanksNothing() {
    FakeLiving zombie = zombie();
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    struck(zombie);
    platform.scheduler().advance(3);

    assertThat(player.absorption()).isZero();
  }

  @Test
  void manyWeakHitsInOneSecondBankOnlyTheSecondsAllowance() {
    FakeLiving zombie = zombie();

    for (int hit = 0; hit < 10; hit++) {
      struck(zombie);
      platform.scheduler().advance(3);
      zombie.setHealth(20D);
    }

    assertThat(player.absorption()).isGreaterThan(0D).isLessThanOrEqualTo(2D);
  }

  private FakeLiving zombie() {
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 1.5D, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setHealth(20D);
    return zombie;
  }

  private void struck(FakeLiving attacker) {
    adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 1D, false, FinalDamage.IDENTITY));
  }
}
