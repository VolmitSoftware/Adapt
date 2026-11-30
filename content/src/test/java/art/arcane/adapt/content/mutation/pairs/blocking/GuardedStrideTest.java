package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Agility, second ability: Guarded Stride keeps your pace behind the shield. */
class GuardedStrideTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void blockingKeepsTwoFifthsOfYourPace() {
    GuardedStride stride = shield.ability(AbilitySlot.SECOND, 1, GuardedStride.class);
    shield.shield();
    shield.bench.player.setBlocking(true);

    stride.onTick();
    shield.bench.advance(1);

    assertThat(shield.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(2D, within(0.001D));
    assertThat(shield.bench.player.attributeValue(Attributes.STEP_HEIGHT)).isCloseTo(1.45D, within(0.001D));
  }

  @Test
  void theTopLevelKeepsMoreAndLoweringTheShieldEndsIt() {
    GuardedStride stride = shield.ability(AbilitySlot.SECOND, 3, GuardedStride.class);
    shield.shield();
    shield.bench.player.setBlocking(true);
    stride.onTick();
    shield.bench.advance(1);
    assertThat(shield.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(3.5D, within(0.001D));

    shield.bench.player.setBlocking(false);
    stride.onTick();
    shield.bench.advance(1);

    assertThat(shield.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }

  @Test
  void walkingWithoutBlockingIsUnchanged() {
    GuardedStride stride = shield.ability(AbilitySlot.SECOND, 3, GuardedStride.class);
    shield.shield();

    stride.onTick();
    shield.bench.advance(1);

    assertThat(shield.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }
}
