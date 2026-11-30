package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Axes, second ability: Jungle Path chains a Machete swing through connected leaves. */
class JunglePathTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillAxes.class);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSwingFollowsConnectedLeavesUpToItsLimit() {
    swords.ability("axes", AbilitySlot.SECOND, 1);
    swords.bench.handler("swords", "axes", AbilitySlot.SECOND, JunglePath.class);
    swords.machete(1);
    canopy(12);

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("jungle_leaves"))).isEqualTo(8);
  }

  @Test
  void theTopLevelClearsTheWholeBranch() {
    swords.ability("axes", AbilitySlot.SECOND, 3);
    swords.machete(1);
    canopy(12);

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("jungle_leaves"))).isEqualTo(12);
  }

  @Test
  void aSwingWithoutLeavesInReachDoesNothing() {
    swords.ability("axes", AbilitySlot.SECOND, 3);
    swords.machete(1);

    swords.swing();

    assertThat(swords.bench.player.heardSounds()).isEmpty();
  }

  private void canopy(int length) {
    BlockPos center = swords.swingCenter();
    for (int i = 0; i < length; i++) {
      swords.set(new BlockPos(center.x() + (i % 4), center.y() + (i / 4), center.z()), "jungle_leaves");
    }
  }
}
