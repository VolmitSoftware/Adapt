package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Architect, second ability: Surveyor's Run turns a sprint into a chalk guide Master Builder fills. */
class SurveyorsRunTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int GROUND = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillArchitect.class));
    for (int x = -2; x <= 14; x++) {
      for (int z = -130; z <= 2; z++) {
        bench.world.set(x, GROUND, z, "stone");
      }
    }
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theGuideFollowsTheGroundUnderEachStepOverJumpsAndHills() {
    learn(1);
    assertThat(bench.handler("agility", "architect", AbilitySlot.SECOND, SurveyorsRun.class)).isNotNull();
    for (int z = -6; z >= -12; z--) {
      bench.world.set(0, GROUND + 1, z, "stone");
    }

    click();
    Loc at = bench.player.location();
    for (int z = 1; z <= 10; z++) {
      double y = z == 3 ? SignatureBench.Y + 1.5D : z >= 6 ? SignatureBench.Y + 1D : SignatureBench.Y;
      at = sprint(at, 0.5D, y, 0.5D - z);
    }
    click();

    WandData wand = wand();
    assertThat(wand.mode()).isEqualTo(Mode.POLYLINE);
    List<Point> points = wand.plan().points();
    assertThat(points.getFirst()).isEqualTo(new Point(0, SignatureBench.Y, 0));
    assertThat(points.getLast()).isEqualTo(new Point(0, SignatureBench.Y + 1, -10));
    for (Point point : points) {
      assertThat(bench.world.blockAt(point.x(), point.y(), point.z()).isAir()).as("%s", point).isTrue();
      assertThat(bench.world.blockAt(point.x(), point.y() - 1, point.z()).isAir()).as("%s", point).isFalse();
    }
  }

  @Test
  void theSurveyStopsAtTheLengthCapAndFinishesItself() {
    learn(1);

    click();
    run(80);

    assertThat(wand().plan().points().getLast()).isEqualTo(new Point(0, SignatureBench.Y, -63));
  }

  @Test
  void aHigherLevelSurveysPastTheFirstLevelsCap() {
    learn(2);

    click();
    run(100);
    click();

    assertThat(wand().plan().points().getLast().z()).isLessThan(-63);
  }

  @Test
  void aFillAlongTheSurveyKeepsMasterBuildersLimitAndPaysEveryBlock() {
    learn(2);
    bench.upgrade("architect", MasterBuilder.class, 1);
    click();
    run(80);
    click();
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    bench.player.inventory().setItem(9, new FakeItem(STONE, 64));

    click();
    bench.advance(60);

    int laid = bench.placed(STONE, row(-80, 0));
    assertThat(laid).isEqualTo(64);
    assertThat(bench.count(STONE)).isEqualTo(128 - laid);
  }

  @Test
  void aRouteLongerThanOneGuideIsFilledStretchByStretch() {
    learn(3);
    bench.upgrade("architect", MasterBuilder.class, 3);
    click();
    run(150);
    click();
    int firstEnd = wand().plan().points().getLast().z();
    assertThat(firstEnd).isGreaterThan(-150);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    bench.player.inventory().setItem(9, new FakeItem(STONE, 64));
    bench.player.inventory().setItem(10, new FakeItem(STONE, 64));

    click();
    bench.advance(60);
    assertThat(bench.placed(STONE, row(firstEnd, 0))).isEqualTo(1 - firstEnd);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    click();

    assertThat(wand().plan().points().getFirst().z()).isEqualTo(firstEnd);
    click();
    bench.advance(60);
    assertThat(bench.world.blockAt(0, SignatureBench.Y, firstEnd - 5).type()).isEqualTo(STONE);
  }

  @Test
  void aSolidFillLaysARoadAcrossTheRoute() {
    learn(1);
    bench.upgrade("architect", MasterBuilder.class, 1);
    bench.profile.getData().getPreferences().set(MasterBuilder.ID.toString(), "shape",
        ArchitectChalkFill.Shape.DISC.name());
    click();
    run(10);
    click();
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));

    click();
    bench.advance(40);

    for (int x = -1; x <= 1; x++) {
      assertThat(bench.world.blockAt(x, SignatureBench.Y, -5).type()).as("x %d", x).isEqualTo(STONE);
    }
  }

  @Test
  void withoutMasterBuilderTheSurveyDrawsButCannotFill() {
    learn(3);
    click();
    run(10);
    click();
    assertThat(wand().plan().points()).hasSizeGreaterThanOrEqualTo(2);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));

    click();
    bench.advance(40);

    assertThat(bench.placed(STONE, row(-10, 0))).isZero();
    assertThat(bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void aNewSurveyReplacesTheOldGuide() {
    learn(1);
    click();
    run(10);
    click();

    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 0F, 0F));
    click();
    Loc at = bench.player.location();
    for (int x = 1; x <= 10; x++) {
      at = sprint(at, 0.5D + x, SignatureBench.Y, 0.5D);
    }
    click();

    List<Point> points = wand().plan().points();
    assertThat(points.getLast()).isEqualTo(new Point(10, SignatureBench.Y, 0));
    assertThat(points).allMatch((Point point) -> point.z() == 0);
  }

  @Test
  void walkingWithoutSprintRecordsNothing() {
    learn(1);
    click();
    bench.player.setSprinting(false);
    Loc at = bench.player.location();
    for (int z = 1; z <= 10; z++) {
      Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D - z, 180F, 0F);
      bench.player.moveTo(to);
      bench.adapt.post(new PlayerMoveEvent(bench.player, at, to));
      at = to;
    }
    click();

    assertThat(wand().plan().points()).isEmpty();
  }

  private void run(int steps) {
    Loc at = bench.player.location();
    for (int z = 1; z <= steps; z++) {
      at = sprint(at, 0.5D, SignatureBench.Y, 0.5D - z);
    }
  }

  private Loc sprint(Loc from, double x, double y, double z) {
    Loc to = new Loc(bench.world, x, y, z, 180F, 0F);
    bench.player.setSprinting(true);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
    return to;
  }

  private PlayerInteractEvent click() {
    bench.player.setSneaking(true);
    PlayerInteractEvent click = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY,
        UseResult.DEFAULT));
    bench.player.setSneaking(false);
    return click;
  }

  private WandData wand() {
    WandData wand = ChalkWandItem.read(bench.player.inventory().mainHand());
    assertThat(wand).isNotNull();
    return wand;
  }

  private List<BlockRef> row(int fromZ, int toZ) {
    List<BlockRef> cells = new ArrayList<>();
    for (int z = fromZ; z <= toZ; z++) {
      cells.add(bench.world.blockAt(0, SignatureBench.Y, z));
    }
    return cells;
  }

  private void learn(int level) {
    bench.ability("agility", "architect", AbilitySlot.SECOND, level);
  }
}
