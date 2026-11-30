package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Seaborne, second ability: Ink Parry blinds what a wet parry turned away. */
class InkParryTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "seaborne", SkillSeaborne.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aWetParryBlindsTheAttackerAndTheMonstersBesideIt() {
    shield.ability(AbilitySlot.SECOND, 1, InkParry.class);
    shield.bench.player.setInWater(true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    FakeLiving beside = shield.zombie(1.5D, 3D);

    shield.parry(attacker);

    assertThat(attacker.effect(BLINDNESS).durationTicks()).isEqualTo(40);
    assertThat(beside.hasEffect(BLINDNESS)).isTrue();
  }

  @Test
  void theTopLevelBlindsLonger() {
    shield.ability(AbilitySlot.SECOND, 3, InkParry.class);
    shield.bench.player.setInWater(true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(attacker.effect(BLINDNESS).durationTicks()).isEqualTo(80);
  }

  @Test
  void aDryParryOrAPlainBlockLeavesNoInk() {
    shield.ability(AbilitySlot.SECOND, 3, InkParry.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    assertThat(attacker.hasEffect(BLINDNESS)).isFalse();

    shield.bench.player.setInWater(true);
    shield.blocked(attacker, 4D);
    assertThat(attacker.hasEffect(BLINDNESS)).isFalse();
  }
}
