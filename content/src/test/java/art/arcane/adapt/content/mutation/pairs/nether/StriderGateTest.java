package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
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
  void aPearlJumpLeavesTheStrider() {
    nether.learn(AbilitySlot.THIRD, 3, StriderGate.class);
    FakeLiving strider = nether.mob("strider", 0.5D, 0.5D);

    jump(nether.riding(strider), 40D, TeleportCause.ENDER_PEARL);

    assertThat(strider.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  private void jump(FakePlayer rider, double x, TeleportCause cause) {
    Loc from = rider.location();
    Loc to = new Loc(nether.bench.world, x + 0.5D, SignatureBench.Y, 0.5D);
    nether.bench.adapt.post(new PlayerTeleportEvent(rider, from, to, cause));
    nether.bench.advance(3);
  }
}
