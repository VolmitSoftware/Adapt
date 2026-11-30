package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Agility, first ability: Second Breakfast gives speed and free sprinting after a meal. */
class SecondBreakfastTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMealGivesSpeedAndSprintingCostsNoHunger() {
    learn(1);

    HerbalismG3Tests.eat(bench, "bread", 2);

    assertThat(bench.player.effect(SPEED).amplifier()).isZero();
    assertThat(sprint().exhaustion()).isZero();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelFillsToTopSpeed() {
    learn(3);

    HerbalismG3Tests.eat(bench, "bread", 2);

    assertThat(bench.player.effect(SPEED).amplifier()).isEqualTo(1);
  }

  @Test
  void withoutAMealSprintingStillCostsHunger() {
    learn(3);

    assertThat(sprint().exhaustion()).isPositive();
    assertThat(bench.player.hasEffect(SPEED)).isFalse();
  }

  private void learn(int level) {
    bench.ability("herbalism", "agility", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "agility", AbilitySlot.FIRST, SecondBreakfast.class)).isNotNull();
    bench.upgrade("herbalism", IronStomach.class, 1);
  }

  private EntityExhaustionEvent sprint() {
    return bench.adapt.post(new EntityExhaustionEvent(bench.player, EntityExhaustionEvent.Reason.SPRINT, 0.1F));
  }
}
