package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.protection.ProtectionProbePort;
import art.arcane.adapt.engine.protection.ProtectionProbes;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RiftAccessProtectionTest {
  @TempDir
  Path data;

  @AfterEach
  void removeProbe() {
    AdaptPorts.uninstall(ProtectionProbePort.class);
  }

  @Test
  void aBoundPearlClickOnACraftingTableWithoutSneakingOpensTheTable() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Keeper", 0.5D, 64D, 0.5D);
    TestAdapt adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    try {
      AdaptPlayer profile = adapt.join(player);
      RiftAccess access = (RiftAccess) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftAccess.ID);
      profile.getData().getSkillLine("rift").setAdaptation(access, 1);
      adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
      platform.world().set(4, 64, 0, "chest").blockEntity(new BlockPos(4, 64, 0));
      platform.world().set(2, 64, 0, "crafting_table");
      ItemRef pearl = BoundEnderPearl.withData(platform.world().blockAt(4, 64, 0));
      player.inventory().setMainHand(pearl);

      PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK,
          Hand.MAIN_HAND, pearl, platform.world().blockAt(2, 64, 0), BlockFace.WEST, null, UseResult.DEFAULT,
          UseResult.DEFAULT));

      assertThat(click.useBlock()).isEqualTo(UseResult.DEFAULT);
      assertThat(click.useItem()).isEqualTo(UseResult.DENY);
      assertThat(player.hasOpenContainer()).isFalse();
    } finally {
      adapt.close();
    }
  }

  @Test
  void remoteOpenUsesAStandardBlockInteractionAndHonorsItsDenial() {
    PlayerRef player = mock(PlayerRef.class);
    BlockRef block = mock(BlockRef.class);
    AtomicReference<PlayerRef> probedPlayer = new AtomicReference<>();
    AtomicReference<BlockRef> probedBlock = new AtomicReference<>();
    stubBlockActionContext(player, block);
    AdaptPorts.install(ProtectionProbePort.class, new ProtectionProbePort() {
      @Override
      public boolean probeUse(PlayerRef actor, BlockRef target) {
        probedPlayer.set(actor);
        probedBlock.set(target);
        return false;
      }
    });

    boolean allowed = ProtectionProbes.attemptContainerOpen(player, List.of(block));

    assertThat(allowed).isFalse();
    assertThat(probedPlayer.get()).isSameAs(player);
    assertThat(probedBlock.get()).isSameAs(block);
  }

  @Test
  void containerOpenHonorsStandardEventCancellation() {
    PlayerRef player = mock(PlayerRef.class);
    BlockRef block = mock(BlockRef.class);
    stubBlockActionContext(player, block);
    AdaptPorts.install(ProtectionProbePort.class, new ProtectionProbePort() {
      @Override
      public boolean probeUse(PlayerRef actor, BlockRef target) {
        return false;
      }
    });

    boolean allowed = ProtectionProbes.attemptContainerOpen(player, List.of(block));

    assertThat(allowed).isFalse();
  }

  @Test
  void containerOpenAllowsDefaultAndExplicitlyAllowedBlockUse() {
    for (String result : List.of("DEFAULT", "ALLOW")) {
      PlayerRef player = mock(PlayerRef.class);
      BlockRef block = mock(BlockRef.class);
      stubBlockActionContext(player, block);
      AdaptPorts.install(ProtectionProbePort.class, new ProtectionProbePort() {
        @Override
        public boolean probeUse(PlayerRef actor, BlockRef target) {
          return true;
        }
      });

      boolean allowed = ProtectionProbes.attemptContainerOpen(player, List.of(block));

      assertThat(allowed).as(result).isTrue();
    }
  }

  @Test
  void eitherDoubleChestHalfCanDenyContainerOpen() {
    PlayerRef player = mock(PlayerRef.class);
    BlockRef first = mock(BlockRef.class);
    BlockRef second = mock(BlockRef.class);
    List<BlockRef> dispatched = new ArrayList<>();
    stubBlockActionContext(player, first, second);
    AdaptPorts.install(ProtectionProbePort.class, new ProtectionProbePort() {
      @Override
      public boolean probeUse(PlayerRef actor, BlockRef target) {
        dispatched.add(target);
        return target != second;
      }
    });

    boolean allowed = ProtectionProbes.attemptContainerOpen(player, List.of(first, second));

    assertThat(allowed).isFalse();
    assertThat(dispatched).containsExactly(first, second);
  }

  @Test
  void doubleChestAccessIncludesBothPhysicalBlocks() {
    BlockRef boundBlock = mock(BlockRef.class);
    BlockRef otherBlock = mock(BlockRef.class);
    when(boundBlock.state()).thenReturn(mock(BlockStateRef.class));
    when(boundBlock.containerHalves()).thenReturn(List.of(boundBlock, otherBlock));

    assertThat(ProtectionProbes.containerBlocks(boundBlock, true))
        .containsExactly(boundBlock, otherBlock);
  }

  @Test
  void doubleChestTargetsIndexBothBlocksAndCrossChunkAnchors() {
    UUID worldId = UUID.randomUUID();
    WorldRef world = mock(WorldRef.class);
    BlockRef first = mock(BlockRef.class);
    BlockRef second = mock(BlockRef.class);
    Loc firstLocation = new Loc(world, 15, 70, 8);
    Loc secondLocation = new Loc(world, 16, 70, 8);
    when(world.uid()).thenReturn(worldId);
    when(first.location()).thenReturn(firstLocation);
    when(second.location()).thenReturn(secondLocation);

    RiftRemoteContainers.ContainerTargets targets = RiftRemoteContainers.containerTargets(List.of(first, second));

    RiftAccessViewRegistry.BlockKey firstBlock = new RiftAccessViewRegistry.BlockKey(worldId, 15, 70, 8);
    RiftAccessViewRegistry.BlockKey secondBlock = new RiftAccessViewRegistry.BlockKey(worldId, 16, 70, 8);
    RiftAccessViewRegistry.ChunkKey firstChunk = new RiftAccessViewRegistry.ChunkKey(worldId, 0, 0);
    RiftAccessViewRegistry.ChunkKey secondChunk = new RiftAccessViewRegistry.ChunkKey(worldId, 1, 0);
    assertThat(targets.blockKeys()).containsExactlyInAnyOrder(firstBlock, secondBlock);
    assertThat(targets.chunkAnchors()).containsOnlyKeys(firstChunk, secondChunk);
    assertThat(targets.chunkAnchors().get(firstChunk)).isEqualTo(firstLocation);
    assertThat(targets.chunkAnchors().get(secondChunk)).isEqualTo(secondLocation);
  }

  @Test
  void doubleChestTargetsDeduplicateASharedChunkTicket() {
    UUID worldId = UUID.randomUUID();
    WorldRef world = mock(WorldRef.class);
    BlockRef first = mock(BlockRef.class);
    BlockRef second = mock(BlockRef.class);
    when(world.uid()).thenReturn(worldId);
    when(first.location()).thenReturn(new Loc(world, 4, 70, 8));
    when(second.location()).thenReturn(new Loc(world, 5, 70, 8));

    RiftRemoteContainers.ContainerTargets targets = RiftRemoteContainers.containerTargets(List.of(first, second));

    assertThat(targets.blockKeys()).hasSize(2);
    assertThat(targets.chunkAnchors())
        .containsOnlyKeys(new RiftAccessViewRegistry.ChunkKey(worldId, 0, 0));
  }

  @Test
  void doubleChestOwnershipChecksBothPhysicalHalves() {
    WorldRef world = mock(WorldRef.class);
    BlockRef first = mock(BlockRef.class);
    BlockRef second = mock(BlockRef.class);
    Loc firstLocation = new Loc(world, 1, 70, 1);
    Loc secondLocation = new Loc(world, 2, 70, 1);
    when(first.location()).thenReturn(firstLocation);
    when(second.location()).thenReturn(secondLocation);

    try (MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      scheduling.when(() -> Tasks.isOwnedByCurrentRegion(firstLocation)).thenReturn(true);
      scheduling.when(() -> Tasks.isOwnedByCurrentRegion(secondLocation)).thenReturn(false);

      assertThat(RiftRemoteContainers.areContainerRegionsOwned(List.of(first, second))).isFalse();
      scheduling.verify(() -> Tasks.isOwnedByCurrentRegion(firstLocation));
      scheduling.verify(() -> Tasks.isOwnedByCurrentRegion(secondLocation));
    }
  }

  private static void stubBlockActionContext(PlayerRef player, BlockRef... blocks) {
    WorldRef world = mock(WorldRef.class);
    when(player.isOnline()).thenReturn(true);
    when(player.world()).thenReturn(world);
    for (BlockRef block : blocks) {
      when(block.world()).thenReturn(world);
    }
  }
}
