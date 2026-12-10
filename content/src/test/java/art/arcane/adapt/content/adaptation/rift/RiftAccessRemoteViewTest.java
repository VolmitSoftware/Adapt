package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A Rift Access window onto a far chest closes when the chest goes, whatever removes it. */
class RiftAccessRemoteViewTest {
  @TempDir
  Path data;

  @Test
  void aChestAWitherDestroysClosesItsRemoteView() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Keeper", 0.5D, 64D, 0.5D);
    TestAdapt adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    try {
      AdaptPlayer profile = adapt.join(player);
      RiftAccess access = (RiftAccess) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftAccess.ID);
      profile.getData().getSkillLine("rift").setAdaptation(access, 1);
      adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
      platform.world().set(40, 64, 0, "chest").blockEntity(new BlockPos(40, 64, 0));
      ItemRef pearl = BoundEnderPearl.withData(platform.world().blockAt(40, 64, 0));
      player.inventory().setMainHand(pearl);

      adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, pearl, null, null,
          null, UseResult.DENY, UseResult.DEFAULT));
      platform.scheduler().advance(2);
      assertThat(player.hasOpenContainer()).as("the remote view opened").isTrue();

      FakeEntity wither = new FakeEntity(Id.minecraft("wither"), new Loc(platform.world(), 40D, 66D, 0D));
      adapt.post(new EntityChangeBlockEvent(wither, platform.world().blockAt(40, 64, 0), FakeBlockState.of("air")));
      platform.scheduler().advance(2);

      assertThat(player.hasOpenContainer()).as("the view onto the destroyed chest").isFalse();
    } finally {
      adapt.close();
    }
  }

  /** /setblock, WorldEdit and other plugins replace blocks without an event; the open view must still close. */
  @Test
  void aChestRemovedWithoutAnEventClosesItsRemoteView() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Keeper", 0.5D, 64D, 0.5D);
    TestAdapt adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    try {
      AdaptPlayer profile = adapt.join(player);
      RiftAccess access = (RiftAccess) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftAccess.ID);
      profile.getData().getSkillLine("rift").setAdaptation(access, 1);
      adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
      platform.world().set(40, 64, 0, "chest").blockEntity(new BlockPos(40, 64, 0));
      ItemRef pearl = BoundEnderPearl.withData(platform.world().blockAt(40, 64, 0));
      player.inventory().setMainHand(pearl);

      adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, pearl, null, null,
          null, UseResult.DENY, UseResult.DEFAULT));
      platform.scheduler().advance(2);
      assertThat(player.hasOpenContainer()).as("the remote view opened").isTrue();
      platform.scheduler().advance(20);
      assertThat(player.hasOpenContainer()).as("the view onto the untouched chest").isTrue();

      platform.world().set(40, 64, 0, "stone");
      platform.scheduler().advance(2);

      assertThat(player.hasOpenContainer()).as("the view onto the silently replaced chest").isFalse();
    } finally {
      adapt.close();
    }
  }
}
