package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Kinetics, second ability: Summit Survey lists structures at a Moon Jump's top. */
class SummitSurveyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillKinetics.class));
    bench.player.setOnGround(false);
    bench.player.setSneaking(true);
    bench.player.setVelocity(new Vec3(0D, -0.1D, 0D));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopOfAFeatherweightHopSetsTheSurveyOff() {
    learn(1);
    bench.upgrade("kinetics", Featherweight.class, 1);

    jump();

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theTopLevelListsFourStructures() {
    SummitSurvey survey = learn(3);

    assertThat(survey.listed(3)).isEqualTo(4);
    assertThat(survey.listed(1)).isEqualTo(2);
  }

  @Test
  void aPlainJumpSetsNothingOff() {
    learn(3);

    jump();

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private SummitSurvey learn(int level) {
    bench.ability("discovery", "kinetics", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "kinetics", AbilitySlot.SECOND, SummitSurvey.class);
  }

  private void jump() {
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
    bench.advance(10);
  }
}
