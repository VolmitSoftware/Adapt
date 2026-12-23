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
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Nether leading Architect, second ability: Hellroad bores a tunnel along a chalk line. */
class HellroadTest {
  private static final Id NETHERRACK = Id.minecraft("netherrack");
  private static final int Y = SignatureBench.Y;
  private static final int RIDGE = 44;

  @TempDir
  Path data;

  private NetherBench nether;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillArchitect.class, "architect");
    bench = nether.bench;
    for (int x = 0; x <= RIDGE; x++) {
      for (int y = Y; y <= Y + 4; y++) {
        for (int z = -2; z <= 2; z++) {
          bench.world.set(x, y, z, "netherrack");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aLineGuideWithAPickaxeInTheOffHandClearsTheSectionAlongIt() {
    setUp(1, 20);

    bore();

    for (int x = 0; x < 20; x++) {
      for (int y = Y; y < Y + 3; y++) {
        for (int z = -1; z <= 1; z++) {
          assertThat(bench.world.blockAt(x, y, z).isAir()).as("%d %d %d", x, y, z).isTrue();
        }
      }
      assertThat(type(x, Y + 3, 0)).isEqualTo(NETHERRACK);
      assertThat(type(x, Y, 2)).isEqualTo(NETHERRACK);
    }
    assertThat(type(20, Y, 0)).isEqualTo(NETHERRACK);
  }

  @Test
  void theTopLevelBoresATallerTunnel() {
    setUp(3, 10);

    bore();

    assertThat(bench.world.blockAt(5, Y + 3, 0).isAir()).isTrue();
    assertThat(type(5, Y + 4, 0)).isEqualTo(NETHERRACK);
  }

  @Test
  void placedBlocksOresAndDebrisAreLeft() {
    setUp(1, 12);
    bench.world.set(4, Y, 0, "nether_quartz_ore");
    bench.world.set(6, Y + 1, 1, "ancient_debris");
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(8, Y, -1), bench.player);

      bore();
    } finally {
      placed.uninstall();
    }

    assertThat(type(4, Y, 0)).isEqualTo(Id.minecraft("nether_quartz_ore"));
    assertThat(type(6, Y + 1, 1)).isEqualTo(Id.minecraft("ancient_debris"));
    assertThat(type(8, Y, -1)).isEqualTo(NETHERRACK);
    assertThat(bench.world.blockAt(5, Y, 0).isAir()).isTrue();
  }

  @Test
  void blocksNextToLavaOrWaterAreLeft() {
    setUp(1, 12);
    bench.world.set(3, Y + 3, 0, "lava");
    bench.world.set(7, Y, 2, "water");

    bore();

    assertThat(type(3, Y + 2, 0)).isEqualTo(NETHERRACK);
    assertThat(type(7, Y, 1)).isEqualTo(NETHERRACK);
    assertThat(bench.world.blockAt(3, Y + 1, 0).isAir()).isTrue();
  }

  @Test
  void nothingDrops() {
    setUp(1, 12);

    bore();

    assertThat(bench.world.blockAt(6, Y, 0).isAir()).isTrue();
    assertThat(bench.world.items()).isEmpty();
    assertThat(bench.count(NETHERRACK)).isZero();
  }

  @Test
  void claimedBlocksAreSkipped() {
    setUp(1, 20);
    Protector claim = new DenyEastOf(10D);
    AdaptApi.protection().register(claim);
    try {
      bore();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.world.blockAt(5, Y, 0).isAir()).isTrue();
    for (int x = 10; x < 20; x++) {
      assertThat(type(x, Y, 0)).as("x %d", x).isEqualTo(NETHERRACK);
    }
  }

  @Test
  void theLengthCapStopsTheBore() {
    setUp(1, RIDGE);

    bore();

    assertThat(bench.world.blockAt(31, Y, 0).isAir()).isTrue();
    assertThat(type(32, Y, 0)).isEqualTo(NETHERRACK);
  }

  @Test
  void theBoreWearsTheOffHandPickaxeAndStopsBeforeItBreaks() {
    setUp(1, 20);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250);
    pickaxe.setDamage(247);
    bench.player.inventory().setOffHand(pickaxe);

    bore();

    ItemRef held = bench.player.inventory().offHand();
    assertThat(held.type()).isEqualTo(Id.minecraft("iron_pickaxe"));
    assertThat(held.damage()).isGreaterThan(247).isLessThan(250);
    assertThat(type(19, Y, 0)).isEqualTo(NETHERRACK);
  }

  @Test
  void theBoreGoesOnAfterThePickaxeWearsWhenEveryReadIsANewReference() {
    setUp(1, 20);
    ((FakeInventory) bench.player.inventory()).mirroringReads();

    bore();

    assertThat(bench.world.blockAt(19, Y, 0).isAir()).isTrue();
    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(20);
  }

  @Test
  void theCooldownStopsASecondBore() {
    setUp(1, 10);
    bore();
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(20, Y, 0), new BlockPos(29, Y, 0))))
        .isTrue();

    bore();

    assertThat(type(25, Y, 0)).isEqualTo(NETHERRACK);
  }

  @Test
  void wreckingHandDoesNotTakeTheClickAsAnUndo() {
    setUp(1, 10);
    bench.upgrade("architect", WreckingHand.class, 1);

    bore();

    assertThat(bench.world.blockAt(5, Y, 0).isAir()).isTrue();
  }

  @Test
  void withoutAPickaxeInTheOffHandNothingIsBored() {
    setUp(3, 10);
    bench.player.inventory().setOffHand(null);

    bore();

    assertThat(type(5, Y, 0)).isEqualTo(NETHERRACK);
  }

  private void setUp(int level, int length) {
    nether.learn(AbilitySlot.SECOND, level, Hellroad.class);
    bench.upgrade("architect", MasterBuilder.class, 1);
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    assertThat(chalk).isNotNull();
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 0), new BlockPos(length - 1, Y, 0))))
        .isTrue();
    bench.player.inventory().setOffHand(FakeItem.tool("diamond_pickaxe", 1561));
  }

  private void bore() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSneaking(false);
    bench.advance(200);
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
