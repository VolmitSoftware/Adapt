package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Swords, first ability: Sharp Masonry bleeds what thrown blocks hit. */
class SharpMasonryTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "swords", SkillSwords.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBrickHitBleedsItsTarget() {
    rig.learn(AbilitySlot.FIRST, 1, SharpMasonry.class);
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(1.5D);
  }

  @Test
  void withoutTheAbilityThereIsNoBleed() {
    rig.brickbat(5, "stone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    rig.throwAt(zombie);

    assertThat(zombie.damageTaken()).isLessThan(1D);
  }
}
