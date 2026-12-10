package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise.ServantTestMob;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class StealthLivingShadowTest {
  @TempDir
  Path data;

  private static final Id BLINDNESS = Id.minecraft("blindness");

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillStealth stealth;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Shade", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class));
    profile = adapt.join(player);
    stealth = (SkillStealth) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("stealth");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedDecoyStrikesForFortyPercentOfTheOwnersAttackDamage() {
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    masterwork();

    assertThat(stealth.decoyStrikeDamage(player)).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aDecoyStrikesForNothingWithoutMasterwork() {
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);

    assertThat(stealth.decoyStrikeDamage(player)).isZero();
  }

  @Test
  void aMasterworkedSwapSmokesBothEnds() {
    masterwork();
    FakeLiving nearStart = zombie(2.5D);
    FakeLiving nearEnd = zombie(32.5D);
    FakeLiving between = zombie(16.5D);

    stealth.swapSmoke(player, player.location(), player.location().add(30D, 0D, 0D));
    adapt.awaitTicks(() -> nearStart.hasEffect(BLINDNESS) && nearEnd.hasEffect(BLINDNESS), 5000L);

    assertThat(between.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void aSwapLeavesNoSmokeWithoutMasterwork() {
    FakeLiving nearStart = zombie(2.5D);

    stealth.swapSmoke(player, player.location(), player.location().add(30D, 0D, 0D));
    platform.scheduler().advance(20);

    assertThat(nearStart.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void aMasterworkedDecoyStrikesAMobItHasDrawn() {
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    masterwork();
    ServantTestMob drawn = decoyWithDrawnMob();

    adapt.awaitTicks(() -> drawn.damageTaken() > 0D, 5000L);

    assertThat(drawn.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aDecoyLeavesADrawnMobUnhurtWithoutMasterwork() {
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    ServantTestMob drawn = decoyWithDrawnMob();
    long settled = System.currentTimeMillis() + 1500L;

    adapt.awaitTicks(() -> System.currentTimeMillis() > settled, 5000L);

    assertThat(drawn.damageTaken()).isZero();
  }

  /** Leaves a Shadow Decoy beside the player with a zombie already chasing it. */
  private ServantTestMob decoyWithDrawnMob() {
    StealthShadowDecoy decoys = StealthShadowDecoy.of(stealth);
    profile.getData().getSkillLine("stealth").setAdaptation(decoys, 1);
    EntityRef stand = decoys.spawnDecoy(decoys, player, player.location().add(3D, 0D, 0D), 400, 12D, (PlayerRef owner) -> {
    });
    ServantTestMob zombie = platform.world().add(new ServantTestMob(Id.minecraft("zombie"),
        new Loc(platform.world(), 5.5D, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.setTarget((LivingRef) stand);
    return zombie;
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    return platform.world().add(zombie);
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("stealth");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), stealth)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
