package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Kinetics, second ability: Falling Bash adds damage for the drop. */
class FallingBashTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "kinetics", SkillKinetics.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBashAfterAFourBlockFallGainsThreeDamage() {
    shield.ability(AbilitySlot.SECOND, 1, FallingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    assertThat(bashFrom(target, 4F) - bashBase()).isCloseTo(3D, within(0.001D));
  }

  @Test
  void theTopLevelIsCappedAtEightExtra() {
    shield.ability(AbilitySlot.SECOND, 3, FallingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    double landed = bashFrom(target, 20F);

    assertThat(landed - bashBase()).isCloseTo(8D, within(0.001D));
  }

  @Test
  void aShortHopAddsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, FallingBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    assertThat(bashFrom(target, 1F)).isCloseTo(bashBase(), within(0.001D));
  }

  private double bashFrom(FakeLiving target, float fall) {
    shield.learn("blocking", BlockingBulwarkBash.class, 5);
    shield.shield();
    shield.bench.player.setSneaking(true);
    shield.bench.player.setSprinting(true);
    shield.bench.player.setOnGround(false);
    shield.bench.player.setFallDistance(fall);
    return shield.bench.kit.hit(shield.bench.player, target, 4D, true).damage();
  }

  private double bashBase() {
    return 4D + 1D + 0.3D + 2.2D;
  }
}
