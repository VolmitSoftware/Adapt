package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A sneak-drop into a full ender chest is refused and says why. */
class RiftPocketDimensionFullTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Pocket", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    AdaptPlayer profile = adapt.join(player);
    RiftInflatedPocketDimension pocket = (RiftInflatedPocketDimension) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(RiftInflatedPocketDimension.ID);
    profile.getData().getSkillLine("rift").setAdaptation(pocket, 1);
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
    player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aDropIntoAFullEnderChestIsRefusedWithAReason() {
    InventoryRef chest = player.enderChest();
    for (int slot = 0; slot < chest.size(); slot++) {
      chest.setItem(slot, new FakeItem(Id.minecraft("stone"), 64));
    }
    FakeItemEntity dropped = platform.world().add(new FakeItemEntity(player.location(),
        new FakeItem(Id.minecraft("dirt"), 16)));

    PlayerDropItemEvent drop = adapt.post(new PlayerDropItemEvent(player, dropped));

    assertThat(drop.isCancelled()).isTrue();
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Ender chest full"));
  }
}
