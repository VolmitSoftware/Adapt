package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A milestone pays its whole reward however much the player has been earning from the same activity. */
class MilestoneRewardTest {
  @TempDir
  Path data;

  private TestAdapt adapt;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  @Test
  void aMilestoneReachedWhileGrindingPaysInFull() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Trag", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    AdaptPlayer profile = adapt.join(player);
    Skill<?> tragoul = adapt.core().getAdaptServer().getSkillRegistry().getSkill("tragoul");
    for (int i = 0; i < 200; i++) {
      XP.award(profile, tragoul, XpAward.gameplay(40D, "adapt:tragoul:damage-received"));
    }

    profile.getData().addStat("trag.hitsrecieved", 500D);

    assertThat(milestoneCredited(profile)).isEqualTo(500D);
  }

  private static double milestoneCredited(AdaptPlayer profile) {
    double credited = 0D;
    for (XpEarnings.SourceSnapshot source : profile.getData().getXpEarnings().snapshot()) {
      if (source.source().contains("milestone:")) {
        credited += source.credited();
      }
    }
    return credited;
  }
}
