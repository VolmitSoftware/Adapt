package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDismountEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import static org.assertj.core.api.Assertions.within;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class StriderGateTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillRift.class, "rift");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void theMountStaysIfThereIsNoRoomForBothBodies() {
    nether.learn(AbilitySlot.THIRD, 3, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);
    nether.bench.world.set(20, SignatureBench.Y + 2, 0, "stone");
    jump(nether.riding(strider), 20D, TeleportCause.ENDER_PEARL);
    assertThat(strider.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void theMountStaysIfTheRiderNeverLands() {
    nether.learn(AbilitySlot.THIRD, 3, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);
    FakePlayer rider = nether.riding(strider);
    Loc to = new Loc(nether.bench.world, 20.5D, SignatureBench.Y, 0.5D);
    nether.bench.adapt.post(new PlayerTeleportEvent(rider, rider.location(), to, TeleportCause.ENDER_PEARL));
    nether.bench.advance(3);
    assertThat(strider.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aGateJumpFromAStriderBringsTheStrider() {
    nether.learn(AbilitySlot.THIRD, 1, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);

    jump(nether.riding(strider), 40D, TeleportCause.PLUGIN);

    assertThat(strider.location().x()).isCloseTo(40.5D, within(1.0E-9D));
  }

  @Test
  void aJumpBeyondTheLevelLeavesTheStrider() {
    nether.learn(AbilitySlot.THIRD, 1, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);

    jump(nether.riding(strider), 100D, TeleportCause.PLUGIN);

    assertThat(strider.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aPearlFromAStriderBringsTheStrider() {
    nether.learn(AbilitySlot.THIRD, 3, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);
    nether.bench.adapt.post(new EntityDismountEvent(nether.bench.player, strider, true));

    jump(nether.bench.player, 40D, TeleportCause.ENDER_PEARL);

    assertThat(strider.location().x()).isCloseTo(40.5D, within(1.0E-9D));
  }

  @Test
  void aPearlStillInTheSaddleBringsTheStrider() {
    nether.learn(AbilitySlot.THIRD, 1, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);

    jump(nether.riding(strider), 20D, TeleportCause.ENDER_PEARL);

    assertThat(strider.location().x()).isCloseTo(20.5D, within(1.0E-9D));
  }

  @Test
  void aPearlLongAfterDismountingLeavesTheStrider() {
    StriderGate ability = nether.learn(AbilitySlot.THIRD, 3, StriderGate.class);
    ability.getConfig().rideGraceMillis = 0L;
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);
    nether.bench.adapt.post(new EntityDismountEvent(nether.bench.player, strider, true));

    jump(nether.bench.player, 40D, TeleportCause.ENDER_PEARL);

    assertThat(strider.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aPearlWithNoStriderDoesNothing() {
    nether.learn(AbilitySlot.THIRD, 3, StriderGate.class);
    FakeLiving stranger = nether.mob("strider", 1.5D, 0.5D);

    jump(nether.bench.player, 40D, TeleportCause.ENDER_PEARL);

    assertThat(stranger.location().x()).isCloseTo(1.5D, within(1.0E-9D));
  }

  @Test
  void otherTeleportsLeaveTheStrider() {
    nether.learn(AbilitySlot.THIRD, 3, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);

    jump(nether.riding(strider), 40D, TeleportCause.CHORUS_FRUIT);

    assertThat(strider.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aStriderYouMayNotTouchStays() {
    nether.learn(AbilitySlot.THIRD, 3, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);
    nether.bench.adapt.post(new EntityDismountEvent(nether.bench.player, strider, true));
    Protector claim = new NoTouching();
    AdaptApi.protection().register(claim);
    try {
      jump(nether.bench.player, 40D, TeleportCause.ENDER_PEARL);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(strider.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  private void jump(FakePlayer rider, double x, TeleportCause cause) {
    Loc from = rider.location();
    Loc to = new Loc(nether.bench.world, x + 0.5D, SignatureBench.Y, 0.5D);
    PlayerTeleportEvent jump = nether.bench.adapt.post(new PlayerTeleportEvent(rider, from, to, cause));
    if (!jump.isCancelled()) {
      rider.moveTo(jump.to());
    }
    nether.bench.advance(3);
  }

  /** A claim where the player may not interact with creatures. */
  private static final class NoTouching implements Protector {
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
      return check != ProtectionCheck.INTERACT;
    }
  }
}
