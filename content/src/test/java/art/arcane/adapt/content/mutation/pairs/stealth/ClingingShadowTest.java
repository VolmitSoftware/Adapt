package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Agility, first ability: Clinging Shadow hides you on a wall. */
class ClingingShadowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void clingingVeilsYouFromAMobWatchingPastSixBlocksAtTheFirstLevel() {
    bench.ability("stealth", "agility", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "agility", AbilitySlot.FIRST, ClingingShadow.class)).isNotNull();
    PairTests.watcher(bench, 8D);

    cling();

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void aMobWatchingFromCloseRangeStillSeesYou() {
    bench.ability("stealth", "agility", AbilitySlot.FIRST, 1);
    PairTests.watcher(bench, 5D);

    cling();

    assertThat(PairTests.veiled(bench)).isFalse();
  }

  @Test
  void theTopLevelHidesYouFromAllButTheClosest() {
    bench.ability("stealth", "agility", AbilitySlot.FIRST, 3);
    PairTests.watcher(bench, 3D);

    cling();

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void standingOnTheGroundHidesNothing() {
    bench.ability("stealth", "agility", AbilitySlot.FIRST, 3);
    bench.world.set(1, SignatureBench.Y, 0, "stone");
    bench.player.setSneaking(true);
    PairTests.move(bench, 0D);

    assertThat(PairTests.veiled(bench)).isFalse();
  }

  private void cling() {
    bench.world.set(1, SignatureBench.Y, 0, "stone");
    bench.player.setSneaking(true);
    bench.player.setOnGround(false);
    PairTests.move(bench, 0D);
  }
}
