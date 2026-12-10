package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ArchitectPlacementViewportDebounceTest extends AdaptTestBase {
  private final Loc at = new Loc(mock(WorldRef.class), 0D, 64D, 0D);

  @BeforeEach
  void installPlatform() {
    AdaptCore platformCore = TestCores.install(TestPlatform.builder(dataFolder.toPath()).build().platform());
    TestCores.setField(platformCore, "ticker", ticker);
    TestCores.use(platformCore);
  }

  @Test
  void previewSettlesOnTheLastTargetAfterMovesInsideTheDebounceWindow() {
    ArchitectPlacement original = TestContent.adaptation(Id.adapt("architect"), ArchitectPlacement::new);
    ArchitectPlacement placement = spy(original);
    PlayerRef player = mock(PlayerRef.class);
    PlayerInventoryRef inventory = mock(PlayerInventoryRef.class);
    ItemRef hand = mock(ItemRef.class);
    BlockRef firstTarget = targetBlock(0);
    BlockRef secondTarget = targetBlock(4);
    BlockRef firstAdjacent = targetBlock(-1);
    BlockRef secondAdjacent = targetBlock(3);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.inventory()).thenReturn(inventory);
    when(inventory.mainHand()).thenReturn(hand);
    when(hand.type()).thenReturn(Id.minecraft("stone"));
    doReturn(1).when(placement).getActiveLevel(player);
    doReturn(ArchitectPlacement.Control.ARMED).when(placement).preference(player, ArchitectPlacement.CONTROL);
    doNothing().when(placement).runPlayerViewport(any(), any(), any(), any());
    List<Runnable> scheduled = new ArrayList<>();
    ComponentHost.of(original).activateRuntime();

    try (MockedStatic<Tasks> scheduler = SchedulerForwarding.mockTasks()) {
      scheduler.when(() -> Tasks.runEntity(same(player), any(Runnable.class), anyInt(), any(Runnable.class))).thenAnswer(call -> {
        scheduled.add(call.getArgument(1));
        return true;
      });

      when(player.lastTwoTargetBlocks(5)).thenReturn(List.of(firstAdjacent, firstTarget));
      placement.on(new PlayerMoveEvent(player, at, at));
      when(player.lastTwoTargetBlocks(5)).thenReturn(List.of(secondAdjacent, secondTarget));
      placement.on(new PlayerMoveEvent(player, at, at));

      while (!scheduled.isEmpty()) {
        scheduled.removeFirst().run();
      }
    }

    ArgumentCaptor<BlockRef> rendered = ArgumentCaptor.forClass(BlockRef.class);
    verify(placement, atLeastOnce()).runPlayerViewport(any(BlockFace.class), rendered.capture(),
        any(Id.class), same(player));
    assertThat(rendered.getValue()).isSameAs(secondTarget);
  }

  private static BlockRef targetBlock(int x) {
    BlockRef block = mock(BlockRef.class);
    when(block.x()).thenReturn(x);
    when(block.type()).thenReturn(Id.minecraft("stone"));
    return block;
  }
}
