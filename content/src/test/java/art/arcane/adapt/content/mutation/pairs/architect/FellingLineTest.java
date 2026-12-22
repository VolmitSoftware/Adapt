package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Axes, first ability: Felling Line lays a felled tree along the facing as a log beam that crushes. */
class FellingLineTest {
  private static final int Y = SignatureBench.Y;
  private static final Id LOG = Id.minecraft("oak_log");
  private static final int STUMP_Z = 2;

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "axes", SkillAxes.class);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    rig.bench.player.teleport(new Loc(rig.bench.world, 0.5D, Y, 0.5D, 0F, 0F), null);
    rig.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int x = -2; x <= 2; x++) {
      for (int z = -2; z <= 40; z++) {
        rig.block(x, Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    rig.close();
  }

  private FellingLine learn(int level, int timberfall) {
    FellingLine line = rig.learn(AbilitySlot.FIRST, level, FellingLine.class);
    rig.bench.upgrade("axes", Timberfall.class, timberfall);
    return line;
  }

  private void tree(int height) {
    for (int y = Y; y < Y + height; y++) {
      rig.bench.world.set(new BlockPos(0, y, STUMP_Z), new FakeBlockState(LOG, Map.of("axis", "y")));
    }
  }

  /** Chops the stump standing, the stance Timberfall leaves free by default, and lets the trunk land. */
  private BlockBreakEvent fell() {
    BlockBreakEvent e = rig.bench.breakBlock(rig.bench.world.blockAt(0, Y, STUMP_Z));
    rig.bench.advance(1 + 10 + 1);
    return e;
  }

  private int beam() {
    int logs = 0;
    for (int z = STUMP_Z + 1; z <= 40; z++) {
      for (int y = Y - 1; y <= Y + 1; y++) {
        BlockRef cell = rig.bench.world.blockAt(0, y, z);
        logs += cell.type().equals(LOG) ? 1 : 0;
      }
    }
    return logs;
  }

  private int inventoryLogs() {
    return rig.bench.count(LOG);
  }

  @Test
  void aStandingFellingLaysTheTrunkAlongTheFacing() {
    learn(1, 1);
    tree(6);

    BlockBreakEvent e = fell();

    assertThat(e.isCancelled()).isTrue();
    assertThat(rig.bench.world.blockAt(0, Y + 3, STUMP_Z).isAir()).isTrue();
    for (int z = STUMP_Z + 1; z <= STUMP_Z + 6; z++) {
      BlockRef cell = rig.bench.world.blockAt(0, Y, z);
      assertThat(cell.type()).isEqualTo(LOG);
      assertThat(cell.state().property("axis")).isEqualTo("z");
    }
    assertThat(rig.bench.world.blockAt(0, Y, STUMP_Z + 7).isAir()).isTrue();
    assertThat(inventoryLogs()).isZero();
  }

  @Test
  void beamLogsPlusInventoryLogsEqualTheFelledLogs() {
    learn(1, 3);
    tree(16);

    fell();

    assertThat(beam()).isEqualTo(12);
    assertThat(inventoryLogs()).isEqualTo(4);
  }

  @Test
  void theBeamGrowsWithTheLevel() {
    learn(2, 3);
    tree(16);

    fell();

    assertThat(beam()).isEqualTo(16);
    assertThat(inventoryLogs()).isZero();
  }

  @Test
  void theBeamStopsAtAClaimEdgeAndTheRestGoToTheInventory() {
    learn(1, 1);
    tree(6);
    Protector claim = new Protector() {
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
        return check != ProtectionCheck.BLOCK_PLACE || location.blockZ() < STUMP_Z + 4;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      fell();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(beam()).isEqualTo(3);
    assertThat(rig.bench.world.blockAt(0, Y, STUMP_Z + 4).isAir()).isTrue();
    assertThat(inventoryLogs()).isEqualTo(3);
  }

  @Test
  void aBeamOverAGapRestsOnItsEnds() {
    learn(1, 1);
    tree(8);
    for (int z = STUMP_Z + 2; z <= STUMP_Z + 5; z++) {
      rig.block(0, Y - 1, z, "air");
    }

    fell();

    for (int z = STUMP_Z + 1; z <= STUMP_Z + 8; z++) {
      assertThat(rig.bench.world.blockAt(0, Y, z).type()).isEqualTo(LOG);
    }
    assertThat(rig.bench.world.blockAt(0, Y - 1, STUMP_Z + 3).isAir()).isTrue();
  }

  @Test
  void aBeamThatWouldHangPastTheGapIsCutBackToItsLastRest() {
    learn(1, 1);
    tree(8);
    for (int z = STUMP_Z + 4; z <= 40; z++) {
      rig.block(0, Y - 1, z, "air");
    }

    fell();

    assertThat(beam()).isEqualTo(3);
    assertThat(rig.bench.world.blockAt(0, Y, STUMP_Z + 4).isAir()).isTrue();
    assertThat(inventoryLogs()).isEqualTo(5);
  }

  @Test
  void creaturesInTheFallLineTakeDamagePerLogUpToTheCap() {
    learn(1, 1);
    tree(6);
    FakeLiving near = MutationKit.zombie(rig.bench.world, 0.5D, Y, STUMP_Z + 1.5D);
    FakeLiving far = MutationKit.zombie(rig.bench.world, 0.5D, Y, STUMP_Z + 5.5D);

    fell();

    assertThat(near.damageTaken()).isEqualTo(12D);
    assertThat(far.damageTaken()).isEqualTo(4D);
    assertThat(near.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(rig.bench.world.blockAt(0, Y, STUMP_Z + 1).isAir()).isTrue();
    assertThat(inventoryLogs()).isEqualTo(2);
  }

  @Test
  void theCrushIsCappedPerCreature() {
    learn(1, 3);
    tree(12);
    FakeLiving near = MutationKit.zombie(rig.bench.world, 0.5D, Y, STUMP_Z + 1.5D);

    fell();

    assertThat(near.damageTaken()).isEqualTo(16D);
  }

  @Test
  void aPlacedLogTowerIsNotFelled() {
    learn(1, 1);
    tree(6);
    for (int y = Y; y < Y + 6; y++) {
      XpProvenance.recordPlacement(rig.bench.world.blockAt(0, y, STUMP_Z), rig.bench.player);
    }

    BlockBreakEvent e = fell();

    assertThat(e.isCancelled()).isFalse();
    assertThat(beam()).isZero();
    assertThat(rig.bench.world.blockAt(0, Y + 3, STUMP_Z).type()).isEqualTo(LOG);
  }

  @Test
  void beamLogsArePlacementsThatPayNoAxesXp() {
    learn(1, 1);
    tree(6);

    fell();

    BlockRef cell = rig.bench.world.blockAt(0, Y, STUMP_Z + 2);
    assertThat(cell.type()).isEqualTo(LOG);
    assertThat(XpProvenance.isPlayerPlaced(cell)).isTrue();
    assertThat(XpProvenance.breakXpMultiplier(rig.bench.registry.getSkill("axes"), cell)).isZero();
  }

  @Test
  void theCooldownAppliesOnlyToToppledFellings() {
    FellingLine line = learn(1, 1);
    tree(6);
    rig.bench.player.setSneaking(true);

    rig.bench.breakBlock(rig.bench.world.blockAt(0, Y, STUMP_Z));
    rig.bench.advance(12);

    assertThat(rig.bench.ready(line)).isTrue();
    assertThat(beam()).isZero();

    rig.bench.player.setSneaking(false);
    tree(6);
    fell();

    assertThat(rig.bench.ready(line)).isFalse();
    assertThat(beam()).isEqualTo(6);
  }
}
