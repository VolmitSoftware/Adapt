package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

/** Swords leading Tragoul, second ability: Execution Burst bursts again on Executioner's Edge kills. */
class ExecutionBurstTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillTragOul.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anExecutionBurstsOnTheMobsAroundTheBody() {
    warmUp(true);
    learn(1);

    assertThat(burst(1D)).isEqualTo(20D * 0.25D * 0.25D);
  }

  @Test
  void theTopLevelDoublesTheShare() {
    warmUp(true);
    learn(3);

    assertThat(burst(1D)).isEqualTo(20D * 0.25D);
  }

  @Test
  void withoutCorpseExplosionNothingBursts() {
    warmUp(false);
    learn(3);

    assertThat(burst(1D)).isZero();
  }

  @Test
  void theBurstOpensAtTheBodyWithItsRadiusAndNoHeartsOrShock() {
    warmUp(true);
    learn(1);
    try (SwordsCueSpy spy = new SwordsCueSpy();
         MockedStatic<FidelityKit> fidelity = mockStatic(FidelityKit.class, CALLS_REAL_METHODS)) {
      burst(1D);

      List<SwordsCueSpy.Sent> sent = spy.named("execution_burst");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).at().x()).isEqualTo(2.5D);
      assertThat(sent.get(0).args().number("radius", 0D)).isEqualTo(4D);
      assertThat(sent.get(0).fallbackParticles()).doesNotContain(Id.minecraft("damage_indicator"))
          .contains(Id.minecraft("dust"), Id.minecraft("block"));
      fidelity.verify(() -> FidelityKit.shock(any(), anyDouble(), anyDouble(), anyInt(), any()), never());
    }
  }

  /**
   * Gives the player Plague Nova, which lends Corpse Explosion, when {@code corpseExplosion}, and spends the first-kill
   * extras on an execution before the ability is learned.
   */
  private void warmUp(boolean corpseExplosion) {
    bench.kit.mutate("swords", "tragoul");
    Kills.verdict(bench);
    if (corpseExplosion) {
      bench.upgrade("tragoul", PlagueNova.class, 1);
    }
    burst(-1D);
  }

  /** An execution 2 blocks from the player on the {@code side} of x, with a neighbor 2 blocks past it. */
  private double burst(double side) {
    FakeLiving neighbor = Kills.zombie(bench, 0.5D + (4D * side), 0.5D);
    Kills.execute(bench, Kills.zombie(bench, 0.5D + (2D * side), 0.5D));
    return neighbor.damageTaken();
  }

  private void learn(int level) {
    bench.kit.learn("swords", "tragoul", AbilitySlot.SECOND, level);
    assertThat(bench.handler("swords", "tragoul", AbilitySlot.SECOND, ExecutionBurst.class)).isNotNull();
  }
}
