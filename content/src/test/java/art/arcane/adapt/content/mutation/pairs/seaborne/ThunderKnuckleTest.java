package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Unarmed, second ability: Thunder Knuckle calls lightning on a full combo while wet. */
class ThunderKnuckleTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillUnarmed.class, "unarmed");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aFullComboInWaterCallsAnExtraBolt() {
    sea.ability(AbilitySlot.SECOND, 1, ThunderKnuckle.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.inWater(false);

    assertThat(combo()).isEqualTo(baseline() + 1);
  }

  @Test
  void aDryComboStillCallsItsOwnLightning() {
    sea.ability(AbilitySlot.SECOND, 3, ThunderKnuckle.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    assertThat(combo()).isOne();
  }

  private int combo() {
    FakeLiving zombie = sea.zombie(1D);
    for (int punch = 0; punch < 4; punch++) {
      sea.punch(zombie, 1D);
    }
    return sea.bench.world.lightningStrikes().size();
  }

  private int baseline() {
    return 1;
  }
}
