package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

class ArchitectReachHooksTest {
  private static final Id SOURCE = Id.adapt("test/reach");

  @TempDir
  Path data;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    ArchitectReach.withdraw(SOURCE);
    ArchitectReach.bonus(bench.player, SOURCE, 0D, 0);
    bench.close();
  }

  @Test
  void withNothingAddedAnAimKeepsItsOwnReach() {
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(5D);
  }

  @Test
  void theLargestContributionWinsOverTheAimsOwnReachUntilWithdrawn() {
    ArchitectReach.contribute(SOURCE, (PlayerRef player) -> 12D);
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(12D);
    assertThat(ArchitectReach.reach(bench.player, 20D)).isEqualTo(20D);

    ArchitectReach.withdraw(SOURCE);
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(5D);
  }

  @Test
  void aBonusAddsReachAndAZeroBonusEndsIt() {
    ArchitectReach.bonus(bench.player, SOURCE, 3D, 200);
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(8D);

    ArchitectReach.bonus(bench.player, SOURCE, 0D, 0);
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(5D);
  }

  @Test
  void anAimAtAGroundBlockLowerThanAFullOneFindsTheSpotAboveIt() {
    for (String ground : List.of("dirt_path", "farmland", "stone_slab")) {
      double top = ground.equals("stone_slab") ? 0.5D : 0.9375D;
      bench.world.set(0, SignatureBench.Y - 1, 3, ground);

      BlockHit aimed = ArchitectReach.aimedHit(seeing(new BlockHit(new Vec3(0.5D, SignatureBench.Y - 1D + top, 3.5D),
          bench.world.blockAt(0, SignatureBench.Y - 1, 3), BlockFace.UP)), 5D);

      assertThat(aimed).as(ground).isNotNull();
      assertThat(aimed.block().pos()).as(ground).isEqualTo(new BlockPos(0, SignatureBench.Y, 3));
      assertThat(aimed.face()).as(ground).isEqualTo(BlockFace.UP);
    }
  }

  @Test
  void anAimAtTheSideOfABlockFindsTheSpotBesideItAndNoneWhereThatIsTaken() {
    bench.world.set(0, SignatureBench.Y + 1, 3, "stone");
    BlockHit side = new BlockHit(new Vec3(0.5D, SignatureBench.Y + 1.5D, 3D), bench.world.blockAt(0, SignatureBench.Y + 1, 3), BlockFace.NORTH);
    assertThat(ArchitectReach.aimedHit(seeing(side), 5D).block().pos()).isEqualTo(new BlockPos(0, SignatureBench.Y + 1, 2));

    bench.world.set(0, SignatureBench.Y + 1, 2, "stone");
    assertThat(ArchitectReach.aimedHit(seeing(side), 5D)).isNull();
  }

  /** The bench player in a world whose block rays all end in {@code hit}, faces included, which the fake world leaves out. */
  private PlayerRef seeing(BlockHit hit) {
    WorldRef world = mock(WorldRef.class, delegatesTo(bench.world));
    doReturn(hit).when(world).rayTraceBlockHit(any(Vec3.class), any(Vec3.class), anyDouble(), anyBoolean());
    PlayerRef player = mock(PlayerRef.class, delegatesTo(bench.player));
    doReturn(world).when(player).world();
    return player;
  }
}
