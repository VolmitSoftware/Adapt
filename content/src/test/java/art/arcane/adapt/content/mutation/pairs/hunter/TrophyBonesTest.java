package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Trag'Oul, third ability: Trophy Bones drops a Bone Harvest globe from clean kills. */
class TrophyBonesTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "tragoul", SkillTragOul.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aSureCleanKillDropsAGlobe() {
    sure(1);
    hunter.bench.player.setSneaking(true);
    int before = hunter.bench.world.items().size();

    hunter.kill(hunter.zombie(0.5D, 2.5D));

    assertThat(hunter.bench.world.items().size()).isGreaterThan(before);
  }

  @Test
  void theTopLevelDropsGlobesOften() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    hunter.bench.player.setSneaking(true);
    int before = hunter.bench.world.items().size();

    for (int i = 0; i < 20; i++) {
      hunter.kill(hunter.zombie(0.5D, 2.5D));
    }

    assertThat(hunter.bench.world.items().size()).isGreaterThan(before);
  }

  @Test
  void anUncleanKillDropsNoGlobe() {
    sure(3);
    int before = hunter.bench.world.items().size();

    hunter.kill(hunter.zombie(0.5D, 2.5D));

    assertThat(hunter.bench.world.items().size()).isEqualTo(before);
  }

  private void sure(int level) {
    hunter.relearn(AbilitySlot.THIRD, level);
    hunter.bench.handler("hunter", "tragoul", AbilitySlot.THIRD, TrophyBones.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
  }
}
