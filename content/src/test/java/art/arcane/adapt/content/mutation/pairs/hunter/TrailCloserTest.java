package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Swords, second ability: Trail Closer lengthens a Lunge Strike at trailed prey. */
class TrailCloserTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "swords", SkillSwords.class);
    hunter.bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aSprintingStrikeAtTrailedPreyLungesAtLeastABlockFurther() {
    assertThat(strike(1, true, true)).isGreaterThanOrEqualTo(0.3D);
  }

  @Test
  void theTopLevelLungesThreeBlocksFurther() {
    assertThat(strike(3, true, true)).isGreaterThanOrEqualTo(0.9D);
  }

  @Test
  void aStandingStrikeDoesNotLunge() {
    assertThat(strike(3, true, false)).isZero();
  }

  private double strike(int level, boolean trailed, boolean sprinting) {
    hunter.learn(AbilitySlot.SECOND, level);
    StalkersTrail trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    if (trailed) {
      trail.wounds.mark(hunter.bench.player, zombie, 200L, 32D, 64);
    }
    hunter.bench.player.setSprinting(sprinting);
    hunter.hit(zombie, 2D);
    hunter.bench.advance(1);
    return hunter.bench.player.velocity().z();
  }
}
