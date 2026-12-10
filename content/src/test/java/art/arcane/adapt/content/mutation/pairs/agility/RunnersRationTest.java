package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillCrafting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Crafting, second ability: Runners Ration keeps a sprint through a meal. */
class RunnersRationTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void breadEatenMidSprintKeepsThePace() {
    learn(1);
    bench.player.setSprinting(true);

    eat("bread");
    bench.advance(1);

    assertThat(bench.player.isSprinting()).isTrue();
    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(25);
  }

  @Test
  void rawFoodGivesNothing() {
    learn(3);
    bench.player.setSprinting(true);

    eat("apple");
    bench.advance(1);

    assertThat(bench.player.hasEffect(SPEED)).isFalse();
  }

  /** Starts eating, which drops the client's sprint, and finishes the food. */
  private void eat(String food) {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.of(food), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, FakeItem.of(food), Hand.MAIN_HAND, null));
  }

  private void learn(int level) {
    bench.ability("agility", "crafting", AbilitySlot.SECOND, level);
  }
}
