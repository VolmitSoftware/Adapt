package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks on Mason's Eraser, Elevator, Scaffolder, temporary blocks and block restores. */
class ArchitectBlockHooksTest {
  private static final int Y = SignatureBench.Y;
  private static final AtomicBoolean ERASING = new AtomicBoolean();
  private static final List<BlockRef> ERASED = new ArrayList<>();

  static {
    ArchitectDemolition.onEraseNatural((PlayerRef player, BlockRef block) -> {
      if (!ERASING.get()) {
        return false;
      }
      ERASED.add(block);
      return true;
    });
  }

  @TempDir
  Path data;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    ERASING.set(false);
    ERASED.clear();
    bench.close();
  }

  @Test
  void aNaturalBlockErasedByAnEraserReachesTheHandlerWhichTakesTheClick() {
    learn(ArchitectDemolition.class, 1);
    bench.player.setSneaking(true);
    ERASING.set(true);
    BlockRef natural = block(2, Y, 2, "stone");

    BlockDamageEvent click = bench.adapt.post(new BlockDamageEvent(bench.player, natural, FakeItem.empty(), false));

    assertThat(ERASED).containsExactly(natural);
    assertThat(click.isCancelled()).isTrue();
  }

  @Test
  void theNaturalEraseHandlerIsNotAskedWithoutTheEraser() {
    ERASING.set(true);
    BlockRef natural = block(2, Y, 2, "stone");

    bench.adapt.post(new BlockDamageEvent(bench.player, natural, FakeItem.empty(), false));

    assertThat(ERASED).isEmpty();
  }

  @Test
  void placeElevatorMakesALinkedElevatorOnlyWithElevator() {
    BlockRef spot = bench.world.blockAt(1, Y, 1);
    ArchitectElevator elevator = adaptation(ArchitectElevator.class);
    assertThat(elevator.placeElevator(bench.player, spot)).isFalse();

    learn(ArchitectElevator.class, 1);

    assertThat(elevator.placeElevator(bench.player, spot)).isTrue();
    assertThat(ArchitectElevator.isElevator(spot)).isTrue();
    assertThat(elevator.placeElevator(bench.player, spot)).isFalse();
  }

  @Test
  void isScaffoldFollowsALiveScaffoldOnly() {
    ArchitectScaffolder scaffolder = learn(ArchitectScaffolder.class, 1);
    bench.player.setSneaking(true);
    BlockRef placed = block(3, Y, 3, "dirt");
    bench.adapt.post(new BlockPlaceEvent(bench.player, placed, FakeBlockState.of("air"), placed.relative(BlockFace.DOWN),
        FakeItem.of("dirt"), Hand.MAIN_HAND));

    assertThat(scaffolder.isScaffold(placed)).isTrue();
    assertThat(scaffolder.isScaffold(bench.world.blockAt(4, Y, 3))).isFalse();
    bench.world.set(new BlockPos(3, Y, 3), FakeBlockState.of("air"));
    assertThat(scaffolder.isScaffold(placed)).isFalse();
  }

  @Test
  void aBreakableTemporaryBlockGoesAwayWhenBrokenWithNoDrops() {
    ArchitectFoundation foundation = adaptation(ArchitectFoundation.class);
    ArchitectTemporaryBlocks blocks = new ArchitectTemporaryBlocks(foundation, "hooks-breakable", List.of(Id.minecraft("oak_leaves")),
        (BlockRef block) -> {
        }).breakable(true);
    try {
      BlockRef spot = bench.world.blockAt(2, Y, 2);
      assertThat(blocks.raise(bench.player, spot, 400)).isTrue();

      BlockBreakEvent broken = new BlockBreakEvent(bench.player, spot, true, 0);
      blocks.on(broken);

      assertThat(broken.isCancelled()).isTrue();
      assertThat(spot.isAir()).isTrue();
      assertThat(blocks.contains(spot)).isFalse();
    } finally {
      blocks.clear();
    }
  }

  @Test
  void anUnbreakableTemporaryBlockStands() {
    ArchitectFoundation foundation = adaptation(ArchitectFoundation.class);
    ArchitectTemporaryBlocks blocks = new ArchitectTemporaryBlocks(foundation, "hooks-unbreakable", List.of(Id.minecraft("oak_leaves")),
        (BlockRef block) -> {
        });
    try {
      BlockRef spot = bench.world.blockAt(2, Y, 2);
      assertThat(blocks.raise(bench.player, spot, 400)).isTrue();

      blocks.on(new BlockBreakEvent(bench.player, spot, true, 0));

      assertThat(spot.type()).isEqualTo(Id.minecraft("oak_leaves"));
    } finally {
      blocks.clear();
    }
  }

  @Test
  void savedBlocksComeBackLaterOnlyWhereTheSpotIsStillAir() {
    BlockRef first = bench.world.blockAt(5, Y, 5);
    BlockRef second = bench.world.blockAt(6, Y, 5);
    BlockRestore.schedule(bench.player, List.of(new BlockRestore.Saved(first, FakeBlockState.of("oak_planks")),
        new BlockRestore.Saved(second, FakeBlockState.of("oak_planks"))), 5, 1);
    bench.world.set(new BlockPos(6, Y, 5), FakeBlockState.of("dirt"));

    bench.advance(4);
    assertThat(first.isAir()).isTrue();
    bench.advance(4);

    assertThat(first.type()).isEqualTo(Id.minecraft("oak_planks"));
    assertThat(second.type()).isEqualTo(Id.minecraft("dirt"));
  }

  private BlockRef block(int x, int y, int z, String type) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    return bench.world.blockAt(x, y, z);
  }

  private <A extends Adaptation<?>> A adaptation(Class<A> type) {
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    throw new AssertionError(type.getSimpleName());
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = adaptation(type);
    bench.profile.getData().getSkillLine("architect").setAdaptation(adaptation, level);
    return adaptation;
  }
}
