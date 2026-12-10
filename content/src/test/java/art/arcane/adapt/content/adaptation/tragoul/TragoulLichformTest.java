package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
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

class TragoulLichformTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> tragoul;
  private TragoulLastRites rites;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Lich", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    profile = adapt.join(player);
    tragoul = art.arcane.adapt.AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("tragoul");
    Adaptation<?> found = tragoul.getAdaptations().stream().filter(TragoulLastRites.class::isInstance).findFirst().orElseThrow();
    profile.getData().getSkillLine("tragoul").setAdaptation(found, 1);
    rites = (TragoulLastRites) found;
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedSpiritLastsTwiceAsLong() {
    masterwork();

    adapt.post(killingBlow());

    assertThat(player.effect(RESISTANCE).durationTicks()).isEqualTo(rites.getConfig().spiritDurationTicks * 2);
  }

  @Test
  void aSpiritLastsItsNormalTimeWithoutMasterwork() {
    adapt.post(killingBlow());

    assertThat(player.effect(RESISTANCE).durationTicks()).isEqualTo(rites.getConfig().spiritDurationTicks);
  }

  @Test
  void aKillAsAMasterworkedSpiritReturnsThePlayerAtHalfHealth() {
    masterwork();
    adapt.post(killingBlow());

    adapt.post(kill());

    assertThat(player.health()).isEqualTo(player.maxHealth() * 0.5D);
  }

  @Test
  void aSecondKillInTheSameSpiritHealsNothing() {
    masterwork();
    adapt.post(killingBlow());
    adapt.post(kill());
    player.setHealth(2D);

    adapt.post(kill());

    assertThat(player.health()).isEqualTo(2D);
  }

  @Test
  void aKillAsASpiritHealsNothingWithoutMasterwork() {
    adapt.post(killingBlow());

    adapt.post(kill());

    assertThat(player.health()).isEqualTo(1D);
  }

  @Test
  void aKillAfterTheSpiritEndsHealsNothing() throws Exception {
    rites.getConfig().spiritDurationTicks = 1;
    masterwork();
    adapt.post(killingBlow());

    Thread.sleep(200L);
    adapt.post(kill());

    assertThat(player.health()).isEqualTo(1D);
  }

  @Test
  void anUnmasterworkEndsTheLichform() {
    masterwork();
    adapt.post(killingBlow());

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), SkillTragOul.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    adapt.post(kill());

    assertThat(player.health()).isEqualTo(1D);
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("tragoul");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), tragoul)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private EntityDamageEvent killingBlow() {
    return new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 100D, base -> base);
  }

  private EntityDeathEvent kill() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    return new EntityDeathEvent(zombie, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0);
  }
}
