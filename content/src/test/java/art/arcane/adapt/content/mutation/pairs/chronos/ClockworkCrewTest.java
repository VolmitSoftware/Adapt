package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Architect, third ability: Clockwork Crew fills a wound chalk guide from the owner's supplies. */
class ClockworkCrewTest {
  private static final int Y = SignatureBench.Y;
  private static final int Z = 4;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void windingFillsTheGuideFromInventory() {
    learn(1);
    kit(60D, 16);
    guide(0, 9);

    PlayerInteractEvent wind = wind();
    bench.advance(40);

    assertThat(wind.isCancelled()).isTrue();
    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(10);
    assertThat(bench.count(STONE)).isEqualTo(6);
    assertThat(ChronoTimeBottle.getStoredSeconds(bench.player.inventory().mainHand())).isCloseTo(59.5D, within(1.0E-6D));
  }

  @Test
  void aLevelOneCrewLaysAboutThirtyTwoBlocksASecond() {
    learn(1);
    kit(60D, 64);
    guide(0, 39);

    wind();
    bench.advance(20);

    assertThat(bench.placed(STONE, line(0, 39))).isBetween(28, 36);
  }

  @Test
  void aLevelThreeCrewLaysFourTimesAsFast() {
    learn(3);
    kit(60D, 64);
    guide(0, 39);

    wind();
    bench.advance(20);

    assertThat(bench.placed(STONE, line(0, 39))).isEqualTo(40);
  }

  @Test
  void clickingOffTheGuideDoesNothing() {
    learn(3);
    kit(60D, 16);
    guide(0, 9);

    PlayerInteractEvent click = AuraBench.use(bench, bench.world.blockAt(0, Y - 1, Z + 3));
    bench.advance(40);

    assertThat(click.isCancelled()).isFalse();
    assertThat(bench.placed(STONE, line(0, 9))).isZero();
  }

  @Test
  void noPerFillCapAndNoFillRateLimit() {
    learn(1);
    kit(60D, 64);
    bench.player.inventory().addItem(new FakeItem(STONE, 64));
    bench.player.inventory().addItem(new FakeItem(STONE, 64));
    ArchitectChalkLine chalk = chalk();
    assertThat(chalk.setGuide(bench.player, ChalkWandItem.Mode.CUBE, List.of(new BlockPos(-12, Y, -12),
        new BlockPos(12, Y, 12)))).isTrue();
    ChalkWandItem.WandData wand = ArchitectChalkLine.plannedWand(bench.player);
    List<ChalkWandItem.Point> ring = ArchitectChalkFill.fill(wand.mode(), wand.plan(), ArchitectChalkFill.Shape.OUTLINE,
        4, 1, chalk.arcRadiusLimit());
    assertThat(ring.size()).isGreaterThan(64);

    AuraBench.use(bench, bench.world.blockAt(-12, Y - 1, -12));
    bench.advance(200);

    int laid = 0;
    for (ChalkWandItem.Point point : ring) {
      laid += bench.world.blockAt(point.x(), point.y(), point.z()).type().equals(STONE) ? 1 : 0;
    }
    assertThat(laid).isEqualTo(ring.size());

    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    for (int round = 0; round < 4; round++) {
      int z = 16 + round;
      assertThat(chalk.setGuide(bench.player, ChalkWandItem.Mode.LINE, List.of(new BlockPos(0, Y, z),
          new BlockPos(4, Y, z)))).isTrue();
      AuraBench.use(bench, bench.world.blockAt(0, Y - 1, z));
      bench.advance(10);
      assertThat(bench.placed(STONE, line(0, 4, z))).isEqualTo(5);
    }
  }

  @Test
  void pausesBeyondFortyEightBlocksAndResumes() {
    learn(1);
    kit(60D, 16);
    guide(0, 9);
    bench.player.moveTo(new Loc(bench.world, 80.5D, Y, 4.5D));

    wind();
    bench.advance(40);
    assertThat(bench.placed(STONE, line(0, 9))).isZero();

    bench.player.moveTo(new Loc(bench.world, 0.5D, Y, 0.5D));
    bench.advance(40);

    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(10);
  }

  @Test
  void pausesWhenBlocksRunOut() {
    learn(1);
    kit(60D, 3);
    guide(0, 9);

    wind();
    bench.advance(40);
    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(3);

    bench.player.inventory().addItem(new FakeItem(STONE, 7));
    bench.advance(80);

    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(10);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void pausesWhenStoredTimeRunsOut() {
    learn(1);
    kit(0.2D, 16);
    guide(0, 9);

    wind();
    bench.advance(40);
    assertThat(bench.placed(STONE, line(0, 9))).isBetween(3, 4);

    bench.player.inventory().setMainHand(ChronoTimeBottle.withStoredSeconds(10D));
    bench.advance(80);

    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(10);
  }

  @Test
  void occupiedCellsAreSkippedAndRetried() {
    learn(1);
    kit(60D, 16);
    guide(0, 9);
    FakeLiving zombie = MutationKit.zombie(bench.world, 5.5D, Y, Z + 0.5D);

    wind();
    bench.advance(40);
    assertThat(bench.world.blockAt(5, Y, Z).isAir()).isTrue();
    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(9);

    zombie.remove();
    bench.advance(20);

    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(10);
  }

  @Test
  void protectedCellsAreSkipped() {
    learn(1);
    kit(60D, 16);
    guide(0, 9);
    Protector deny = new DenyEastOf(5D);
    AdaptApi.protection().register(deny);
    try {
      wind();
      bench.advance(40);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(bench.placed(STONE, line(0, 5))).isEqualTo(6);
    assertThat(bench.placed(STONE, line(6, 9))).isZero();
    assertThat(bench.count(STONE)).isEqualTo(10);
  }

  @Test
  void placementsAreRecordedAsPlayerPlaced() {
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    try {
      learn(1);
      kit(60D, 16);
      guide(0, 9);

      wind();
      bench.advance(40);

      for (BlockRef cell : line(0, 9)) {
        assertThat(XpProvenance.isPlayerPlaced(cell)).isTrue();
      }
    } finally {
      AdaptPorts.uninstall(WorldDataPort.class);
    }
  }

  @Test
  void windingSurvivesARelog() {
    learn(1);
    kit(60D, 16);
    guide(0, 9);

    wind();
    bench.advance(2);
    int before = bench.placed(STONE, line(0, 9));
    assertThat(before).isBetween(1, 9);
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.player.setOnline(false);
    bench.advance(40);
    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(before);

    bench.player.setOnline(true);
    bench.adapt.join(bench.player);
    bench.adapt.awaitTicks(() -> bench.placed(STONE, line(0, 9)) == 10, 10_000L);

    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(10);
  }

  @Test
  void windingAgainStopsTheCrew() {
    learn(1);
    kit(60D, 16);
    guide(0, 9);

    wind();
    bench.advance(2);
    PlayerInteractEvent stop = wind();
    bench.advance(2);
    int stopped = bench.placed(STONE, line(0, 9));
    bench.advance(40);

    assertThat(stop.isCancelled()).isTrue();
    assertThat(bench.placed(STONE, line(0, 9))).isEqualTo(stopped).isLessThan(10);
  }

  private void learn(int level) {
    bench.ability("chronos", "architect", AbilitySlot.THIRD, level);
    bench.upgrade("architect", MasterBuilder.class, 1);
  }

  /** A bottle in the main hand, a chalk wand on the hotbar and the building block in the off hand. */
  private void kit(double seconds, int stone) {
    bench.player.inventory().setMainHand(ChronoTimeBottle.withStoredSeconds(seconds));
    bench.player.inventory().setItem(1, ChalkWandItem.create(ChalkWandItem.Mode.LINE));
    bench.player.inventory().setOffHand(new FakeItem(STONE, stone));
  }

  private ArchitectChalkLine chalk() {
    return (ArchitectChalkLine) bench.registry.getAdaptation(ArchitectChalkLine.ID);
  }

  private void guide(int fromX, int toX) {
    assertThat(chalk().setGuide(bench.player, ChalkWandItem.Mode.LINE, List.of(new BlockPos(fromX, Y, Z),
        new BlockPos(toX, Y, Z)))).isTrue();
  }

  private List<BlockRef> line(int fromX, int toX) {
    return line(fromX, toX, Z);
  }

  private List<BlockRef> line(int fromX, int toX, int z) {
    List<BlockRef> cells = new ArrayList<>();
    for (int x = fromX; x <= toX; x++) {
      cells.add(bench.world.blockAt(x, Y, z));
    }
    return cells;
  }

  private PlayerInteractEvent wind() {
    return AuraBench.use(bench, bench.world.blockAt(0, Y - 1, Z));
  }

  /** Refuses every check east of a line. */
  private record DenyEastOf(double x) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return location == null || location.x() <= x;
    }
  }
}
