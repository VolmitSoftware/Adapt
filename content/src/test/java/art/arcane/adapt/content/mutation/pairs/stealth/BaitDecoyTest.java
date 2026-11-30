package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Seaborne, third ability: Bait Decoy draws guardians and drowned in water. */
class BaitDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDecoyInWaterTurnsADrownedHuntingYouOntoItself() {
    bench.ability("stealth", "seaborne", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "seaborne", AbilitySlot.THIRD, BaitDecoy.class)).isNotNull();
    bench.world.set(0, SignatureBench.Y, 0, "water");
    StealthPairMob drowned = StealthPairMob.at(bench.world, 20.5D, SignatureBench.Y, 0.5D, "drowned");
    drowned.setTarget(bench.player);

    FakeLiving decoy = PairTests.decoy(bench);

    assertThat(drowned.target()).isSameAs(decoy);
  }

  @Test
  void aDecoyOnDryLandLeavesTheDrownedAlone() {
    bench.ability("stealth", "seaborne", AbilitySlot.THIRD, 3);
    StealthPairMob drowned = StealthPairMob.at(bench.world, 20.5D, SignatureBench.Y, 0.5D, "drowned");
    drowned.setTarget(bench.player);

    PairTests.decoy(bench);

    assertThat(drowned.target()).isSameAs(bench.player);
  }
}
