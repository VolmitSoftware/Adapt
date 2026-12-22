package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Swords, third ability: Desperate Bleed lengthens Witherblade's wound at low health. */
class DesperateBleedTest {
  private static final Id WITHER = Id.minecraft("wither");
  private static final double OVERCHARGE = 1.5D;

  @TempDir
  Path data;

  private HunterBench hunter;
  private Witherblade witherblade;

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
  void aStrikeNearDeathWoundsForNearlyASecondMore() {
    learn(1);
    hunter.bench.player.setHealth(2D);

    assertThat(witherTicks()).isEqualTo(base() + 18);
  }

  @Test
  void theTopLevelAddsUpToThreeSeconds() {
    learn(3);
    hunter.bench.player.setHealth(2D);

    assertThat(witherTicks()).isEqualTo(base() + 54);
  }

  @Test
  void atFullHealthMonstersStillTakeHalfTheExtraWound() {
    learn(3);

    assertThat(witherTicks()).isEqualTo(base() + 30);
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.THIRD, level);
    witherblade = hunter.bench.upgrade("swords", Witherblade.class, 1);
  }

  private int base() {
    return (int) (Math.round(witherblade.getDurationMillis(1) * OVERCHARGE) / 50L);
  }

  private int witherTicks() {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    hunter.hit(zombie, 2D);
    return zombie.effect(WITHER).durationTicks();
  }
}
