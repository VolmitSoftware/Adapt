package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillUnarmed;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Unarmed, second ability: Trail Pounce strengthens sprinting punches on trailed prey. */
class TrailPounceTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "unarmed", SkillUnarmed.class);
    hunter.mutateOnly();
    trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.player.setSprinting(true);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aPounceOnTrailedPreyHitsThirtyPercentHarder() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    double plain = punch(false);

    assertThat(punch(true)).isCloseTo(plain * 1.3D, within(1.0E-6D));
  }

  @Test
  void theTopLevelHitsSixtyPercentHarder() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    double plain = punch(false);

    assertThat(punch(true)).isCloseTo(plain * 1.6D, within(1.0E-6D));
  }

  @Test
  void aWalkingPunchGetsNothing() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    hunter.bench.player.setSprinting(false);
    double plain = punch(false);

    assertThat(punch(true)).isCloseTo(plain, within(1.0E-6D));
  }

  private double punch(boolean trailed) {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    if (trailed) {
      trail.wounds.mark(hunter.bench.player, zombie, 2_000L, 32D, 64);
    }
    return hunter.hit(zombie, 10D).damage();
  }
}
