package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Without gravity frames, sneak-clicking the underside of a block empty-handed flips gravity onto that ceiling. */
class ArchitectGravityShiftCeilingTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private ArchitectGravityShift shift;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Builder", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    shift = (ArchitectGravityShift) AdaptCore.get().getAdaptServer().getSkillRegistry().getAdaptation(ArchitectGravityShift.ID);
    adapt.join(player).getData().getSkillLine("architect").setAdaptation(shift, 1);
    player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sneakClickingACeilingFallsUpOntoIt() {
    BlockRef ceiling = block(64);

    click(ceiling, BlockFace.DOWN);

    assertThat(gravity()).isNegative();
  }

  @Test
  void theSameClickOnTheCeilingDropsBackToWorldGravity() {
    BlockRef ceiling = block(64);
    click(ceiling, BlockFace.DOWN);

    click(ceiling, BlockFace.DOWN);

    assertThat(gravity()).isPositive();
  }

  @Test
  void aClickWithoutSneakingLeavesGravityAlone() {
    BlockRef ceiling = block(64);
    player.setSneaking(false);

    click(ceiling, BlockFace.DOWN);

    assertThat(gravity()).isPositive();
  }

  @Test
  void aClickOnTheSideOfABlockLeavesGravityAlone() {
    BlockRef wall = block(62);

    click(wall, BlockFace.NORTH);

    assertThat(gravity()).isPositive();
  }

  @Test
  void aCeilingBeyondTheLevelOneReachRefuses() {
    BlockRef high = block(68);

    click(high, BlockFace.DOWN);

    assertThat(gravity()).isPositive();
  }

  private BlockRef block(int y) {
    world.set(0, y, 0, "stone");
    return world.blockAt(0, y, 0);
  }

  private void click(BlockRef block, BlockFace face) {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(), block, face,
        null, UseResult.DEFAULT, UseResult.DEFAULT));
    platform.scheduler().advance(1);
  }

  private double gravity() {
    return player.attributeValue(Attributes.GRAVITY);
  }
}
