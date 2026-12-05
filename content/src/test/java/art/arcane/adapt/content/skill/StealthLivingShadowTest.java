package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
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

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillStealth stealth;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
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

    stealth.swapSmoke(player, player.location(), player.location().add(6D, 0D, 0D));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("stealth");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), stealth)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
