package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Hunter, first ability: Guarded Instinct wakes the Hunter instincts on blocked hits. */
class GuardedInstinctTest {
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
  void aBlockedHitGivesAQuarterLengthBurstAndMarksTheAttacker() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedInstinct.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);

    assertThat(shield.bench.player.effect(Id.minecraft("strength")).durationTicks()).isEqualTo(25);
    assertThat(shield.bench.player.hasEffect(Id.minecraft("resistance"))).isTrue();
    assertThat(attacker.hasEffect(Id.minecraft("glowing"))).isTrue();
  }

  @Test
  void theTopLevelGivesHalf() {
    shield.ability(AbilitySlot.FIRST, 3, GuardedInstinct.class);

    shield.blocked(shield.zombie(0.5D, 2.5D), 3D);

    assertThat(shield.bench.player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(50);
  }

  @Test
  void anUnblockedHitWakesNothing() {
    shield.ability(AbilitySlot.FIRST, 3, GuardedInstinct.class);

    shield.struck(shield.zombie(0.5D, 2.5D), 3D);

    assertThat(shield.bench.player.hasEffect(Id.minecraft("regeneration"))).isFalse();
  }
}
