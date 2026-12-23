package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.testkit.CueClients;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Seaborne, third ability: Tidal Pain turns Will of Pain's overheal into absorption while wet. */
class TidalPainTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private double drain;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillSeaborne.class));
    CrimsonTide will = OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    drain = will.getDrainDamage(3);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theDrainPastFullHealthBecomesAWardWhileWet() {
    bench.ability("tragoul", "seaborne", AbilitySlot.THIRD, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    assertThat(bench.handler("tragoul", "seaborne", AbilitySlot.THIRD, TidalPain.class)).isNotNull();
    bench.player.setInWater(true);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 0.5D);
    bench.advance(2);

    assertThat(bench.player.absorption()).isCloseTo(Math.min(2D, drain - 0.5D), within(1.0E-9D));
  }

  @Test
  void aDryPlayerGetsNoWard() {
    bench.ability("tragoul", "seaborne", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 0.5D);
    bench.advance(2);

    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void aHitThatLeavesRoomToHealGivesNoWard() {
    bench.ability("tragoul", "seaborne", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    bench.player.setInWater(true);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 6D);
    bench.advance(2);

    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void whereNoLayerIsWornAClientWithTheModSeesTheWardAsAShell() {
    bench.ability("tragoul", "seaborne", AbilitySlot.THIRD, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    bench.player.setInWater(true);
    CueClients clients = CueClients.install(bench.adapt, bench.player);

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 0.5D);
    bench.advance(2);

    assertThat(clients.cues(bench.player)).contains(TragOulDeclarations.CUE_TIDE_WARD, Looks.SHELL);
  }
}
