package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Golemancy, second ability: Workshop Golems lends home chest stacks to an open table. */
class WorkshopGolemsTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillGolemancy.class, "golemancy");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void withNoGolemsATableLendsNothing() {
    craft.ability(AbilitySlot.SECOND, 3, WorkshopGolems.class);

    craft.bench.adapt.post(new InventoryOpenEvent(craft.bench.player, InventoryKind.WORKBENCH, new FakeInventory(), null, null));
    craft.bench.adapt.post(new InventoryCloseEvent(craft.bench.player, InventoryKind.WORKBENCH));

    assertThat(craft.bench.player.heardSounds()).isEmpty();
    assertThat(craft.bench.count(Id.minecraft("diamond"))).isZero();
  }

  @Test
  void theReachGrowsWithLevel() {
    WorkshopGolems golems = craft.ability(AbilitySlot.SECOND, 1, WorkshopGolems.class);

    assertThat(PairAbility.byLevel(golems.getConfig().radiusByLevel, 3)).isGreaterThan(PairAbility.byLevel(golems.getConfig().radiusByLevel, 1));
  }
}
