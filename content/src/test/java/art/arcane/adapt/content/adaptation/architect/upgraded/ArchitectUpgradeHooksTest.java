package art.arcane.adapt.content.adaptation.architect.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks on Master Builder and Skyhook. */
class ArchitectUpgradeHooksTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DOOR = Id.minecraft("oak_door");

  @TempDir
  Path data;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aContributedScaleGrowsTheFaceAndTheFillUntilCancelled() {
    Subscription scale = MasterBuilder.contributeScale(Id.adapt("test/scale"), new MasterBuilder.Scale() {
      @Override
      public int faceSize(PlayerRef player, int base) {
        return base + 2;
      }

      @Override
      public double fillSpeed(PlayerRef player, double base) {
        return base * 2D;
      }

      @Override
      public int fillLimit(PlayerRef player, int base) {
        return base * 3;
      }
    });
    try {
      assertThat(MasterBuilder.scaledFaceReach(bench.player, 1)).isEqualTo(3);
      assertThat(MasterBuilder.scaledFillPace(bench.player, 4)).isEqualTo(8);
      assertThat(MasterBuilder.scaledFillLimit(bench.player, 10)).isEqualTo(30);
    } finally {
      scale.cancel();
    }
    assertThat(MasterBuilder.scaledFaceReach(bench.player, 1)).isEqualTo(1);
    assertThat(MasterBuilder.scaledFillLimit(bench.player, 10)).isEqualTo(10);
  }

  @Test
  void theFaceReachPerLevelIsReadableFromOtherPackages() {
    MasterBuilder builder = bench.upgrade("architect", MasterBuilder.class, 1);

    assertThat(builder.getFaceReach(2)).isEqualTo(2);
  }

  @Test
  void aFillInterceptorTakesTheFillBeforeItStarts() {
    MasterBuilder builder = bench.upgrade("architect", MasterBuilder.class, 1);
    learnChalk();
    ItemRef wand = lineWand();
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(64);
    bench.player.inventory().setItem(8, stone);
    AtomicInteger asked = new AtomicInteger();
    Subscription interceptor = ArchitectChalkLine.onFill((PlayerRef player, WandData guide, @Nullable ItemRef offHand) -> {
      asked.incrementAndGet();
      return true;
    });
    try {
      builder.fill(bench.player, ChalkWandItem.read(wand), FakeBlockState.of("stone"), FakeItem.of("stone"), 1);
    } finally {
      interceptor.cancel();
    }

    assertThat(asked.get()).isEqualTo(1);
    assertThat(BuildBatches.isRunning(bench.player)).isFalse();
    builder.fill(bench.player, ChalkWandItem.read(wand), FakeBlockState.of("stone"), FakeItem.of("stone"), 1);
    assertThat(asked.get()).isEqualTo(1);
    assertThat(BuildBatches.isRunning(bench.player)).isTrue();
  }

  @Test
  void supplyTakesFromTheInventoryAndIsNullWhenNothingHasTheBlock() {
    MasterBuilder builder = bench.upgrade("architect", MasterBuilder.class, 1);
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(2);
    bench.player.holding(stone);

    ItemRef supplied = builder.supply(bench.player, STONE);

    assertThat(supplied).isNotNull();
    assertThat(supplied.type()).isEqualTo(STONE);
    assertThat(bench.count(STONE)).isEqualTo(1);
    assertThat(builder.supply(bench.player, Id.minecraft("oak_planks"))).isNull();
  }

  @Test
  void loadCopyWritesAPatternIntoATemplate() {
    Skyhook skyhook = bench.upgrade("architect", Skyhook.class, 1);
    ItemRef template = template();
    bench.player.holding(template);
    ArchitectPattern pattern = twoStones();

    assertThat(skyhook.loadCopy(bench.player, template, pattern)).isTrue();

    MasonsTemplate.Data written = MasonsTemplate.find().read(bench.player.inventory().mainHand()).orElseThrow();
    assertThat(written.hasPattern()).isTrue();
    assertThat(written.pattern.count()).isEqualTo(2);
    assertThat(skyhook.loadCopy(bench.player, FakeItem.of("paper"), pattern)).isFalse();
  }

  @Test
  void captureBoxCopiesTheBoxUnderTheSideCapAndSkipsIgnoredCells() {
    Skyhook skyhook = bench.upgrade("architect", Skyhook.class, 1);
    ItemRef template = template();
    bench.player.holding(template);
    twoStones();
    Box box = new Box(0D, Y, 0D, 2D, Y + 1D, 1D);

    assertThat(skyhook.captureBox(bench.player, template, box, 1)).isFalse();
    Subscription skip = Skyhook.ignoreCaptured((BlockRef block) -> block.x() == 1);
    try {
      assertThat(skyhook.captureBox(bench.player, template, box, 4)).isTrue();
    } finally {
      skip.cancel();
    }

    assertThat(MasonsTemplate.find().read(bench.player.inventory().mainHand()).orElseThrow().pattern.count()).isEqualTo(1);
  }

  @Test
  void cellsAreWhereAStampLaysItsBlocksUpToTheCap() {
    MasonsTemplate.Data data = new MasonsTemplate.Data();
    data.pattern = twoStones();
    BlockRef origin = bench.world.blockAt(10, Y, 10);

    List<BlockPos> cells = Skyhook.cells(data, origin, 16);

    assertThat(cells).hasSize(2).allMatch((BlockPos pos) -> pos.y() == Y);
    assertThat(Skyhook.cells(data, origin, 1)).hasSize(1);
    assertThat(Skyhook.cells(new MasonsTemplate.Data(), origin, 16)).isEmpty();
  }

  @Test
  void aCopiedDoorStampsBothHalvesForOneItem() {
    Skyhook skyhook = bench.upgrade("architect", Skyhook.class, 1);
    bench.world.set(new BlockPos(0, Y, 0), new FakeBlockState(DOOR, Map.of("half", "lower", "facing", "north")));
    bench.world.set(new BlockPos(0, Y + 1, 0), new FakeBlockState(DOOR, Map.of("half", "upper", "facing", "north")));
    MasonsTemplate.Data data = new MasonsTemplate.Data();
    data.pattern = ArchitectPattern.copy(bench.world, 0, Y, 0, 0, Y + 1, 0);
    assertThat(data.pattern).isNotNull();
    assertThat(data.pattern.count()).isEqualTo(1);
    bench.player.inventory().setItem(8, new FakeItem(DOOR, 1));
    BlockRef anchor = bench.world.blockAt(6, Y, 6);

    skyhook.stamp(bench.player, data, anchor, 1);
    skyhook.stamp(bench.player, data, anchor, 1);
    bench.advance(10);

    assertThat(anchor.type()).isEqualTo(DOOR);
    assertThat(anchor.state().property("half")).isEqualTo("lower");
    assertThat(anchor.relative(BlockFace.UP).type()).isEqualTo(DOOR);
    assertThat(anchor.relative(BlockFace.UP).state().property("half")).isEqualTo("upper");
    assertThat(bench.count(DOOR)).isZero();
  }

  @Test
  void aDoorWhoseUpperCellIsTakenIsNotStamped() {
    Skyhook skyhook = bench.upgrade("architect", Skyhook.class, 1);
    bench.world.set(new BlockPos(0, Y, 0), new FakeBlockState(DOOR, Map.of("half", "lower", "facing", "north")));
    MasonsTemplate.Data data = new MasonsTemplate.Data();
    data.pattern = ArchitectPattern.copy(bench.world, 0, Y, 0, 0, Y, 0);
    bench.player.inventory().setItem(8, new FakeItem(DOOR, 1));
    BlockRef anchor = bench.world.blockAt(6, Y, 6);
    bench.world.set(new BlockPos(6, Y + 1, 6), FakeBlockState.of("stone"));

    skyhook.stamp(bench.player, data, anchor, 1);
    skyhook.stamp(bench.player, data, anchor, 1);
    bench.advance(10);

    assertThat(anchor.isAir()).isTrue();
    assertThat(bench.count(DOOR)).isEqualTo(1);
  }

  private ArchitectPattern twoStones() {
    bench.world.set(new BlockPos(0, Y, 0), FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(1, Y, 0), FakeBlockState.of("stone"));
    return ArchitectPattern.copy(bench.world, 0, Y, 0, 1, Y, 0);
  }

  private ItemRef template() {
    return MasonsTemplate.find().create(new MasonsTemplate.Data());
  }

  private ItemRef lineWand() {
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    bench.player.holding(wand);
    ArchitectChalkLine chalk = chalk();
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 0), new BlockPos(5, Y, 0)))).isTrue();
    return bench.player.inventory().mainHand();
  }

  private void learnChalk() {
    bench.profile.getData().getSkillLine("architect").setAdaptation(chalk(), 2);
  }

  private ArchitectChalkLine chalk() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectChalkLine found) {
        return found;
      }
    }
    throw new AssertionError("chalk line");
  }
}
