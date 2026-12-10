package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.value.Id;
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

/** A masterworked Marathoner drains as much saturation as an unmasterworked one and runs with Speed I instead. */
class AgilityMarathonerMasterworkTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private Skill<?> agility;
  private Adaptation<?> marathoner;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    profile = adapt.join(player);
    agility = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("agility");
    marathoner = agility.getAdaptations().stream().filter(AgilityMarathoner.class::isInstance).findFirst().orElseThrow();
    profile.getData().getSkillLine("agility").setAdaptation(marathoner, 1);
    player.setFoodLevel(20);
    player.setSprinting(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedSprintDrainsTheSameReducedSaturationAsAnUnmasterworkedOneAtItsLevel() {
    masterwork();
    int level = marathoner.getActiveLevel(player);
    float masterworked = sprint();
    assertThat(SkillMasterworks.unmasterwork(profile.getData(), SkillAgility.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    profile.getData().getSkillLine("agility").setAdaptation(marathoner, level);

    float unmasterworked = sprint();

    assertThat(unmasterworked).isGreaterThan(0F).isLessThan(1F);
    assertThat(masterworked).isEqualTo(unmasterworked);
  }

  @Test
  void aMasterworkedSprintKeepsSpeedOneOnTheRunner() {
    sprint();
    assertThat(player.hasEffect(SPEED)).isFalse();
    masterwork();

    sprint();

    EffectInstance speed = player.effect(SPEED);
    assertThat(speed).isNotNull();
    assertThat(speed.amplifier()).isZero();
    assertThat(speed.durationTicks()).isEqualTo(40);
  }

  @Test
  void aStrongerSpeedIsNeverReplaced() {
    masterwork();
    player.addEffect(EffectInstance.of(SPEED, 20, 1));

    sprint();

    assertThat(player.effect(SPEED).amplifier()).isEqualTo(1);
    assertThat(player.effect(SPEED).durationTicks()).isEqualTo(20);
  }

  private float sprint() {
    return adapt.post(new EntityExhaustionEvent(player, EntityExhaustionEvent.Reason.SPRINT, 1F)).exhaustion();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("agility");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), agility)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
