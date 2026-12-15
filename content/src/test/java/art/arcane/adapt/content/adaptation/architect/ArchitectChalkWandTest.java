package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** One chalk wand whose mode swapping hands steps through, the measuring tape, and retired wands turning into the new one. */
class ArchitectChalkWandTest {
  private static final int Y = 61;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private ArchitectChalkLine chalk;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Mason", 0.5D, Y, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    profile = adapt.join(player);
    chalk = (ArchitectChalkLine) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(ArchitectChalkLine.ID);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void swappingHandsStepsOnlyThroughTheModesTheLevelUnlocks() {
    learn(1);
    player.holding(ChalkWandItem.create(Mode.LINE));

    List<Mode> levelOne = List.of(swap(false), swap(false));
    learn(2);
    List<Mode> levelTwo = new ArrayList<>();
    for (int step = 0; step < 6; step++) {
      levelTwo.add(swap(false));
    }

    assertThat(levelOne).containsExactly(Mode.POLYLINE, Mode.LINE);
    assertThat(levelTwo).containsExactly(Mode.POLYLINE, Mode.CIRCLE, Mode.ARC, Mode.SPHERE, Mode.CUBE, Mode.LINE);
  }

  @Test
  void sneakingSwapsBackAndTheSwapNeverMovesTheWand() {
    learn(2);
    player.holding(ChalkWandItem.create(Mode.LINE));

    PlayerSwapHandItemsEvent swap = adapt.post(swapEvent(true));

    assertThat(swap.isCancelled()).isTrue();
    assertThat(mode()).isEqualTo(Mode.CUBE);
    assertThat(ChalkWandItem.read(player.inventory().mainHand())).isNotNull();
  }

  @Test
  void withoutChalkLineSwappingHandsSwapsAsUsual() {
    player.holding(ChalkWandItem.create(Mode.LINE));

    PlayerSwapHandItemsEvent swap = adapt.post(swapEvent(false));

    assertThat(swap.isCancelled()).isFalse();
    assertThat(mode()).isEqualTo(Mode.LINE);
  }

  @Test
  void aTwoPointGuideCarriesIntoTheNextModeAndAPolylineKeepsItsFirstTwoPoints() {
    learn(2);
    ItemRef wand = ChalkWandItem.create(Mode.POLYLINE);
    List<Point> vertices = List.of(new Point(0, Y, 0), new Point(3, Y, 0), new Point(3, Y, 4));
    ChalkWandItem.writePlan(wand, new Plan(platform.world().uid(), vertices, Plane.XZ));
    player.holding(wand);

    swap(false);
    Plan circle = plan();
    swap(false);
    Plan arc = plan();

    assertThat(circle.points()).containsExactly(vertices.get(0), vertices.get(1));
    assertThat(arc.points()).containsExactly(vertices.get(0), vertices.get(1));
  }

  @Test
  void aGuideTooLargeForTheNextModeKeepsOnlyItsStart() {
    learn(2);
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    List<Point> points = List.of(new Point(0, Y, 0), new Point(40, Y, 0));
    ChalkWandItem.writePlan(wand, new Plan(platform.world().uid(), points, Plane.XZ));
    player.holding(wand);

    swap(false);
    swap(false);

    assertThat(mode()).isEqualTo(Mode.CIRCLE);
    assertThat(plan().points()).containsExactly(points.getFirst());
  }

  @Test
  void theTapeMeasuresTwoClickedBlocksAndTheThirdClickStartsOver() {
    learn(1);
    player.holding(ChalkWandItem.createTape());
    BlockRef first = platform.world().blockAt(0, Y - 1, 0);
    BlockRef second = platform.world().blockAt(3, Y + 3, 0);
    BlockRef third = platform.world().blockAt(7, Y - 1, 7);

    click(InteractAction.RIGHT_CLICK_BLOCK, first);
    Plan started = ChalkWandItem.readTape(player.inventory().mainHand());
    PlayerInteractEvent measured = click(InteractAction.LEFT_CLICK_BLOCK, second);
    Plan finished = ChalkWandItem.readTape(player.inventory().mainHand());
    click(InteractAction.RIGHT_CLICK_BLOCK, third);
    Plan restarted = ChalkWandItem.readTape(player.inventory().mainHand());

    assertThat(started.points()).containsExactly(new Point(0, Y - 1, 0));
    assertThat(finished.points()).containsExactly(new Point(0, Y - 1, 0), new Point(3, Y + 3, 0));
    assertThat(measured.isCancelled()).isTrue();
    assertThat(restarted.points()).containsExactly(new Point(7, Y - 1, 7));
    assertThat(ChalkWandItem.read(player.inventory().mainHand())).isNull();
  }

  @Test
  void theTapeNeedsChalkLine() {
    player.holding(ChalkWandItem.createTape());

    click(InteractAction.RIGHT_CLICK_BLOCK, platform.world().blockAt(0, Y - 1, 0));

    assertThat(ChalkWandItem.readTape(player.inventory().mainHand()).isEmpty()).isTrue();
  }

  @Test
  void aRetiredWandBecomesTheChalkWandInItsModeWithItsGuide() {
    learn(2);
    FakeItem compass = new FakeItem(Id.minecraft("stick"), 1);
    compass.data().set(DataKey.adapt("architect_chalk_tool", DataCodecs.STRING), "compass");
    Plan guide = new Plan(platform.world().uid(), List.of(new Point(0, Y, 0), new Point(2, Y, 0)), Plane.XZ);
    ChalkWandItem.writePlan(compass, guide);
    WandData before = ChalkWandItem.read(compass);
    player.holding(compass);

    click(InteractAction.LEFT_CLICK_AIR, null);
    WandData after = ChalkWandItem.read(player.inventory().mainHand());

    assertThat(before.legacy()).isTrue();
    assertThat(before.mode()).isEqualTo(Mode.CIRCLE);
    assertThat(after.legacy()).isFalse();
    assertThat(after.mode()).isEqualTo(Mode.CIRCLE);
    assertThat(after.plan()).isEqualTo(guide);
  }

  @Test
  void aCubeGuideIsDrawnFromTwoCorners() {
    learn(2);
    ItemRef wand = ChalkWandItem.create(Mode.CUBE);
    player.holding(wand);

    click(InteractAction.LEFT_CLICK_BLOCK, platform.world().blockAt(0, Y - 1, 0));
    click(InteractAction.RIGHT_CLICK_BLOCK, platform.world().blockAt(3, Y + 2, 2));

    assertThat(plan().points()).containsExactly(new Point(0, Y, 0), new Point(3, Y + 3, 2));
    assertThat(chalk.guide(player, ChalkWandItem.read(player.inventory().mainHand())))
        .containsExactlyInAnyOrderElementsOf(ArchitectChalkGeometry.boxEdges(new Point(0, Y, 0), new Point(3, Y + 3, 2)));
  }

  @Test
  void theOffHandHalfOfAChalkClickOnABlockIsCancelledSoItPlacesNothing() {
    learn(1);
    player.holding(ChalkWandItem.create(Mode.LINE));
    player.inventory().setOffHand(new FakeItem(Id.minecraft("stone_bricks"), 64));
    BlockRef ground = platform.world().blockAt(0, Y - 1, 0);

    PlayerInteractEvent main = click(InteractAction.RIGHT_CLICK_BLOCK, ground);
    PlayerInteractEvent off = offHandClick(InteractAction.RIGHT_CLICK_BLOCK, ground);

    assertThat(main.isCancelled()).isTrue();
    assertThat(off.useItem()).isEqualTo(UseResult.DENY);
    assertThat(off.useBlock()).isEqualTo(UseResult.DENY);
  }

  @Test
  void theOffHandHalfOfATapeClickOnABlockIsCancelled() {
    learn(1);
    player.holding(ChalkWandItem.createTape());
    player.inventory().setOffHand(new FakeItem(Id.minecraft("stone_bricks"), 64));

    PlayerInteractEvent off = offHandClick(InteractAction.RIGHT_CLICK_BLOCK, platform.world().blockAt(0, Y - 1, 0));

    assertThat(off.useItem()).isEqualTo(UseResult.DENY);
  }

  @Test
  void anOffHandUseOnTheAirTheWandLeavesAloneStillGoesThrough() {
    learn(1);
    player.holding(ChalkWandItem.create(Mode.LINE));
    player.inventory().setOffHand(new FakeItem(Id.minecraft("bread"), 1));

    PlayerInteractEvent off = offHandClick(InteractAction.RIGHT_CLICK_AIR, null);

    assertThat(off.useItem()).isEqualTo(UseResult.DEFAULT);
  }

  private PlayerInteractEvent offHandClick(InteractAction action, BlockRef block) {
    UseResult blockUse = block == null ? UseResult.DENY : UseResult.DEFAULT;
    return adapt.post(new PlayerInteractEvent(player, action, Hand.OFF_HAND, player.inventory().offHand(), block,
        block == null ? null : BlockFace.UP, null, blockUse, UseResult.DEFAULT));
  }

  @Test
  void oneClickAnywhereOnTheGuidePaysForOneBlockAndTheSameClickAdvances() {
    learn(1);
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    ChalkWandItem.writePlan(wand, new Plan(platform.world().uid(), List.of(new Point(1, Y, 2), new Point(4, Y, 2)), Plane.XZ));
    player.inventory().setOffHand(wand);
    player.holding(new FakeItem(Id.minecraft("stone"), 4));
    assertThat(click(InteractAction.RIGHT_CLICK_BLOCK, platform.world().blockAt(0, Y - 1, 0)).isCancelled()).isFalse();
    assertThat(click(InteractAction.RIGHT_CLICK_BLOCK, platform.world().blockAt(3, Y - 1, 2)).isCancelled()).isTrue();
    platform.scheduler().advance(5);
    BlockRef first = platform.world().blockAt(1, Y, 2);
    assertThat(first.type()).isEqualTo(Id.minecraft("stone"));
    assertThat(player.inventory().mainHand().amount()).isEqualTo(3);
    assertThat(click(InteractAction.RIGHT_CLICK_BLOCK, first).isCancelled()).isTrue();
    platform.scheduler().advance(5);
    assertThat(platform.world().blockAt(2, Y, 2).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(platform.world().blockAt(3, Y, 2).isAir()).isTrue();
  }

  private void learn(int level) {
    profile.getData().getSkillLine("architect").setAdaptation(chalk, level);
  }

  private Mode swap(boolean sneaking) {
    adapt.post(swapEvent(sneaking));
    return mode();
  }

  private PlayerSwapHandItemsEvent swapEvent(boolean sneaking) {
    player.setSneaking(sneaking);
    return new PlayerSwapHandItemsEvent(player, player.inventory().offHand(), player.inventory().mainHand());
  }

  private Mode mode() {
    return ChalkWandItem.read(player.inventory().mainHand()).mode();
  }

  private Plan plan() {
    return ChalkWandItem.read(player.inventory().mainHand()).plan();
  }

  private PlayerInteractEvent click(InteractAction action, BlockRef block) {
    UseResult blockUse = block == null ? UseResult.DENY : UseResult.DEFAULT;
    return adapt.post(new PlayerInteractEvent(player, action, Hand.MAIN_HAND, player.inventory().mainHand(), block,
        BlockFace.UP, null, blockUse, UseResult.DEFAULT));
  }
}
