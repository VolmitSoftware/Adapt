package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.skill.SkillArchitect;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A raised temporary block is out of reach of every skill breaker until it goes away. */
class ArchitectTemporaryBlocksBreakTest {
  private static final int Y = 44;

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private ArchitectFoundation foundation;
  private ArchitectTemporaryBlocks blocks;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Builder", 0.5D, Y + 1D, 3.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    adapt.join(player);
    foundation = (ArchitectFoundation) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(ArchitectFoundation.ID);
    blocks = new ArchitectTemporaryBlocks(foundation, "temporary-break-test", (BlockRef block) -> {
    });
  }

  @AfterEach
  void stop() {
    blocks.clear();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aRaisedBlockCannotBeBrokenBySkillsUntilItExpires() {
    BlockRef spot = world.blockAt(2, Y, 2);
    player.holding(FakeItem.tool("iron_pickaxe", 250));

    assertThat(blocks.raise(player, spot, 40)).isTrue();

    assertThat(TemporaryBlocks.isHeld(spot)).isTrue();
    assertThat(foundation.canBlockBreak(player, spot.location())).isFalse();
    assertThat(spot.type()).isEqualTo(Id.minecraft("tinted_glass"));

    platform.scheduler().advance(41);

    assertThat(spot.isAir()).isTrue();
    assertThat(TemporaryBlocks.isHeld(spot)).isFalse();
    assertThat(foundation.canBlockBreak(player, spot.location())).isTrue();
  }

  @Test
  void aBlockTakenDownEarlyIsReleased() {
    BlockRef spot = world.blockAt(2, Y, 2);
    assertThat(blocks.raise(player, spot, 400)).isTrue();

    blocks.remove(spot, false);

    assertThat(TemporaryBlocks.isHeld(spot)).isFalse();
  }

  @Test
  void stoppingTheOwnerReleasesEveryBlockAtOnce() {
    BlockRef spot = world.blockAt(2, Y, 2);
    assertThat(blocks.raise(player, spot, 400)).isTrue();

    blocks.clear();

    assertThat(TemporaryBlocks.isHeld(spot)).isFalse();
  }
}
