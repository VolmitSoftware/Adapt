package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Axes, second ability: Armed Decoy cleaves hunters that strike your decoy. */
class ArmedDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHunterStrikingTheDecoyWhileYouHoldAnAxeTakesAHitBack() {
    bench.ability("stealth", "axes", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "axes", AbilitySlot.SECOND, ArmedDecoy.class)).isNotNull();
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(mob.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void barehandedTheDecoyDoesNotStrikeBack() {
    bench.ability("stealth", "axes", AbilitySlot.SECOND, 3);
    FakeLiving decoy = PairTests.decoy(bench);
    StealthPairMob mob = PairTests.mob(bench);

    PairTests.strike(bench, mob, decoy, 4D);

    assertThat(mob.damageTaken()).isZero();
  }
}
