package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Unarmed, second ability: Grounded Breath puts food back while you meditate. */
class GroundedBreathTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private GroundedBreath breath;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillUnarmed.class));
    bench.player.holding(FakeItem.empty());
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(10);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void everyThirdStillPulseRefillsAFoodPointAtTheFirstLevel() {
    learn(1);

    pulses(3);
    assertThat(bench.player.foodLevel()).isEqualTo(10);
    pulses(1);

    assertThat(bench.player.foodLevel()).isEqualTo(11);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelRefillsEveryPulse() {
    learn(3);

    pulses(4);

    assertThat(bench.player.foodLevel()).isEqualTo(13);
  }

  @Test
  void standingUpStopsTheRefill() {
    learn(3);
    bench.player.setSneaking(false);

    pulses(4);

    assertThat(bench.player.foodLevel()).isEqualTo(10);
  }

  private void learn(int level) {
    bench.ability("herbalism", "unarmed", AbilitySlot.SECOND, level);
    breath = bench.handler("herbalism", "unarmed", AbilitySlot.SECOND, GroundedBreath.class);
    bench.upgrade("herbalism", IronStomach.class, 1);
  }

  private void pulses(int count) {
    for (int i = 0; i < count; i++) {
      breath.onTick();
    }
  }
}
