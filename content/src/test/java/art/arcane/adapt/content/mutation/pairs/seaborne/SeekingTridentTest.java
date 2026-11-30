package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Ranged, first ability: Seeking Trident pierces and ricochets thrown hits. */
class SeekingTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillRanged.class, "ranged");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aThrownHitPiercesToTheMobBehind() {
    sea.ability(AbilitySlot.FIRST, 1, SeekingTrident.class);
    FakeLiving behind = sea.zombie(5D);
    FakeLiving front = sea.zombie(3D);
    FakeProjectile trident = sea.throwTrident();
    trident.teleport(new Loc(sea.bench.world, 3D, SignatureBench.Y + 1D, 0.5D), TeleportCause.PLUGIN);

    sea.tridentHit(trident, front, 10D);
    sea.bench.advance(1);

    assertThat(behind.health()).isLessThan(20D);
  }

  @Test
  void theFirstLevelDoesNotRicochetBackward() {
    sea.ability(AbilitySlot.FIRST, 1, SeekingTrident.class);
    FakeLiving side = sea.zombie(1.5D);
    FakeLiving front = sea.zombie(3D);
    FakeProjectile trident = sea.throwTrident();
    trident.teleport(new Loc(sea.bench.world, 3D, SignatureBench.Y + 1D, 0.5D), TeleportCause.PLUGIN);

    sea.tridentHit(trident, front, 10D);
    sea.bench.advance(1);

    assertThat(side.health()).isEqualTo(20D);
  }

  @Test
  void theSecondLevelRicochetsToAnotherMob() {
    sea.ability(AbilitySlot.FIRST, 2, SeekingTrident.class);
    FakeLiving side = sea.zombie(1.5D);
    FakeLiving front = sea.zombie(3D);
    FakeProjectile trident = sea.throwTrident();
    trident.teleport(new Loc(sea.bench.world, 3D, SignatureBench.Y + 1D, 0.5D), TeleportCause.PLUGIN);

    sea.tridentHit(trident, front, 10D);
    sea.bench.advance(1);

    assertThat(side.health()).isLessThan(20D);
  }
}
