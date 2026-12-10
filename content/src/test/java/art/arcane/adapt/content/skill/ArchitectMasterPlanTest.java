package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.architect.ArchitectSmartShape;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectMasterPlanTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id SIGN = Id.minecraft("oak_sign");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id GRASS = Id.minecraft("short_grass");
  private static final int Y = 61;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Planner", 0.5D, Y, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void oneClickFillsTheChalkedRectangleFromTheInventory() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.inventory().setOffHand(new FakeItem(STONE, 4));
    player.inventory().setItem(20, new FakeItem(STONE, 10));

    PlayerInteractEvent click = fill();
    platform.scheduler().advance(20);

    assertThat(click.isCancelled()).isTrue();
    assertThat(placed(area(2, 4, 2, 4, Y))).isEqualTo(9);
    assertThat(count(STONE)).isEqualTo(5);
  }

  @Test
  void aFillStopsWhenTheBlocksRunOut() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.inventory().setOffHand(new FakeItem(STONE, 4));

    fill();
    platform.scheduler().advance(20);

    assertThat(placed(area(2, 4, 2, 4, Y))).isEqualTo(4);
    assertThat(count(STONE)).isZero();
  }

  @Test
  void anUprightRectangleFillsToo() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    holdGuide(new Plan(world.uid(), List.of(new Point(2, Y, 5), new Point(4, Y + 2, 5)), Plane.XZ));
    player.inventory().setOffHand(new FakeItem(STONE, 64));

    fill();
    platform.scheduler().advance(20);

    int placed = 0;
    for (int y = Y; y <= Y + 2; y++) {
      placed += placed(area(2, 4, 5, 5, y));
    }
    assertThat(placed).isEqualTo(9);
    assertThat(count(STONE)).isEqualTo(55);
  }

  @Test
  void aRectangleWiderThanTheLimitIsRefused() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    config().masterworkPlanSide = 2;
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.inventory().setOffHand(new FakeItem(STONE, 64));

    fill();
    platform.scheduler().advance(20);

    assertThat(placed(area(2, 4, 2, 4, Y))).isZero();
    assertThat(count(STONE)).isEqualTo(64);
  }

  @Test
  void aRectangleAsWideAsTheLimitFills() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    config().masterworkPlanSide = 3;
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.inventory().setOffHand(new FakeItem(STONE, 64));

    fill();
    platform.scheduler().advance(20);

    assertThat(placed(area(2, 4, 2, 4, Y))).isEqualTo(9);
    assertThat(count(STONE)).isEqualTo(55);
  }

  @Test
  void nothingIsFilledWithoutSneaking() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.setSneaking(false);
    player.inventory().setOffHand(new FakeItem(STONE, 64));

    fill();
    platform.scheduler().advance(20);

    assertThat(placed(area(2, 4, 2, 4, Y))).isZero();
    assertThat(count(STONE)).isEqualTo(64);
  }

  @Test
  void nothingIsFilledWithoutABlockInTheOffHand() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.inventory().setItem(20, new FakeItem(STONE, 64));

    fill();
    platform.scheduler().advance(20);

    assertThat(placed(area(2, 4, 2, 4, Y))).isZero();
    assertThat(count(STONE)).isEqualTo(64);
  }

  @Test
  void aFillTakesOneBlockForEachOpenSpotAndKeepsWhatAlreadyStands() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.inventory().setOffHand(new FakeItem(STONE, 64));
    world.set(new BlockPos(3, Y, 3), new FakeBlockState(DIRT));
    world.set(new BlockPos(2, Y, 4), new FakeBlockState(GRASS));

    fill();
    platform.scheduler().advance(20);

    assertThat(world.blockAt(3, Y, 3).type()).isEqualTo(DIRT);
    assertThat(world.blockAt(2, Y, 4).type()).isEqualTo(STONE);
    assertThat(placed(area(2, 4, 2, 4, Y))).isEqualTo(9);
    assertThat(count(STONE)).isEqualTo(56);
  }

  @Test
  void aSolidBoxIsNoCanvas() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    holdGuide(new Plan(world.uid(), List.of(new Point(2, Y, 2), new Point(4, Y + 2, 4)), Plane.XZ));
    player.inventory().setOffHand(new FakeItem(STONE, 64));

    fill();
    platform.scheduler().advance(20);

    assertThat(count(STONE)).isEqualTo(64);
  }

  @Test
  void nothingIsFilledWithoutMasterwork() {
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.inventory().setOffHand(new FakeItem(STONE, 64));

    fill();
    platform.scheduler().advance(20);

    assertThat(placed(area(2, 4, 2, 4, Y))).isZero();
    assertThat(count(STONE)).isEqualTo(64);
  }

  @Test
  void nothingIsFilledWhereProtectionRefusesThePlacement() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    holdGuide(rectangle(2, 4, 2, 4, Y));
    player.inventory().setOffHand(new FakeItem(STONE, 64));
    platform.protection().deny(true);

    fill();
    platform.scheduler().advance(20);

    assertThat(placed(area(2, 4, 2, 4, Y))).isZero();
    assertThat(count(STONE)).isEqualTo(64);
  }

  @Test
  void smartShapeTurnsEveryBlockInTheChalkedArea() throws ReflectiveOperationException {
    ArchitectSmartShape shape = learnSmartShape();
    profile.getData().addMasterwork(SkillArchitect.ID);
    carryGuide(rectangle(2, 4, 2, 4, Y));
    for (BlockRef block : area(2, 4, 2, 4, Y)) {
      world.set(block.pos(), new FakeBlockState(SIGN, Map.of("rotation", "0")));
    }
    world.set(new BlockPos(3, Y, 3), new FakeBlockState(SIGN, Map.of("rotation", "4")));
    world.set(new BlockPos(6, Y, 3), new FakeBlockState(SIGN, Map.of("rotation", "0")));

    assertThat(rotate(shape, world.blockAt(2, Y, 2))).isTrue();

    for (BlockRef block : area(2, 4, 2, 4, Y)) {
      boolean middle = block.x() == 3 && block.z() == 3;
      assertThat(block.state().property("rotation")).isEqualTo(middle ? "5" : "1");
    }
    assertThat(world.blockAt(6, Y, 3).state().property("rotation")).isEqualTo("0");
  }

  @Test
  void smartShapeOutsideTheChalkedAreaTurnsAsBefore() throws ReflectiveOperationException {
    ArchitectSmartShape shape = learnSmartShape();
    profile.getData().addMasterwork(SkillArchitect.ID);
    carryGuide(rectangle(2, 4, 2, 4, Y));
    world.set(new BlockPos(2, Y, 2), new FakeBlockState(SIGN, Map.of("rotation", "0")));
    world.set(new BlockPos(8, Y, 8), new FakeBlockState(SIGN, Map.of("rotation", "0")));

    assertThat(rotate(shape, world.blockAt(8, Y, 8))).isTrue();

    assertThat(world.blockAt(8, Y, 8).state().property("rotation")).isEqualTo("1");
    assertThat(world.blockAt(2, Y, 2).state().property("rotation")).isEqualTo("0");
  }

  @Test
  void smartShapeTurnsOnlyItsBlockInARectangleWiderThanTheLimit() throws ReflectiveOperationException {
    ArchitectSmartShape shape = learnSmartShape();
    profile.getData().addMasterwork(SkillArchitect.ID);
    config().masterworkPlanSide = 2;
    carryGuide(rectangle(2, 4, 2, 4, Y));
    for (BlockRef block : area(2, 4, 2, 4, Y)) {
      world.set(block.pos(), new FakeBlockState(SIGN, Map.of("rotation", "8")));
    }
    world.set(new BlockPos(2, Y, 2), new FakeBlockState(SIGN, Map.of("rotation", "0")));

    assertThat(rotate(shape, world.blockAt(2, Y, 2))).isTrue();

    for (BlockRef block : area(2, 4, 2, 4, Y)) {
      boolean target = block.x() == 2 && block.z() == 2;
      assertThat(block.state().property("rotation")).isEqualTo(target ? "1" : "8");
    }
  }

  @Test
  void smartShapeTurnsOnlyItsBlockWithoutMasterwork() throws ReflectiveOperationException {
    ArchitectSmartShape shape = learnSmartShape();
    carryGuide(rectangle(2, 4, 2, 4, Y));
    world.set(new BlockPos(2, Y, 2), new FakeBlockState(SIGN, Map.of("rotation", "0")));
    world.set(new BlockPos(2, Y, 4), new FakeBlockState(SIGN, Map.of("rotation", "0")));

    assertThat(rotate(shape, world.blockAt(2, Y, 2))).isTrue();

    assertThat(world.blockAt(2, Y, 4).state().property("rotation")).isEqualTo("0");
  }

  private ArchitectSmartShape learnSmartShape() {
    ArchitectSmartShape shape = (ArchitectSmartShape) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(ArchitectSmartShape.ID);
    profile.getData().getSkillLine("architect").setAdaptation(shape, 1);
    return shape;
  }

  private static boolean rotate(ArchitectSmartShape shape, PlayerRef player, BlockRef target)
      throws ReflectiveOperationException {
    Method rotate = ArchitectSmartShape.class.getDeclaredMethod("rotate", PlayerRef.class, BlockRef.class);
    rotate.setAccessible(true);
    return (boolean) rotate.invoke(shape, player, target);
  }

  private boolean rotate(ArchitectSmartShape shape, BlockRef target) throws ReflectiveOperationException {
    return rotate(shape, player, target);
  }

  private SkillArchitect.Config config() {
    return (SkillArchitect.Config) adapt.core().getAdaptServer().getSkillRegistry().getSkill("architect").getConfig();
  }

  private Plan rectangle(int minX, int maxX, int minZ, int maxZ, int y) {
    return new Plan(world.uid(), List.of(new Point(minX, y, minZ), new Point(maxX, y, maxZ)), Plane.XZ);
  }

  private void holdGuide(Plan plan) {
    ItemRef wand = ChalkWandItem.create(Mode.CUBE);
    ChalkWandItem.writePlan(wand, plan);
    player.holding(wand);
    player.setSneaking(true);
  }

  private void carryGuide(Plan plan) {
    ItemRef wand = ChalkWandItem.create(Mode.CUBE);
    ChalkWandItem.writePlan(wand, plan);
    player.inventory().setItem(1, wand);
  }

  private PlayerInteractEvent fill() {
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private List<BlockRef> area(int minX, int maxX, int minZ, int maxZ, int y) {
    List<BlockRef> blocks = new ArrayList<>();
    for (int x = minX; x <= maxX; x++) {
      for (int z = minZ; z <= maxZ; z++) {
        blocks.add(world.blockAt(x, y, z));
      }
    }
    return blocks;
  }

  private static int placed(List<BlockRef> blocks) {
    int placed = 0;
    for (BlockRef block : blocks) {
      placed += block.isAir() ? 0 : 1;
    }
    return placed;
  }

  private int count(Id type) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }
}
