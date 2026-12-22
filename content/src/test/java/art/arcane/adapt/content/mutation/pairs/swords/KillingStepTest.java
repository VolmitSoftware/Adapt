package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.pairs.ClosedLanding;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Rift, second ability: Killing Step readies a free blink after a sword kill. */
class KillingStepTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillRift.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDeniedStepKeepsTheChargeForALegalLanding() {
    learn(3);
    floor();
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    ClosedLanding.past(2D, () -> bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true)));
    assertThat(bench.player.location().z()).isEqualTo(0.5D);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    assertThat(bench.player.location().z()).isGreaterThan(2D);
  }

  @Test
  void aSwordKillReadiesABlinkThatASneakSpends() {
    learn(1);
    floor();
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    double before = bench.player.location().z();

    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));

    assertThat(bench.player.location().z() - before).isGreaterThan(1D);
  }

  @Test
  void aSneakWithoutAKillStaysPut() {
    learn(3);
    floor();
    double before = bench.player.location().z();

    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));

    assertThat(bench.player.location().z()).isEqualTo(before);
  }

  @Test
  void theBlinkIsSpentOnce() {
    learn(3);
    floor();
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    double after = bench.player.location().z();

    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));

    assertThat(bench.player.location().z()).isEqualTo(after);
  }

  private void learn(int level) {
    bench.ability("swords", "rift", AbilitySlot.SECOND, level);
    assertThat(bench.handler("swords", "rift", AbilitySlot.SECOND, KillingStep.class)).isNotNull();
    bench.upgrade("rift", PhaseStep.class, 1);
  }

  private void floor() {
    for (int x = -2; x <= 2; x++) {
      for (int z = -2; z <= 20; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("stone"));
      }
    }
  }
}
