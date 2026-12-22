package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectChalkLineHooksTest {
  private static final int Y = SignatureBench.Y;
  private static final Id YIELD = Id.adapt("test/chalk_yield");

  @TempDir
  Path data;
  private SignatureBench bench;
  private ArchitectChalkLine chalk;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectChalkLine found) {
        chalk = found;
        bench.profile.getData().getSkillLine("architect").setAdaptation(found, 2);
      }
    }
  }

  @AfterEach
  void stop() {
    ArchitectChalkLine.yieldSwap(YIELD, (PlayerRef player) -> false);
    bench.close();
  }

  @Test
  void addPointStartsAGuideThenAddsTheNextPointAsAClickDoes() {
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    bench.player.holding(wand);

    assertThat(chalk.addPoint(bench.player, wand, bench.world.blockAt(2, Y, 2), BlockFace.UP)).isTrue();
    assertThat(ChalkWandItem.read(bench.player.inventory().mainHand()).plan().points()).containsExactly(new Point(2, Y + 1, 2));

    assertThat(chalk.addPoint(bench.player, bench.player.inventory().mainHand(), bench.world.blockAt(6, Y, 2), BlockFace.UP)).isTrue();
    assertThat(ChalkWandItem.read(bench.player.inventory().mainHand()).plan().points())
        .containsExactly(new Point(2, Y + 1, 2), new Point(6, Y + 1, 2));
  }

  @Test
  void addPointRefusesAnythingButAWand() {
    assertThat(chalk.addPoint(bench.player, FakeItem.of("stone"), bench.world.blockAt(2, Y, 2), BlockFace.UP)).isFalse();
  }

  @Test
  void setGuideWritesACodeGuideOntoTheCarriedWandAndCellAtReadsIt() {
    bench.player.inventory().setOffHand(ChalkWandItem.create(Mode.LINE));

    assertThat(chalk.setGuide(bench.player, Mode.POLYLINE, List.of(new BlockPos(0, Y, 0), new BlockPos(4, Y, 0),
        new BlockPos(4, Y, 4)))).isTrue();

    WandData wand = ArchitectChalkLine.plannedWand(bench.player);
    assertThat(wand).isNotNull();
    assertThat(wand.mode()).isEqualTo(Mode.POLYLINE);
    assertThat(chalk.cellAt(bench.player, bench.world.blockAt(2, Y, 0))).isTrue();
    assertThat(chalk.cellAt(bench.player, bench.world.blockAt(2, Y, 2))).isFalse();
  }

  @Test
  void setGuideNeedsAWandAndAGuideThatFits() {
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 0), new BlockPos(4, Y, 0)))).isFalse();
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of())).isFalse();
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 0), new BlockPos(500, Y, 0)))).isFalse();
  }

  @Test
  void aBoxGuideReadsAsARectangleAndAsBounds() {
    bench.player.holding(ChalkWandItem.create(Mode.CUBE));
    assertThat(chalk.setGuide(bench.player, Mode.CUBE, List.of(new BlockPos(4, Y, 1), new BlockPos(1, Y + 2, 5)))).isTrue();

    ArchitectChalkLine.Rect rect = chalk.rectangle(bench.player);
    assertThat(rect).isNotNull();
    assertThat(rect.min()).isEqualTo(new BlockPos(1, Y, 1));
    assertThat(rect.max()).isEqualTo(new BlockPos(4, Y + 2, 5));
    ArchitectChalkLine.Bounds bounds = ArchitectChalkLine.guideBounds(bench.player);
    assertThat(bounds).isNotNull();
    assertThat(bounds.contains(2, Y + 1, 3)).isTrue();
    assertThat(bounds.contains(5, Y, 3)).isFalse();
  }

  @Test
  void aCircleGuideBoundsItsDiscInItsPlane() {
    bench.player.holding(ChalkWandItem.create(Mode.CIRCLE));
    assertThat(chalk.setGuide(bench.player, Mode.CIRCLE, List.of(new BlockPos(0, Y, 0), new BlockPos(3, Y, 0)))).isTrue();

    ArchitectChalkLine.Bounds bounds = ArchitectChalkLine.guideBounds(bench.player);

    assertThat(bounds).isNotNull();
    assertThat(bounds.contains(2, Y, 2)).isTrue();
    assertThat(bounds.contains(3, Y, 3)).isFalse();
    assertThat(bounds.contains(0, Y + 1, 0)).isFalse();
    assertThat(chalk.rectangle(bench.player)).isNull();
  }

  @Test
  void aLineGuideHasNoBounds() {
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 0), new BlockPos(3, Y, 0)))).isTrue();

    assertThat(ArchitectChalkLine.guideBounds(bench.player)).isNull();
  }

  @Test
  void aFillInterceptorConsumesFillsUntilCancelled() {
    WandData guide = ChalkWandItem.read(ChalkWandItem.create(Mode.LINE));
    Subscription interceptor = ArchitectChalkLine.onFill((PlayerRef player, WandData wand, @Nullable ItemRef offHand) -> true);

    assertThat(ArchitectChalkLine.fillIntercepted(bench.player, guide, null)).isTrue();
    interceptor.cancel();
    assertThat(ArchitectChalkLine.fillIntercepted(bench.player, guide, null)).isFalse();
  }

  @Test
  void aYieldingRuleLeavesTheSwapToItsOwner() {
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    bench.player.holding(wand);
    ArchitectChalkLine.yieldSwap(YIELD, (PlayerRef player) -> true);

    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, wand, FakeItem.empty()));

    assertThat(swap.isCancelled()).isFalse();
    assertThat(ChalkWandItem.read(bench.player.inventory().mainHand()).mode()).isEqualTo(Mode.LINE);
    ArchitectChalkLine.yieldSwap(YIELD, (PlayerRef player) -> false);
    assertThat(bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, wand, FakeItem.empty())).isCancelled()).isTrue();
  }

  @Test
  void aYieldingRuleReleasesTheWandsGestureClaimForSwapAndSneak() {
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    PlayerSwapHandItemsEvent swap = new PlayerSwapHandItemsEvent(bench.player, wand, FakeItem.empty());
    PlayerToggleSneakEvent sneak = new PlayerToggleSneakEvent(bench.player, true);

    assertThat(ArchitectChalkLine.claimsGesture(swap)).isTrue();
    assertThat(ArchitectChalkLine.claimsGesture(sneak)).isTrue();
    ArchitectChalkLine.yieldSwap(YIELD, (PlayerRef player) -> true);
    assertThat(ArchitectChalkLine.claimsGesture(swap)).isFalse();
    assertThat(ArchitectChalkLine.claimsGesture(sneak)).isFalse();
    assertThat(ArchitectChalkLine.claimsGesture(null)).isTrue();
  }
}
