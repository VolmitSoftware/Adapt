package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class FungusRunnerTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aNetherMealMakesSprintingFree() {
    nether.learn(AbilitySlot.THIRD, 1, FungusRunner.class);
    nether.bench.player.setFoodLevel(6);
    nether.eat("crimson_fungus");

    assertThat(sprint().isCancelled()).isTrue();
  }

  @Test
  void theMealWearsOff() {
    FungusRunner ability = nether.learn(AbilitySlot.THIRD, 1, FungusRunner.class);
    ability.getConfig().windowMillisByLevel = new long[]{-1L, -1L, -1L};
    nether.bench.player.setFoodLevel(6);
    nether.eat("crimson_fungus");

    assertThat(sprint().isCancelled()).isFalse();
  }

  @Test
  void withoutAMealSprintingCostsHunger() {
    nether.learn(AbilitySlot.THIRD, 3, FungusRunner.class);

    assertThat(sprint().isCancelled()).isFalse();
  }

  private EntityExhaustionEvent sprint() {
    return nether.bench.adapt.post(new EntityExhaustionEvent(nether.bench.player, EntityExhaustionEvent.Reason.SPRINT, 0.1F));
  }
}
