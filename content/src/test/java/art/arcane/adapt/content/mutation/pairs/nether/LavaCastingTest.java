package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Nether leading Architect, first ability: Lava Casting pays basalt and blackstone builds from lava buckets. */
class LavaCastingTest {
  private static final Id BRICKS = Id.minecraft("polished_blackstone_bricks");
  private static final Id OBSIDIAN = Id.minecraft("obsidian");
  private static final Id LAVA_BUCKET = Id.minecraft("lava_bucket");
  private static final Id BUCKET = Id.minecraft("bucket");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private NetherBench nether;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillArchitect.class, "architect");
    bench = nether.bench;
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aChalkFillWithNoBricksLeftCastsTheWallAndSpendsOneBucketAtLevelThree() {
    LavaCasting ability = setUp(3, 20, BRICKS, 3);

    fill();

    assertThat(bench.placed(BRICKS, row(20))).isEqualTo(20);
    assertThat(bench.count(BUCKET)).isEqualTo(1);
    assertThat(bench.count(LAVA_BUCKET)).isEqualTo(2);
    assertThat(ability.credits(bench.player)).isEqualTo(64 - 20);
  }

  @Test
  void undoRemovesCastStoneWithoutMintingBricks() {
    LavaCasting ability = setUp(3, 20, BRICKS, 1);
    WreckingHand hand = bench.upgrade("architect", WreckingHand.class, 1);
    fill();
    assertThat(bench.placed(BRICKS, row(20))).isEqualTo(20);
    assertThat(hand.undo(bench.player, Set.of(MasterBuilder.ID, ArchitectChalkLine.ID))).isTrue();
    bench.advance(80);
    assertThat(bench.placed(BRICKS, row(20))).isZero();
    assertThat(bench.count(BRICKS)).isEqualTo(1);
    assertThat(ability.credits(bench.player)).isEqualTo(44);
  }

  @Test
  void undoOfAMixedWallReturnsOnlyRealSupplies() {
    LavaCasting ability = setUp(1, 10, BRICKS, 1);
    WreckingHand hand = bench.upgrade("architect", WreckingHand.class, 1);
    bench.player.inventory().setItem(12, new FakeItem(BRICKS, 4));
    fill();
    assertThat(bench.placed(BRICKS, row(10))).isEqualTo(10);
    assertThat(hand.undo(bench.player, Set.of(MasterBuilder.ID, ArchitectChalkLine.ID))).isTrue();
    bench.advance(80);
    assertThat(bench.placed(BRICKS, row(10))).isZero();
    assertThat(bench.count(BRICKS)).isEqualTo(5);
    assertThat(ability.credits(bench.player)).isEqualTo(10);
  }

  @Test
  void aLowerLevelEmptiesMoreBuckets() {
    LavaCasting ability = setUp(1, 20, BRICKS, 3);

    fill();

    assertThat(bench.placed(BRICKS, row(20))).isEqualTo(20);
    assertThat(bench.count(BUCKET)).isEqualTo(2);
    assertThat(ability.credits(bench.player)).isEqualTo(32 - 20);
  }

  @Test
  void thePatternBlockIsNotSpentAndSuppliesGoFirst() {
    LavaCasting ability = setUp(1, 10, BRICKS, 1);
    bench.player.inventory().setItem(12, new FakeItem(BRICKS, 4));

    fill();

    assertThat(bench.placed(BRICKS, row(10))).isEqualTo(10);
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(BRICKS);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
    assertThat(bench.count(BRICKS)).isEqualTo(1);
    assertThat(ability.credits(bench.player)).isEqualTo(16 - 6);
  }

  @Test
  void obsidianIsNeverCast() {
    LavaCasting ability = setUp(3, 10, OBSIDIAN, 2);

    fill();

    assertThat(bench.placed(OBSIDIAN, row(10))).isEqualTo(1);
    assertThat(bench.count(LAVA_BUCKET)).isEqualTo(2);
    assertThat(ability.credits(bench.player)).isZero();
  }

  @Test
  void withoutALavaBucketOnlyThePatternIsLaid() {
    setUp(3, 10, BRICKS, 0);

    fill();

    assertThat(bench.placed(BRICKS, row(10))).isEqualTo(1);
  }

  @Test
  void castBlocksAreRecordedAsPlacedSoMiningThemPaysNoXp() {
    setUp(2, 6, BRICKS, 1);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      fill();

      for (BlockRef block : row(6)) {
        assertThat(XpProvenance.wasPlaced(block)).as("%s", block.pos()).isTrue();
      }
    } finally {
      placed.uninstall();
    }
  }

  @Test
  void blocksInAClaimAreNotLaidAndSpendNoCredit() {
    LavaCasting ability = setUp(1, 10, BRICKS, 1);
    Protector claim = new DenyEastOf(4.5D);
    AdaptApi.protection().register(claim);
    try {
      fill();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.placed(BRICKS, row(5))).isEqualTo(5);
    for (int x = 5; x < 10; x++) {
      assertThat(bench.world.blockAt(x, Y, 0).type()).as("x %d", x).isNotEqualTo(BRICKS);
    }
    assertThat(ability.credits(bench.player)).isEqualTo(16 - 5);
  }

  /** Lava Casting at {@code level}, Master Builder, a line guide {@code length} long, one pattern block and buckets. */
  private LavaCasting setUp(int level, int length, Id pattern, int buckets) {
    LavaCasting ability = nether.learn(AbilitySlot.FIRST, level, LavaCasting.class);
    bench.upgrade("architect", MasterBuilder.class, 3);
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    assertThat(chalk).isNotNull();
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 0), new BlockPos(length - 1, Y, 0))))
        .isTrue();
    bench.player.inventory().setOffHand(new FakeItem(pattern, 1));
    for (int slot = 0; slot < buckets; slot++) {
      bench.player.inventory().setItem(9 + slot, FakeItem.of("lava_bucket"));
    }
    return ability;
  }

  private void fill() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSneaking(false);
    bench.advance(80);
  }

  private List<BlockRef> row(int length) {
    List<BlockRef> cells = new ArrayList<>();
    for (int x = 0; x < length; x++) {
      cells.add(bench.world.blockAt(x, Y, 0));
    }
    return cells;
  }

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
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim, Id adaptation) {
      return location == null || location.x() <= x;
    }
  }
}
