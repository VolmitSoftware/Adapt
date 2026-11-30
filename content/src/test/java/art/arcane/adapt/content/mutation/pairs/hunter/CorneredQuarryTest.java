package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Blocking, first ability: Cornered Quarry stops some front hits from trailed mobs. */
class CorneredQuarryTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "blocking", SkillBlocking.class);
    hunter.bench.player.inventory().setOffHand(FakeItem.of("shield"));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void someFrontHitsFromATrailedMobAreStopped() {
    hunter.learn(AbilitySlot.FIRST, 1);

    int stopped = stoppedOf(60, hunter.zombie(0.5D, 2.5D), true);

    assertThat(stopped).isBetween(1, 59);
  }

  @Test
  void hitsFromBehindAreNeverStopped() {
    hunter.learn(AbilitySlot.FIRST, 3);

    assertThat(stoppedOf(30, hunter.zombie(0.5D, -2.5D), true)).isZero();
  }

  @Test
  void hitsFromAnUntrailedMobAreNeverStopped() {
    hunter.learn(AbilitySlot.FIRST, 3);

    assertThat(stoppedOf(30, hunter.zombie(0.5D, 2.5D), false)).isZero();
  }

  private int stoppedOf(int hits, HunterMob attacker, boolean trailed) {
    StalkersTrail trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    if (trailed) {
      trail.wounds.mark(hunter.bench.player, attacker, 2_000L, 32D, 64);
    }
    int stopped = 0;
    for (int hit = 0; hit < hits; hit++) {
      stopped += hunter.struckBy(attacker, 2D).isCancelled() ? 1 : 0;
    }
    return stopped;
  }
}
