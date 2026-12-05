package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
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

class AgilityFlowStateTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillAgility agility;
  private Adaptation<?> superJump;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    profile = adapt.join(player);
    agility = (SkillAgility) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("agility");
    superJump = agility.getAdaptations().stream().filter(AgilitySuperJump.class::isInstance).findFirst().orElseThrow();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void eachDifferentMoveAddsAStackAndSixPercentSpeed() {
    masterwork();
    double base = player.attributeValue(Attributes.MOVEMENT_SPEED);

    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");
    agility.flow(player, "vault");

    assertThat(agility.flowStacks(player)).isEqualTo(3);
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(base * 1.18D, within(1.0E-9D));
  }

  @Test
  void theSameMoveAgainAddsNothing() {
    masterwork();

    agility.flow(player, "vault");
    agility.flow(player, "vault");

    assertThat(agility.flowStacks(player)).isEqualTo(1);
  }

  @Test
  void fullFlowTakesTheCooldownOffAgilityMoves() {
    masterwork();
    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");
    agility.flow(player, "vault");
    agility.flow(player, "kip-up");
    assertThat(SkillAgility.flowCooldown(superJump, player, 1000L)).isEqualTo(1000L);

    agility.flow(player, "super-jump");
    agility.flow(player, "roll-landing");

    assertThat(agility.flowStacks(player)).isEqualTo(5);
    assertThat(SkillAgility.flowCooldown(superJump, player, 1000L)).isZero();
  }

  @Test
  void movesBuildNoFlowWithoutMasterwork() {
    double base = player.attributeValue(Attributes.MOVEMENT_SPEED);

    agility.flow(player, "wall-jump");
    agility.flow(player, "air-dash");

    assertThat(agility.flowStacks(player)).isZero();
    assertThat(player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(base);
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("agility");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), agility)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
