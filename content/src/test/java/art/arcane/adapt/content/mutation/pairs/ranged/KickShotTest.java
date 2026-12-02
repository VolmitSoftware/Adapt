package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Agility, second ability: Kick Shot kicks you off a wall you cling to. */
class KickShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAgility.class));
    archery = new Archery(bench);
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("stone"));
    bench.player.setOnGround(false);
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
    AdaptPorts.uninstall(ClientFeatures.class);
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void aPredictingClientGetsItsAirtimeKicksAsKernelChargesRefilledOnLanding() {
    Charges charges = new Charges();
    AdaptPorts.install(MotionPort.class, charges);
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.MOTION;
      }
    });
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 3);
    assertThat(charges.granted).isTrue();

    bench.player.setOnGround(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));

    assertThat(charges.charges).isEqualTo(2);
  }

  @Test
  void aShotWhileClingingKicksYouAwayFromTheAim() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);

    shoot();

    assertThat(bench.player.velocity().z()).isCloseTo(-0.9D, within(1.0E-9D));
  }

  @Test
  void theFirstLevelKicksOncePerAirtimeAndLandingRefills() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);
    shoot();
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(1);

    shoot();
    assertThat(bench.player.velocity().lengthSquared()).isZero();

    bench.player.setOnGround(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));
    bench.player.setOnGround(false);
    bench.advance(1);
    shoot();
    assertThat(bench.player.velocity().z()).isLessThan(0D);
  }

  @Test
  void awayFromAWallNothingHappens() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("air"));

    shoot();

    assertThat(bench.player.velocity().lengthSquared()).isZero();
  }

  /** A motion port that grants every kernel and keeps the last charge count set on Kick Shot's. */
  private static final class Charges implements MotionPort {
    private boolean granted;
    private int charges = -1;

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      granted |= RangedFidelity.KERNEL_KICK_SHOT.equals(kernel);
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
      if (RangedFidelity.KERNEL_KICK_SHOT.equals(kernel)) {
        this.charges = charges;
      }
    }
  }

  private void shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(ArrowShots.ARROW, bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 3D));
    bench.adapt.post(new EntityShootBowEvent(bench.player, bench.player.inventory().mainHand(), new FakeItem(ArrowShots.ARROW, 1),
        arrow, Hand.MAIN_HAND, 1F, true));
  }
}
