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
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Nether leading Architect, third ability: Cooling Field cools the lava inside a chalk box into stone. */
class CoolingFieldTest {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id BASALT = Id.minecraft("basalt");
  private static final Id BLACKSTONE = Id.minecraft("blackstone");
  private static final int SURFACE = SignatureBench.Y - 1;
  private static final int LAKE = 30;

  @TempDir
  Path data;

  private NetherBench nether;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillArchitect.class, "architect");
    bench = nether.bench;
    for (int x = 0; x < LAKE; x++) {
      for (int z = 0; z < 10; z++) {
        bench.world.set(x, SURFACE, z, "lava");
        bench.world.set(x, SURFACE - 1, z, "lava");
      }
    }
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void lavaSourcesInsideTheGuideCoolIntoBasalt() {
    setUp(1, 10, 10);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      fill();

      for (int x = 0; x < 10; x++) {
        for (int z = 0; z < 10; z++) {
          assertThat(type(x, SURFACE, z)).as("%d %d", x, z).isEqualTo(BASALT);
          assertThat(type(x, SURFACE - 1, z)).isEqualTo(LAVA);
        }
      }
      assertThat(XpProvenance.wasPlaced(bench.world.blockAt(3, SURFACE, 3))).isTrue();
    } finally {
      placed.uninstall();
    }
    assertThat(type(10, SURFACE, 0)).isEqualTo(LAVA);
  }

  @Test
  void aWiderBoxIsCutAtTheLevelsSideAndAHigherLevelCoolsMore() {
    setUp(1, 20, 1);

    fill();

    assertThat(type(15, SURFACE, 0)).isEqualTo(BASALT);
    assertThat(type(16, SURFACE, 0)).isEqualTo(LAVA);
  }

  @Test
  void theSecondLevelReachesTwentyFourBlocks() {
    setUp(2, 20, 1);

    fill();

    assertThat(type(19, SURFACE, 0)).isEqualTo(BASALT);
  }

  @Test
  void flowingLavaIsSkipped() {
    setUp(1, 10, 10);
    bench.world.set(new BlockPos(4, SURFACE, 4), new FakeBlockState(LAVA, Map.of("level", "3")));

    fill();

    assertThat(type(4, SURFACE, 4)).isEqualTo(LAVA);
    assertThat(type(5, SURFACE, 4)).isEqualTo(BASALT);
  }

  @Test
  void claimedBlocksAreSkipped() {
    setUp(1, 10, 10);
    Protector claim = new DenyEastOf(5D);
    AdaptApi.protection().register(claim);
    try {
      fill();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(type(2, SURFACE, 2)).isEqualTo(BASALT);
    assertThat(type(7, SURFACE, 2)).isEqualTo(LAVA);
  }

  @Test
  void wreckingHandsUndoTurnsTheFieldBackToLava() {
    setUp(1, 6, 6);
    WreckingHand hand = bench.upgrade("architect", WreckingHand.class, 1);
    fill();
    assertThat(type(3, SURFACE, 3)).isEqualTo(BASALT);

    assertThat(hand.undo(bench.player, Set.of(MasterBuilder.ID))).isTrue();
    bench.advance(40);

    assertThat(type(3, SURFACE, 3)).isEqualTo(LAVA);
    assertThat(type(0, SURFACE, 0)).isEqualTo(LAVA);
  }

  @Test
  void theCooldownStopsASecondFill() {
    setUp(1, 6, 6);
    fill();
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    assertThat(chalk.setGuide(bench.player, Mode.CUBE, List.of(new BlockPos(10, SURFACE, 0),
        new BlockPos(15, SURFACE, 5)))).isTrue();

    fill();

    assertThat(type(12, SURFACE, 2)).isEqualTo(LAVA);
  }

  @Test
  void aHeldBlackstoneIsLaidAndNotSpent() {
    setUp(1, 6, 6);
    bench.player.inventory().setOffHand(new FakeItem(BLACKSTONE, 1));

    fill();

    assertThat(type(3, SURFACE, 3)).isEqualTo(BLACKSTONE);
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(BLACKSTONE);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void anOffHandBlockThatIsNotStoneLeavesTheFillToMasterBuilder() {
    setUp(1, 6, 6);
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("oak_planks"), 64));

    fill();

    assertThat(type(3, SURFACE, 3)).isEqualTo(LAVA);
  }

  private void setUp(int level, int sizeX, int sizeZ) {
    nether.learn(AbilitySlot.THIRD, level, CoolingField.class);
    bench.upgrade("architect", MasterBuilder.class, 1);
    bench.player.holding(ChalkWandItem.create(Mode.CUBE));
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    assertThat(chalk).isNotNull();
    assertThat(chalk.setGuide(bench.player, Mode.CUBE, List.of(new BlockPos(0, SURFACE, 0),
        new BlockPos(sizeX - 1, SURFACE, sizeZ - 1)))).isTrue();
  }

  private void fill() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSneaking(false);
    bench.advance(60);
  }

  private Id type(int x, int y, int z) {
    return bench.world.blockAt(x, y, z).type();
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
      return location == null || location.x() < x;
    }
  }
}
