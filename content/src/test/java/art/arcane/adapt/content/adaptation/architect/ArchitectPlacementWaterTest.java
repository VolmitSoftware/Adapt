package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The Builder's Wand aimed at water: a level plan of water spots that plan extenders can grow. */
class ArchitectPlacementWaterTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int Y = 44;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private ArchitectPlacement placement;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Builder", 0.5D, Y + 2D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    AdaptPlayer profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    placement = (ArchitectPlacement) registry.getAdaptation(ArchitectPlacement.ID);
    profile.getData().getSkillLine("architect").setAdaptation(placement, 1);
    player.setSneaking(true);
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        world.set(x, Y - 3, z, "stone");
        for (int y = Y - 2; y <= Y; y++) {
          world.set(x, y, z, "water");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void waterSourcesAreTheNearestWaterSpotsInTheLevelPlaneKeyedByTheCellBelow() {
    world.set(1, Y, 0, "stone");

    Map<BlockRef, BlockFace> sources = placement.waterSources(player, world.blockAt(0, Y, 0), STONE);

    assertThat(sources).isNotEmpty().hasSizeLessThanOrEqualTo(9);
    assertThat(sources.values()).containsOnly(BlockFace.UP);
    assertThat(sources.keySet().iterator().next()).isEqualTo(world.blockAt(0, Y - 1, 0));
    assertThat(sources.keySet()).allMatch((BlockRef cell) -> cell.y() == Y - 1);
    assertThat(sources.keySet()).doesNotContain(world.blockAt(1, Y - 1, 0));
    assertThat(placement.waterSources(player, world.blockAt(0, Y, 0), Id.minecraft("glass"))).isEmpty();
  }

  @Test
  void aRightClickLaysThePlanAndItsExtenderColumnsFromTheInventory() {
    Subscription columns = ArchitectPlacement.extendPlan(Id.adapt("test/columns"),
        (PlayerRef owner, BlockRef cell, BlockFace face) -> {
          List<BlockRef> column = new ArrayList<>();
          for (BlockRef below = cell; ArchitectPlacement.water(below); below = below.relative(BlockFace.DOWN)) {
            column.add(below);
          }
          return column;
        });
    try {
      player.holding(new FakeItem(STONE, 64));
      placement.runWaterViewport(player, world.blockAt(0, Y, 0), STONE);
      int spots = placement.waterSources(player, world.blockAt(0, Y, 0), STONE).size();

      PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
          player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
      platform.scheduler().advance(5);

      assertThat(click.isCancelled()).isTrue();
      for (int y = Y - 2; y <= Y; y++) {
        assertThat(world.blockAt(0, y, 0).type()).isEqualTo(STONE);
      }
      assertThat(count()).isEqualTo(64 - spots * 3);
    } finally {
      columns.cancel();
    }
  }

  @Test
  void aClickWithoutAWaterPlanIsLeftAlone() {
    player.holding(new FakeItem(STONE, 8));

    PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(click.isCancelled()).isFalse();
    assertThat(world.blockAt(0, Y, 0).type()).isEqualTo(Id.minecraft("water"));
  }

  private int count() {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(STONE)) {
        count += item.amount();
      }
    }
    return count;
  }
}
