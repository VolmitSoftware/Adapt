package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Hunter, second ability: Snare Bash roots what a bash strikes. */
class SnareBashTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBashRootsTheTarget() {
    shield.ability(AbilitySlot.SECOND, 1, SnareBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);

    assertThat(target.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0D, within(0.001D));
  }

  @Test
  void theRootWearsOffAfterTheTopLevelHold() {
    shield.ability(AbilitySlot.SECOND, 3, SnareBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);
    shield.bash(target, 4D);

    shield.bench.advance(30);
    assertThat(target.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0D, within(0.001D));
    shield.bench.advance(15);
    assertThat(target.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }

  @Test
  void aPlainHitRootsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, SnareBash.class);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bench.kit.hit(shield.bench.player, target, 4D, false);

    assertThat(target.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }
}
