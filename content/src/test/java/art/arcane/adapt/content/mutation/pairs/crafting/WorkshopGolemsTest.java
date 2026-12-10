package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.LockedContainers;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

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
  void aTableLendsTheStacksOfAHomeChestNearby() {
    craft.ability(AbilitySlot.SECOND, 1, WorkshopGolems.class);
    FakeContainer chest = linkedChest();

    try (MockedStatic<GolemancyRuntime> runtime = golemOfThePlayer()) {
      openTable();
    }

    assertThat(craft.bench.count(Id.minecraft("diamond"))).isEqualTo(64);
    assertThat(chest.contains(Id.minecraft("diamond"), 1)).isFalse();
  }

  @Test
  void aHomeChestThePlayerMayNoLongerOpenLendsNothing() {
    craft.ability(AbilitySlot.SECOND, 1, WorkshopGolems.class);
    FakeContainer chest = linkedChest();
    try (LockedContainers claim = LockedContainers.register();
         MockedStatic<GolemancyRuntime> runtime = golemOfThePlayer()) {
      openTable();
    }

    assertThat(craft.bench.count(Id.minecraft("diamond"))).isZero();
    assertThat(chest.contains(Id.minecraft("diamond"), 64)).isTrue();
  }

  @Test
  void theReachGrowsWithLevel() {
    WorkshopGolems golems = craft.ability(AbilitySlot.SECOND, 1, WorkshopGolems.class);

    assertThat(PairAbility.byLevel(golems.getConfig().radiusByLevel, 3)).isGreaterThan(PairAbility.byLevel(golems.getConfig().radiusByLevel, 1));
  }

  private FakeContainer linkedChest() {
    FakeContainer chest = new FakeContainer(27);
    craft.bench.world.set(4, SignatureBench.Y, 4, "chest");
    craft.bench.world.blockInventory(new BlockPos(4, SignatureBench.Y, 4), chest);
    FakeItem diamonds = FakeItem.of("diamond");
    diamonds.setAmount(64);
    chest.setItem(0, diamonds);
    return chest;
  }

  private MockedStatic<GolemancyRuntime> golemOfThePlayer() {
    GolemState state = mock(GolemState.class);
    when(state.homeChest()).thenReturn(GolemAnchor.of(craft.bench.world.uid(), 4, SignatureBench.Y, 4));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(craft.bench.player.uuid());
    when(handle.state()).thenReturn(state);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(craft.bench.player.uuid())).thenReturn(List.of(handle));
    MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    return runtime;
  }

  private void openTable() {
    craft.bench.adapt.post(new InventoryOpenEvent(craft.bench.player, InventoryKind.WORKBENCH, new FakeInventory(), null, null));
    craft.bench.advance(1);
  }
}
