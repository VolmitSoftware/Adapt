package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Seaborne, first ability: Below the Surface hides you underwater. */
class BelowTheSurfaceTest {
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
  void sneakingInWaterVeilsYouFromAMobWatchingWithinEightBlocksAtTheFirstLevel() {
    bench.ability("stealth", "seaborne", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "seaborne", AbilitySlot.FIRST, BelowTheSurface.class)).isNotNull();
    PairTests.watcher(bench, 6D);

    dive();

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void aMobWatchingFromFartherOutStillSeesYou() {
    bench.ability("stealth", "seaborne", AbilitySlot.FIRST, 1);
    PairTests.watcher(bench, 12D);

    dive();

    assertThat(PairTests.veiled(bench)).isFalse();
  }

  @Test
  void theTopLevelReachesTwentyFourBlocks() {
    bench.ability("stealth", "seaborne", AbilitySlot.FIRST, 3);
    PairTests.watcher(bench, 20D);

    dive();

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void sneakingOnLandHidesNothing() {
    bench.ability("stealth", "seaborne", AbilitySlot.FIRST, 3);
    bench.player.setSneaking(true);
    PairTests.move(bench, 0D);

    assertThat(PairTests.veiled(bench)).isFalse();
  }

  private void dive() {
    bench.player.setSneaking(true);
    bench.player.setInWater(true);
    PairTests.move(bench, 0D);
  }
}
