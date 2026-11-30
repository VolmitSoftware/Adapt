package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Unarmed, second ability: Brick Fists makes brick hits count as punches. */
class BrickFistsTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "unarmed", SkillUnarmed.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBrickHitBuildsAComboStackAndSlows() {
    rig.learn(AbilitySlot.SECOND, 3, BrickFists.class);
    UnbrokenCombo chain = rig.bench.upgrade("unarmed", UnbrokenCombo.class, 3);
    rig.brickbat(5, "cobblestone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(chain.combo.stacks(rig.bench.player, chain.getComboWindowMillis(3), System.currentTimeMillis())).isEqualTo(1);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void theFirstLevelSlowsOnlyEveryThirdBrick() {
    rig.learn(AbilitySlot.SECOND, 1, BrickFists.class);
    rig.bench.upgrade("unarmed", UnbrokenCombo.class, 3);
    rig.brickbat(5, "cobblestone", 5);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    rig.throwAt(zombie);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }
}
