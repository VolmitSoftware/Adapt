package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Architect, second ability: Panic Room closes a glass shell around a resistance save. */
class PanicRoomTest {
  private static final int Y = SignatureBench.Y;
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final int CLOSED = 8;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillArchitect.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveClosesAThreeByFourByThreeShellWithARoofAndLeavesTheBodyCellsOpen() {
    learn(1);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "panic_room");

    saveAndClose();

    assertThat(glass()).isEqualTo(34);
    assertThat(at(0, Y, 0).isAir()).isTrue();
    assertThat(at(0, Y + 1, 0).isAir()).isTrue();
    assertThat(at(0, Y + 2, 0).type()).isEqualTo(GLASS);
    assertThat(at(0, Y - 1, 0).type()).isEqualTo(GLASS);
    assertThat(at(1, Y + 1, -1).type()).isEqualTo(GLASS);
    assertThat(cues).hasSize(1);
  }

  @Test
  void theShellVanishesWhenItsTimeRunsOutAndCracks() {
    learn(1);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "panic_room");

    saveAndClose();
    bench.advance(60);

    assertThat(glass()).isZero();
    assertThat(cues).hasSize(2);
  }

  @Test
  void theTopLevelShellStandsLongerAndHeals() {
    learn(3);

    DiscoveryBench.nearlyFatal(bench);
    bench.advance(1);
    double after = bench.player.health();
    bench.advance(CLOSED);
    assertThat(bench.player.health()).isEqualTo(Math.min(bench.player.maxHealth(), after + 4D));
    bench.advance(70);

    assertThat(glass()).isEqualTo(34);
    bench.advance(30);
    assertThat(glass()).isZero();
  }

  @Test
  void aZombieBesideYouIsShovedOutwardBeforeTheWallCloses() {
    learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 1.5D, 0.5D);

    DiscoveryBench.nearlyFatal(bench);
    bench.advance(1);

    assertThat(zombie.velocity().x()).isGreaterThan(0.5D);
    zombie.teleport(new Loc(bench.world, 3.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    bench.advance(CLOSED);
    assertThat(at(1, Y, 0).type()).isEqualTo(GLASS);
  }

  @Test
  void aZombieThatStaysInItsCellKeepsItOpenRatherThanBeingWalledIn() {
    learn(1);
    DiscoveryMob.zombie(bench, 1.5D, 0.5D);

    saveAndClose();

    assertThat(at(1, Y, 0).isAir()).isTrue();
    assertThat(at(1, Y + 1, 0).isAir()).isTrue();
    assertThat(at(-1, Y, 0).type()).isEqualTo(GLASS);
  }

  @Test
  void aPlayerBesideYouKeepsTheirGapAndIsNeverMoved() {
    learn(1);
    PlayerRef friend = bench.platform.player("Friend", 1.5D, Y, 0.5D);

    saveAndClose();

    assertThat(at(1, Y, 0).isAir()).isTrue();
    assertThat(friend.location().x()).isEqualTo(1.5D);
    assertThat(friend.velocity().lengthSquared()).isZero();
  }

  @Test
  void aCellTheClaimRefusesStaysOpen() {
    learn(1);
    BlockRef claimed = at(-1, Y, -1);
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
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != claimed.x() || location.blockY() != claimed.y()
            || location.blockZ() != claimed.z();
      }
    };
    AdaptApi.protection().register(claim);
    try {
      saveAndClose();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(claimed.isAir()).isTrue();
    assertThat(glass()).isEqualTo(33);
  }

  @Test
  void loggingOutTakesTheShellDown() {
    learn(1);

    saveAndClose();
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(1);

    assertThat(glass()).isZero();
  }

  @Test
  void theCooldownRefusesASecondShell() {
    PanicRoom room = learn(1);

    saveAndClose();
    bench.advance(60);
    bench.player.setLevel(30);
    bench.player.setHealth(20D);
    DiscoveryXpResist resist = (DiscoveryXpResist) bench.registry.getAdaptation(DiscoveryXpResist.ID);
    resist.clearCooldown(bench.player.uuid());
    saveAndClose();

    assertThat(bench.ready(room)).isFalse();
    assertThat(glass()).isZero();
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNoShell() {
    bench.kit.mutate("discovery", "architect");

    saveAndClose();

    assertThat(glass()).isZero();
  }

  private PanicRoom learn(int level) {
    bench.ability("discovery", "architect", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "architect", AbilitySlot.SECOND, PanicRoom.class);
  }

  private void saveAndClose() {
    DiscoveryBench.nearlyFatal(bench);
    bench.advance(1 + CLOSED);
  }

  private BlockRef at(int x, int y, int z) {
    return bench.world.blockAt(x, y, z);
  }

  private int glass() {
    int count = 0;
    for (int x = -2; x <= 2; x++) {
      for (int y = Y - 2; y <= Y + 3; y++) {
        for (int z = -2; z <= 2; z++) {
          count += at(x, y, z).type().equals(GLASS) ? 1 : 0;
        }
      }
    }
    return count;
  }
}
