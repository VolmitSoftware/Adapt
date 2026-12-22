package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Kinetics, second ability: Recoil Hop kicks you up off a downward air shot. */
class RecoilHopTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillKinetics.class));
    archery = new Archery(bench);
    bench.player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ClientFeatures.class);
    AdaptPorts.uninstall(MotionPort.class);
    bench.close();
  }

  @Test
  void aForwardStrideDrivesTheShotButBackingAwayDoesNot() {
    bench.ability("ranged", "kinetics", AbilitySlot.SECOND, 3);
    bench.player.setOnGround(true);
    bench.player.setMovement(new Vec3(0D, 0D, -0.28D));
    double plain = archery.loose().velocity().z();
    bench.player.setMovement(new Vec3(0D, 0D, 0.28D));
    assertThat(archery.loose().velocity().z()).isGreaterThan(plain * 1.7D);
    assertThat(archery.loose().velocity().z()).isEqualTo(plain);
  }

  @Test
  void whereTheClientPredictsTheHopItsKernelWaitsOutTheAbilityCooldown() {
    Map<Id, Integer> cooldowns = new HashMap<>();
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
        cooldowns.put(kernel, cooldownTicks);
      }
    });
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.MOTION;
      }
    });
    bench.ability("ranged", "kinetics", AbilitySlot.SECOND, 3);

    archery.loose(1F, new Vec3(0D, -1D, 0D));

    assertThat(cooldowns).containsEntry(RangedFidelity.KERNEL_RECOIL_HOP, 120);
  }

  @Test
  void aFullDrawStraightDownInTheAirKicksYouUp() {
    bench.ability("ranged", "kinetics", AbilitySlot.SECOND, 1);

    archery.loose(1F, new Vec3(0D, -1D, 0D));

    assertThat(bench.player.velocity().y()).isCloseTo(RecoilHop.launchSpeed(2D), within(1.0E-9D));
  }

  @Test
  void theTopLevelKicksHigher() {
    bench.ability("ranged", "kinetics", AbilitySlot.SECOND, 3);

    archery.loose(1F, new Vec3(0D, -1D, 0D));

    assertThat(bench.player.velocity().y()).isGreaterThan(RecoilHop.launchSpeed(3D));
  }

  @Test
  void aLevelShotOrOneFromTheGroundKicksNothing() {
    bench.ability("ranged", "kinetics", AbilitySlot.SECOND, 3);
    archery.loose(1F, new Vec3(0D, 0D, 1D));
    assertThat(bench.player.velocity().y()).isZero();

    bench.player.setOnGround(true);
    archery.loose(1F, new Vec3(0D, -1D, 0D));
    assertThat(bench.player.velocity().y()).isZero();
  }
}
