package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Axes, second ability: Timber Tide fells a natural tree a trident strikes and sends the logs to you. */
class TimberTideTest {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final int X = 0;
  private static final int Z = 8;
  private static final int CUBE = 6;
  private static final int GROVE_X = 20;

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAxes.class, "axes");
    for (int y = 0; y < 6; y++) {
      sea.bench.world.set(X, SignatureBench.Y + y, Z, "oak_log");
    }
    sea.bench.player.inventory().setItem(1, FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    sea.close();
  }

  @Test
  void aTridentIntoTheTrunkFellsTheTreeAndTheLogsComeToYou() {
    sea.ability(AbilitySlot.SECOND, 1, TimberTide.class);

    strike(X, 2, Z);

    assertThat(standing()).isZero();
    assertThat(sea.bench.count(OAK_LOG)).isEqualTo(6);
    assertThat(sea.bench.player.inventory().contains(OAK_LOG, 6)).isTrue();
  }

  @Test
  void placedLogsAreNeverFelled() {
    sea.ability(AbilitySlot.SECOND, 3, TimberTide.class);
    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    placements.setPlacement(sea.bench.world.blockAt(X, SignatureBench.Y + 2, Z),
        new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));

    strike(X, 2, Z);

    assertThat(standing()).isEqualTo(6);
    assertThat(sea.bench.count(OAK_LOG)).isZero();
  }

  @Test
  void aPlacedLogInsideANaturalTreeStaysStanding() {
    sea.ability(AbilitySlot.SECOND, 3, TimberTide.class);
    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    placements.setPlacement(sea.bench.world.blockAt(X, SignatureBench.Y + 4, Z),
        new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));

    strike(X, 1, Z);

    assertThat(standing()).isEqualTo(1);
    assertThat(sea.bench.count(OAK_LOG)).isEqualTo(5);
  }

  @Test
  void noAxeOnTheHotbarMeansNoFelling() {
    sea.ability(AbilitySlot.SECOND, 3, TimberTide.class);
    sea.bench.player.inventory().clear(1);

    strike(X, 2, Z);

    assertThat(standing()).isEqualTo(6);
  }

  @Test
  void theBestHotbarAxeLosesOneDurabilityPerLog() {
    sea.ability(AbilitySlot.SECOND, 1, TimberTide.class);
    sea.bench.player.inventory().setItem(2, FakeItem.tool("iron_axe", 250));
    sea.bench.player.inventory().item(2).setDamage(100);

    strike(X, 2, Z);

    assertThat(sea.bench.player.inventory().item(1).damage()).isEqualTo(6);
    assertThat(sea.bench.player.inventory().item(2).damage()).isEqualTo(100);
  }

  @Test
  void theLogCapIsFortyEightAtTheFirstLevel() {
    sea.ability(AbilitySlot.SECOND, 1, TimberTide.class);
    grove();

    strike(GROVE_X + 3, 3, GROVE_X + 3);

    assertThat(grove(Id.minecraft("air"))).isEqualTo(48);
    assertThat(sea.bench.count(OAK_LOG)).isEqualTo(48);
  }

  @Test
  void theLogCapGrowsToOneHundredSixtyAtTheTopLevel() {
    sea.ability(AbilitySlot.SECOND, 3, TimberTide.class);
    grove();

    strike(GROVE_X + 3, 3, GROVE_X + 3);

    assertThat(grove(Id.minecraft("air"))).isEqualTo(160);
    assertThat(sea.bench.player.inventory().item(1).damage()).isEqualTo(160);
  }

  @Test
  void aClaimedTreeIsRefused() {
    sea.ability(AbilitySlot.SECOND, 3, TimberTide.class);
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      strike(X, 2, Z);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(standing()).isEqualTo(6);
  }

  @Test
  void aSecondThrowInsideTheCooldownFellsNothing() {
    sea.ability(AbilitySlot.SECOND, 1, TimberTide.class);
    for (int y = 0; y < 3; y++) {
      sea.bench.world.set(X + 30, SignatureBench.Y + y, Z, "oak_log");
    }
    strike(X, 2, Z);

    strike(X + 30, 1, Z);

    assertThat(sea.bench.world.blockAt(X + 30, SignatureBench.Y + 2, Z).type()).isEqualTo(OAK_LOG);
  }

  @Test
  void theCooldownRunsFourThreeAndTwoSeconds() {
    TimberTide tide = sea.bench.handler("seaborne", "axes", AbilitySlot.SECOND, TimberTide.class);

    assertThat(tide.cooldownMillis(1)).isEqualTo(4_000L);
    assertThat(tide.cooldownMillis(2)).isEqualTo(3_000L);
    assertThat(tide.cooldownMillis(3)).isEqualTo(2_000L);
  }

  @Test
  void aTridentIntoStoneOrWithoutTheAbilityFellsNothing() {
    sea.mutateOnly();

    strike(X, 2, Z);

    assertThat(standing()).isEqualTo(6);
  }

  private void strike(int x, int height, int z) {
    FakeProjectile trident = sea.throwTrident();
    sea.bench.adapt.post(new ProjectileHitEvent(trident, null, sea.bench.world.blockAt(x, SignatureBench.Y + height, z),
        BlockFace.NORTH));
    sea.bench.advance(12);
  }

  private int standing() {
    int logs = 0;
    for (int y = 0; y < 6; y++) {
      if (sea.bench.world.blockAt(X, SignatureBench.Y + y, Z).type().equals(OAK_LOG)) {
        logs++;
      }
    }
    return logs;
  }

  private void grove() {
    for (int x = 0; x < CUBE; x++) {
      for (int y = 0; y < CUBE; y++) {
        for (int z = 0; z < CUBE; z++) {
          sea.bench.world.set(GROVE_X + x, SignatureBench.Y + y, GROVE_X + z, "oak_log");
        }
      }
    }
  }

  private int grove(Id type) {
    int found = 0;
    for (int x = 0; x < CUBE; x++) {
      for (int y = 0; y < CUBE; y++) {
        for (int z = 0; z < CUBE; z++) {
          if (sea.bench.world.blockAt(GROVE_X + x, SignatureBench.Y + y, GROVE_X + z).type().equals(type)) {
            found++;
          }
        }
      }
    }
    return found;
  }

  private static final class Claim implements Protector {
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
      return check != ProtectionCheck.BLOCK_BREAK;
    }
  }
}
