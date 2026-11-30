package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Chronos, second ability: Clockwork Edge weapons stack slowness on hits. */
class ClockworkEdgeTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aClockSwordSlowsOnEverySecondHitAtTheFirstLevel() {
    craft.ability(AbilitySlot.SECOND, 1, ClockworkEdge.class);
    craft.learn("chronos", "chronos/aberrant_touch", 1, ChronosAberrantTouch.class);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2D);
    craft.bench.player.holding(wind());

    craft.bench.kit.hit(craft.bench.player, zombie, 1D, false);
    boolean slowAfterOne = zombie.effect(SLOWNESS) != null;
    craft.bench.kit.hit(craft.bench.player, zombie, 1D, false);

    assertThat(slowAfterOne).isFalse();
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
  }

  @Test
  void aPlainSwordDoesNotSlow() {
    craft.ability(AbilitySlot.SECOND, 3, ClockworkEdge.class);
    craft.learn("chronos", "chronos/aberrant_touch", 1, ChronosAberrantTouch.class);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2D);
    craft.bench.player.holding(FakeItem.tool("iron_sword", 250));

    craft.bench.kit.hit(craft.bench.player, zombie, 1D, false);

    assertThat(zombie.effect(SLOWNESS)).isNull();
  }

  @Test
  void theClockRecipeWindsTheSword() {
    craft.ability(AbilitySlot.SECOND, 1, ClockworkEdge.class);

    assertThat(wind().isEmpty()).isFalse();
  }

  private ItemRef wind() {
    return craft.prepare(FakeItem.tool("iron_sword", 250), ClockworkEdge.RECIPE, FakeItem.tool("iron_sword", 250),
        CraftingBench.item("clock")).result();
  }
}
