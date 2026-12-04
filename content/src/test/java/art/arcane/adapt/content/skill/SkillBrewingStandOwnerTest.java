package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakePlacements;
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

class SkillBrewingStandOwnerTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private BlockRef stand;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Visitor", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillBrewing.class));
    adapt.join(player);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    stand = platform.world().set(0, 60, 0, "brewing_stand").blockAt(0, 60, 0);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void openingAStandSomeoneElseOwnsNamesItsOwner() {
    UUID owner = UUID.randomUUID();
    platform.host().know(owner, "Alchemist");
    BlockOwners.setOwner(stand, owner);

    open();

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Owner: Alchemist"));
    assertThat(BlockOwners.owner(stand)).contains(owner);
  }

  @Test
  void openingAnUnownedStandClaimsItAndNamesTheOpener() {
    open();

    assertThat(BlockOwners.owner(stand)).contains(player.uuid());
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Owner: Visitor"));
  }

  private void open() {
    player.openContainer(stand);
    adapt.post(new InventoryOpenEvent(player, InventoryKind.BREWING, new FakeInventory(), stand, null));
  }
}
