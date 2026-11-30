package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Rift, second ability: Pearl Decoy sends your decoy where your pearl lands. */
class PearlDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPearlSendsTheDecoyWhereItLandsAndKeepsYouInPlace() {
    bench.ability("stealth", "rift", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "rift", AbilitySlot.SECOND, PearlDecoy.class)).isNotNull();
    FakeLiving decoy = PairTests.decoy(bench);

    land(10);

    assertThat(decoy.location().x()).isCloseTo(10.5D, within(1.0E-9D));
    assertThat(bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(),
        new Loc(bench.world, 10.5D, SignatureBench.Y, 0.5D), TeleportCause.ENDER_PEARL)).isCancelled()).isTrue();
  }

  @Test
  void aLandingPastTheReachLeavesTheDecoy() {
    bench.ability("stealth", "rift", AbilitySlot.SECOND, 1);
    FakeLiving decoy = PairTests.decoy(bench);

    land(30);

    assertThat(decoy.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  private void land(int x) {
    bench.world.set(x, SignatureBench.Y - 1, 0, "stone");
    FakeProjectile pearl = bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"),
        new Loc(bench.world, x + 0.5D, SignatureBench.Y, 0.5D)));
    pearl.setShooter(bench.player);
    bench.adapt.post(new ProjectileLaunchEvent(pearl));
    bench.adapt.post(new ProjectileHitEvent(pearl, null, bench.world.blockAt(new BlockPos(x, SignatureBench.Y - 1, 0)),
        BlockFace.UP));
  }
}
