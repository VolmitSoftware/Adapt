package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.upgraded.FieldWorkshop;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.LockedContainers;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Crafting leading Golemancy, third ability: Walking Workshop opens the station in a golem's home chest. */
class WalkingWorkshopTest {
  @TempDir
  Path data;

  private CraftingBench craft;
  private MockedStatic<GolemancyRuntime> runtime;
  private MobRef body;
  private FakeContainer chest;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillGolemancy.class, "golemancy");
    body = mock(MobRef.class);
    when(body.location()).thenReturn(new Loc(craft.bench.world, 2.5D, SignatureBench.Y, 0.5D));
    when(body.world()).thenReturn(craft.bench.world);
    when(body.type()).thenReturn(Id.minecraft("iron_golem"));
    when(body.uuid()).thenReturn(UUID.randomUUID());
    when(body.isValid()).thenReturn(true);
    chest = new FakeContainer(27);
    craft.bench.world.set(10, SignatureBench.Y, 10, "chest");
    craft.bench.world.blockInventory(new BlockPos(10, SignatureBench.Y, 10), chest);
    GolemState state = mock(GolemState.class);
    when(state.homeChest()).thenReturn(GolemAnchor.of(craft.bench.world.uid(), 10, SignatureBench.Y, 10));
    GolemHandle handle = mock(GolemHandle.class);
    UUID owner = craft.bench.player.uuid();
    when(handle.owner()).thenReturn(owner);
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(state);
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation ->
        invocation.getArgument(0) == body ? Optional.of(handle) : Optional.empty());
    craft.bench.player.holding(FakeItem.empty());
    craft.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    runtime.close();
    craft.close();
  }

  @Test
  void aHomeChestTheOwnerMayNoLongerOpenOpensNoStation() {
    craft.ability(AbilitySlot.THIRD, 1, WalkingWorkshop.class);
    craft.bench.upgrade("crafting", FieldWorkshop.class, 1);
    chest.setItem(4, FakeItem.of("crafting_table"));

    try (LockedContainers claim = LockedContainers.register()) {
      click();
    }

    assertThat(craft.bench.player.openStation()).isNull();
  }

  @Test
  void aCraftingTableInTheHomeChestOpensFromTheGolem() {
    craft.ability(AbilitySlot.THIRD, 1, WalkingWorkshop.class);
    craft.bench.upgrade("crafting", FieldWorkshop.class, 1);
    chest.setItem(4, FakeItem.of("crafting_table"));

    PlayerInteractEntityEvent e = click();

    assertThat(craft.bench.player.openStation()).isEqualTo(CraftingStation.WORKBENCH);
    assertThat(craft.bench.player.openTitle()).isEqualTo("Portable Crafting Table");
    assertThat(e.isCancelled()).isTrue();
  }

  @Test
  void anAnvilNeedsTheTopLevel() {
    craft.ability(AbilitySlot.THIRD, 2, WalkingWorkshop.class);
    craft.bench.upgrade("crafting", FieldWorkshop.class, 1);
    chest.setItem(0, FakeItem.of("anvil"));
    chest.setItem(1, FakeItem.of("stonecutter"));

    click();

    assertThat(craft.bench.player.openStation()).isEqualTo(CraftingStation.STONECUTTER);
  }

  @Test
  void theHighestTierStationInTheChestOpens() {
    craft.ability(AbilitySlot.THIRD, 3, WalkingWorkshop.class);
    craft.bench.upgrade("crafting", FieldWorkshop.class, 1);
    chest.setItem(0, FakeItem.of("crafting_table"));
    chest.setItem(1, FakeItem.of("loom"));
    chest.setItem(2, FakeItem.of("anvil"));

    click();

    assertThat(craft.bench.player.openStation()).isEqualTo(CraftingStation.ANVIL);
  }

  @Test
  void standingUpOpensNothing() {
    craft.ability(AbilitySlot.THIRD, 3, WalkingWorkshop.class);
    craft.bench.upgrade("crafting", FieldWorkshop.class, 1);
    chest.setItem(0, FakeItem.of("crafting_table"));
    craft.bench.player.setSneaking(false);

    click();

    assertThat(craft.bench.player.openStation()).isNull();
  }

  private PlayerInteractEntityEvent click() {
    return craft.bench.adapt.post(new PlayerInteractEntityEvent(craft.bench.player, body, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
  }
}
