package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Axes, third ability: Felling Arrow fells a whole natural tree from a distance. */
class FellingArrowTest {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final int X = 0;
  private static final int Z = 8;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAxes.class));
    archery = new Archery(bench);
    for (int y = 0; y < 6; y++) {
      bench.world.set(X, SignatureBench.Y + y, Z, "oak_log");
    }
    for (int x = X - 1; x <= X + 1; x++) {
      for (int z = Z - 1; z <= Z + 1; z++) {
        bench.world.set(x, SignatureBench.Y + 6, z, "oak_leaves");
      }
    }
    bench.player.inventory().setItem(1, FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    bench.close();
  }

  private void shoot(float force, int height) {
    archery.hitBlock(archery.loose(force, new Vec3(0D, 0D, 1D)), new BlockPos(X, SignatureBench.Y + height, Z), BlockFace.NORTH);
    bench.advance(20);
  }

  private boolean standing() {
    return bench.world.blockAt(X, SignatureBench.Y + 5, Z).type().equals(OAK_LOG);
  }

  @Test
  void aFullDrawIntoTheTrunkFellsTheWholeTreeAndSendsTheLogsToYou() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 1);
    bench.upgrade("axes", Timberfall.class, 1);

    shoot(1F, 2);

    assertThat(standing()).isFalse();
    assertThat(bench.world.blockAt(X, SignatureBench.Y, Z).type()).isNotEqualTo(OAK_LOG);
    assertThat(bench.count(OAK_LOG)).isEqualTo(6);
    assertThat(bench.player.inventory().contains(OAK_LOG, 6)).isTrue();
  }

  @Test
  void theTreeFellsAtLevelOneSizeWithoutTimberfall() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 2);

    shoot(1F, 2);

    assertThat(standing()).isFalse();
  }

  @Test
  void aWeakDrawDoesNotFell() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 3);

    shoot(0.6F, 2);

    assertThat(standing()).isTrue();
  }

  @Test
  void aPlacedLogDoesNotFell() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 3);
    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    placements.setPlacement(bench.world.blockAt(X, SignatureBench.Y, Z), new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));

    shoot(1F, 2);

    assertThat(standing()).isTrue();
    assertThat(bench.count(OAK_LOG)).isZero();
  }

  @Test
  void noAxeOnTheHotbarMeansNoCut() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 3);
    bench.player.inventory().clear(1);

    shoot(1F, 2);

    assertThat(standing()).isTrue();
  }

  @Test
  void theBestHotbarAxePaysTheWearForEveryLog() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 3);

    shoot(1F, 2);

    assertThat(bench.player.inventory().item(1).damage()).isEqualTo(6);
  }

  @Test
  void aTreeBeyondRangeIsNotFelled() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 3);
    for (int y = 0; y < 3; y++) {
      bench.world.set(X + 60, SignatureBench.Y + y, Z, "oak_log");
    }

    archery.hitBlock(archery.loose(), new BlockPos(X + 60, SignatureBench.Y + 1, Z), BlockFace.NORTH);
    bench.advance(20);

    assertThat(bench.world.blockAt(X + 60, SignatureBench.Y + 2, Z).type()).isEqualTo(OAK_LOG);
  }

  @Test
  void theCooldownRunsFourThreeAndTwoSeconds() {
    FellingArrow felling = bench.handler("ranged", "axes", AbilitySlot.THIRD, FellingArrow.class);

    assertThat(felling.cooldownMillis(1)).isEqualTo(4_000L);
    assertThat(felling.cooldownMillis(2)).isEqualTo(3_000L);
    assertThat(felling.cooldownMillis(3)).isEqualTo(2_000L);
  }

  @Test
  void aSecondShotInsideTheCooldownLeavesTheSecondTreeStanding() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 1);
    for (int y = 0; y < 3; y++) {
      bench.world.set(X + 20, SignatureBench.Y + y, Z, "oak_log");
    }
    shoot(1F, 2);

    archery.hitBlock(archery.loose(), new BlockPos(X + 20, SignatureBench.Y + 1, Z), BlockFace.NORTH);
    bench.advance(20);

    assertThat(bench.world.blockAt(X + 20, SignatureBench.Y + 2, Z).type()).isEqualTo(OAK_LOG);
  }
}
