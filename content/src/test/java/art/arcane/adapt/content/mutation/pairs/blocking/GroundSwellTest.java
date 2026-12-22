package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Excavation, first ability: Ground Swell rolls a wave of ground ahead on the swap key. */
class GroundSwellTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "excavation", SkillExcavation.class);
    for (int x = -8; x <= 8; x++) {
      for (int z = -4; z <= 16; z++) {
        shield.bench.world.set(x, Y - 1, z, "grass_block");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void swapWhileBlockingRollsTheWaveHurtsAndLaunchesAndCancelsTheSwap() {
    GroundSwell swell = learn(1);
    FakeLiving zombie = shield.zombie(0.5D, 3.5D);
    double before = zombie.health();

    PlayerSwapHandItemsEvent swap = swap();
    shield.bench.advance(22);

    assertThat(swap.isCancelled()).isTrue();
    assertThat(before - zombie.health()).isCloseTo(4D, within(1.0E-6D));
    assertThat(zombie.velocity().y()).isGreaterThan(0.2D);
    assertThat(zombie.velocity().z()).isGreaterThan(0.2D);
    assertThat(shield.bench.ready(swell)).isFalse();
  }

  @Test
  void swapWithoutBlockingSwapsNormally() {
    GroundSwell swell = learn(1);
    FakeLiving zombie = shield.zombie(0.5D, 3.5D);
    shield.shield();
    shield.bench.player.setBlocking(false);

    PlayerSwapHandItemsEvent swap = post();
    shield.bench.advance(22);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(zombie.health()).isEqualTo(20D);
    assertThat(shield.bench.ready(swell)).isTrue();
  }

  @Test
  void theWaveReachesFartherAndHitsHarderAtTheTopLevel() {
    learn(3);
    FakeLiving far = shield.zombie(0.5D, 10.0D);

    swap();
    shield.bench.advance(22);

    assertThat(20D - far.health()).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void aCreatureBeyondTheConeLengthIsNotHit() {
    learn(1);
    FakeLiving far = shield.zombie(0.5D, 10.0D);
    FakeLiving behind = shield.zombie(0.5D, -2.5D);

    swap();
    shield.bench.advance(22);

    assertThat(far.health()).isEqualTo(20D);
    assertThat(behind.health()).isEqualTo(20D);
  }

  @Test
  void aPlayerTakesHalfDamageButIsLaunchedToo() {
    learn(1);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 3.5D);
    double before = rival.health();

    swap();
    shield.bench.advance(22);

    assertThat(before - rival.health()).isCloseTo(2D, within(1.0E-6D));
    assertThat(rival.velocity().y()).isGreaterThan(0.2D);
  }

  @Test
  void theWaveChangesNoBlock() {
    learn(1);
    shield.zombie(0.5D, 3.5D);

    swap();
    shield.bench.advance(22);

    for (int z = 0; z <= 8; z++) {
      assertThat(shield.bench.world.blockAt(0, Y - 1, z).type()).isEqualTo(Id.minecraft("grass_block"));
      assertThat(shield.bench.world.blockAt(0, Y, z).isAir()).isTrue();
    }
  }

  @Test
  void aShotInTheWavesPathIsStopped() {
    learn(1);
    FakeLiving skeleton = shield.zombie(0.5D, 12.5D);
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(shield.bench.world, 0.5D, Y + 1D, 4.0D));
    arrow.setShooter(skeleton);
    shield.bench.world.add(arrow);

    swap();
    shield.bench.advance(22);

    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void theOwnShotIsLeftAlone() {
    learn(1);
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(shield.bench.world, 0.5D, Y + 1D, 4.0D));
    arrow.setShooter(shield.bench.player);
    shield.bench.world.add(arrow);

    swap();
    shield.bench.advance(22);

    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void aSecondSwapDuringTheCooldownRollsNothing() {
    GroundSwell swell = learn(1);
    swap();
    shield.bench.advance(22);
    FakeLiving late = shield.zombie(0.5D, 3.5D);

    PlayerSwapHandItemsEvent again = swap();
    shield.bench.advance(22);

    assertThat(again.isCancelled()).isTrue();
    assertThat(late.health()).isEqualTo(20D);
    assertThat(shield.bench.ready(swell)).isFalse();
  }

  @Test
  void aCreatureWhereTheOwnerMayNotFightIsSpared() {
    learn(1);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 3.5D);
    Protector peace = new NoPvp();
    AdaptApi.protection().register(peace);
    try {
      swap();
      shield.bench.advance(22);
    } finally {
      AdaptApi.protection().unregister(peace);
    }

    assertThat(rival.health()).isEqualTo(rival.maxHealth());
  }

  private GroundSwell learn(int level) {
    return shield.ability(AbilitySlot.FIRST, level, GroundSwell.class);
  }

  private PlayerSwapHandItemsEvent swap() {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return post();
  }

  private PlayerSwapHandItemsEvent post() {
    return shield.bench.adapt.post(new PlayerSwapHandItemsEvent(shield.bench.player,
        shield.bench.player.inventory().offHand(), shield.bench.player.inventory().mainHand()));
  }

  private static final class NoPvp implements Protector {
    @Override
    public String name() {
      return "NoPvp";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVP;
    }
  }
}
