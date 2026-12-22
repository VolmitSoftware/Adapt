package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The owner's conduit links are listed from what they bound, both containers of each link. */
class RiftConduitLinksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private RiftConduit conduit;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Plumber", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    AdaptPlayer profile = adapt.join(player);
    conduit = (RiftConduit) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftConduit.ID);
    profile.getData().getSkillLine("rift").setAdaptation(conduit, 4);
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aFormedLinkListsBothContainersAndARelinkReplacesTheOldEntry() {
    assertThat(conduit.links(player.uuid())).isEmpty();

    String first = bind(2, 4);
    List<RiftConduit.LinkRef> links = conduit.links(player.uuid());
    assertThat(links).extracting((RiftConduit.LinkRef link) -> link.location().blockX()).containsExactly(2, 4);
    assertThat(links).extracting(RiftConduit.LinkRef::linkId).containsOnly(first);

    String second = bind(4, 6);
    links = conduit.links(player.uuid());
    assertThat(links).extracting((RiftConduit.LinkRef link) -> link.location().blockX()).containsExactly(2, 4, 6);
    assertThat(links.get(1).linkId()).isEqualTo(second);
    assertThat(conduit.links(UUID.randomUUID())).isEmpty();
  }

  private String bind(int fromX, int toX) {
    platform.world().set(fromX, 64, 0, "chest").blockEntity(new BlockPos(fromX, 64, 0));
    platform.world().set(toX, 64, 0, "chest").blockEntity(new BlockPos(toX, 64, 0));
    Loc from = platform.world().blockAt(fromX, 64, 0).location();
    String linkId = UUID.randomUUID().toString();
    ItemRef taglock = conduit.makeTaglock(from, linkId);
    player.inventory().setMainHand(taglock);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, taglock,
        platform.world().blockAt(toX, 64, 0), BlockFace.WEST, null, UseResult.DEFAULT, UseResult.DEFAULT));
    platform.scheduler().advance(10);
    return linkId;
  }
}
