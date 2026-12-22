package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.pairs.StandWarp;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The shared stand speed-up any skill's pair ability can drive, not only Brewing's own. */
class StandWarpTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aWatchedStandOfAnActiveOwnerBrewsFaster() {
    StandWarp warp = new StandWarp();
    BlockRef stand = stand(bench.player.uuid());
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBrewingTime(400);

    warp.watch(stand);
    warp.tick(20, (UUID owner) -> 1, (BrewingStandRef brewing, UUID owner, int level) -> 0.25D);
    bench.advance(1);

    assertThat(inside.brewingTime()).isEqualTo(395);
    assertThat(warp.idle()).isFalse();
  }

  @Test
  void aStandWhoseOwnerHasNoLevelIsLetGo() {
    StandWarp warp = new StandWarp();
    BlockRef stand = stand(bench.player.uuid());
    bench.world.brewingStand(stand.pos()).setBrewingTime(400);

    warp.watch(stand);
    warp.tick(20, (UUID owner) -> 0, (BrewingStandRef brewing, UUID owner, int level) -> 0.25D);
    bench.advance(1);

    assertThat(warp.idle()).isTrue();
  }

  private BlockRef stand(UUID owner) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, owner);
    return stand;
  }
}
