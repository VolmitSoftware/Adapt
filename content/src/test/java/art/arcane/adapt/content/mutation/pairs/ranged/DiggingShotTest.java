package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlacements;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Excavation, first ability: Digging Shot digs the 3 by 3 plane around the soft ground an arrow strikes. */
class DiggingShotTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final int Y = SignatureBench.Y + 1;
  private static final int Z = 8;
  private static final BlockPos BANK = new BlockPos(0, Y, Z);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillExcavation.class));
    archery = new Archery(bench);
    for (int x = -1; x <= 1; x++) {
      for (int y = -1; y <= 1; y++) {
        for (int z = Z - 1; z <= Z + 1; z++) {
          bench.world.set(new BlockPos(x, Y + y, z), FakeBlockState.of("dirt"));
        }
      }
    }
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    bench.close();
  }

  private void shoot(BlockPos at, BlockFace face) {
    archery.hitBlock(archery.loose(), at, face);
    bench.advance(30);
  }

  private boolean air(int x, int y, int z) {
    return bench.world.blockAt(x, y, z).isAir();
  }

  @Test
  void anArrowIntoABankDigsTheWholePlaneAcrossTheFaceAtTheFirstLevel() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);

    shoot(BANK, BlockFace.NORTH);

    for (int x = -1; x <= 1; x++) {
      for (int y = -1; y <= 1; y++) {
        assertThat(air(x, Y + y, Z)).as("x %d y %d", x, y).isTrue();
      }
    }
    assertThat(bench.world.blockAt(0, Y, Z + 1).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(0, Y, Z - 1).type()).isEqualTo(DIRT);
  }

  @Test
  void aTopFaceHitDigsTheLevelPlaneAndLeavesTheBlockBelow() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);

    shoot(BANK, BlockFace.UP);

    for (int x = -1; x <= 1; x++) {
      for (int z = Z - 1; z <= Z + 1; z++) {
        assertThat(air(x, Y, z)).as("x %d z %d", x, z).isTrue();
      }
    }
    assertThat(bench.world.blockAt(0, Y - 1, Z).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(0, Y + 1, Z).type()).isEqualTo(DIRT);
  }

  @Test
  void theDugBlocksLandInYourInventory() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);

    shoot(BANK, BlockFace.NORTH);

    assertThat(bench.player.inventory().contains(DIRT, 9)).isTrue();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void hardBlocksInThePlaneAreLeftAlone() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 3);
    bench.world.set(new BlockPos(1, Y, Z), FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(0, Y + 1, Z), FakeBlockState.of("oak_planks"));

    shoot(BANK, BlockFace.NORTH);

    assertThat(bench.world.blockAt(1, Y, Z).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(bench.world.blockAt(0, Y + 1, Z).type()).isEqualTo(Id.minecraft("oak_planks"));
    assertThat(air(-1, Y, Z)).isTrue();
  }

  @Test
  void anArrowIntoStoneDigsNothing() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 3);
    bench.world.set(BANK, FakeBlockState.of("stone"));

    shoot(BANK, BlockFace.NORTH);

    assertThat(bench.world.blockAt(BANK).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(bench.world.blockAt(1, Y, Z).type()).isEqualTo(DIRT);
  }

  @Test
  void theReachGrowsWithTheLevel() {
    BlockPos far = new BlockPos(0, Y, 36);
    bench.world.set(far, FakeBlockState.of("dirt"));
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);
    shoot(far, BlockFace.NORTH);
    assertThat(bench.world.blockAt(far).type()).isEqualTo(DIRT);

    bench.kit.learn("ranged", "excavation", AbilitySlot.FIRST, 2);
    shoot(far, BlockFace.NORTH);
    assertThat(bench.world.blockAt(far).isAir()).isTrue();
  }

  @Test
  void theCooldownShortensWithTheLevel() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);
    DiggingShot shot = bench.handler("ranged", "excavation", AbilitySlot.FIRST, DiggingShot.class);

    assertThat(shot.cooldownMillis(1)).isEqualTo(500L);
    assertThat(shot.cooldownMillis(2)).isEqualTo(350L);
    assertThat(shot.cooldownMillis(3)).isEqualTo(250L);
  }

  @Test
  void aSecondArrowInsideTheCooldownDigsNothing() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);
    shoot(BANK, BlockFace.NORTH);
    for (int x = -1; x <= 1; x++) {
      for (int y = -1; y <= 1; y++) {
        bench.world.set(new BlockPos(x, Y + y, Z), FakeBlockState.of("dirt"));
      }
    }

    archery.hitBlock(archery.loose(), BANK, BlockFace.NORTH);

    assertThat(bench.world.blockAt(BANK).type()).isEqualTo(DIRT);
  }

  @Test
  void aClaimThatRefusesTheBreakProtectsTheGround() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 3);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim, @Nullable Id adaptation) {
        return check != ProtectionCheck.BLOCK_BREAK;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      shoot(BANK, BlockFace.NORTH);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.world.blockAt(BANK).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(1, Y + 1, Z).type()).isEqualTo(DIRT);
  }

  @Test
  void gravekeeperRollsAFindForEveryNaturalBlockDug() throws ReflectiveOperationException {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);
    Gravekeeper gravekeeper = archery.learn("excavation", Gravekeeper.ID, Gravekeeper.class, 1);
    certain(gravekeeper);
    sandBank();

    shoot(BANK, BlockFace.NORTH);

    assertThat(bench.world.items()).isNotEmpty();
  }

  @Test
  void placedBlocksPayNoFinds() throws ReflectiveOperationException {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);
    Gravekeeper gravekeeper = archery.learn("excavation", Gravekeeper.ID, Gravekeeper.class, 1);
    certain(gravekeeper);
    sandBank();
    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    for (int x = -1; x <= 1; x++) {
      for (int y = -1; y <= 1; y++) {
        placements.setPlacement(bench.world.blockAt(x, Y + y, Z), new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));
      }
    }

    shoot(BANK, BlockFace.NORTH);

    assertThat(air(0, Y, Z)).isTrue();
    assertThat(bench.world.items()).isEmpty();
  }

  private void sandBank() {
    for (int x = -1; x <= 1; x++) {
      for (int y = -1; y <= 1; y++) {
        bench.world.set(new BlockPos(x, Y + y, Z), FakeBlockState.of("sand"));
      }
    }
  }

  private static void certain(Gravekeeper gravekeeper) throws ReflectiveOperationException {
    Field chance = gravekeeper.getConfig().getClass().getDeclaredField("treasureChanceBase");
    chance.setAccessible(true);
    chance.set(gravekeeper.getConfig(), 1D);
  }
}
