package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Agility, second ability: Hatchet Tether pulls you to an axe thrown sneaking into a block. */
class HatchetTetherTest {
  @TempDir
  Path data;

  private AxesAgilityRig rig;

  @BeforeEach
  void start() {
    rig = new AxesAgilityRig(data);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aSneakThrowIntoABlockPullsYouToItWithTheAxeBackInHand() {
    tether(1);

    stick(throwAxe(true), 8);

    assertThat(rig.player.velocity().z()).isPositive();
    assertThat(rig.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_axe"));
  }

  @Test
  void aPlainThrowIntoABlockDoesNotPull() {
    tether(1);

    stick(throwAxe(false), 8);

    assertThat(rig.player.velocity().z()).isZero();
  }

  @Test
  void theEveryThrowPreferencePullsOnAPlainThrow() {
    MutationAdaptation ability = tether(1);
    everyThrow(ability);

    stick(throwAxe(false), 8);

    assertThat(rig.player.velocity().z()).isPositive();
  }

  @Test
  void aFarAnchorNeedsAHigherLevel() {
    everyThrow(tether(1));
    rig.axes.land(rig.axes.stamped(12D), rig.axes.bench.world.blockAt(0, 62, 13));
    assertThat(rig.player.velocity().z()).isZero();

    rig.axes.bench.kit.learn("axes", "agility", AbilitySlot.SECOND, 2);
    rig.axes.land(rig.axes.stamped(12D), rig.axes.bench.world.blockAt(0, 62, 13));
    assertThat(rig.player.velocity().z()).isPositive();
  }

  @Test
  void anAirPullSpendsOneSkyrunnerCharge() {
    tether(1);
    Skyrunner sky = rig.skyrunner(2);

    stick(throwAxe(true), 8);

    assertThat(rig.player.velocity().z()).isPositive();
    assertThat(sky.charges.get(rig.player.uuid())).isEqualTo(1);
  }

  @Test
  void anAirPullWithNoSkyrunnerChargeLeftIsRefused() throws ReflectiveOperationException {
    MutationAdaptation ability = tether(1);
    rig.skyrunner(0);

    stick(throwAxe(true), 8);

    assertThat(rig.player.velocity().z()).isZero();
    assertThat(rig.cooldownLeft(ability.getId())).isZero();
  }

  @Test
  void withoutAMidAirChargeOneAirPullIsAllowedPerAirtime() throws ReflectiveOperationException {
    MutationAdaptation ability = tether(1);
    everyThrow(ability);
    rig.player.setOnGround(false);

    rig.axes.land(rig.axes.stamped(8D), rig.axes.bench.world.blockAt(0, 62, 9));
    assertThat(rig.player.velocity().z()).isPositive();

    rig.player.setVelocity(Vec3.ZERO);
    rig.clearCooldowns();
    rig.axes.land(rig.axes.stamped(8D), rig.axes.bench.world.blockAt(0, 62, 9));
    assertThat(rig.player.velocity().z()).isZero();

    rig.player.setOnGround(true);
    rig.move(0.1D);
    rig.player.setOnGround(false);
    rig.axes.land(rig.axes.stamped(8D), rig.axes.bench.world.blockAt(0, 62, 9));
    assertThat(rig.player.velocity().z()).isPositive();
  }

  @Test
  void aSneakingClickInTheAirThrowsInsteadOfDashing() {
    tether(1);
    Skyrunner sky = rig.skyrunner(1);
    rig.player.setSneaking(true);

    rig.click();

    assertThat(rig.thrownAxe()).isNotNull();
    assertThat(sky.charges.get(rig.player.uuid())).isEqualTo(1);
  }

  @Test
  void aModdedTetherWaitsOutTheCooldown() throws Exception {
    Grants grants = new Grants();
    AdaptPorts.install(MotionPort.class, grants);
    try {
      everyThrow(tether(1));
      BiConsumer<PlayerRef, ThrownHit> hit = moddedHit();

      hit.accept(rig.player, stuck(9));
      hit.accept(rig.player, stuck(8));

      assertThat(grants.tethers).isEqualTo(1);
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
  }

  @Test
  void withoutTheAbilityNothingPulls() {
    rig.axes.bench.kit.mutate("axes", "agility");
    rig.axes.bench.upgrade("axes", Worldsplitter.class, 1);

    stick(throwAxe(true), 8);

    assertThat(rig.player.velocity().z()).isZero();
  }

  private MutationAdaptation tether(int level) {
    MutationAdaptation ability = rig.axes.bench.ability("axes", "agility", AbilitySlot.SECOND, level);
    rig.axes.bench.upgrade("axes", Worldsplitter.class, 1);
    return ability;
  }

  private void everyThrow(MutationAdaptation ability) {
    rig.axes.bench.profile.getData().getPreferences().set(ability.getId().toString(), "tether", "EVERY_THROW");
  }

  /** A left click that throws the held axe, sneaking or not; the axe in flight. */
  private ProjectileRef throwAxe(boolean sneaking) {
    rig.player.setSneaking(sneaking);
    rig.click();
    ProjectileRef ball = rig.thrownAxe();
    assertThat(ball).isNotNull();
    return ball;
  }

  /** Moves {@code ball} {@code ahead} blocks in front of the player and sticks it in the block beyond. */
  private void stick(ProjectileRef ball, int ahead) {
    ball.teleport(rig.player.location().add(0D, 1D, ahead), null);
    rig.axes.land(ball, rig.axes.bench.world.blockAt(0, 62, ahead + 1));
  }

  @SuppressWarnings("unchecked")
  private static BiConsumer<PlayerRef, ThrownHit> moddedHit() throws ReflectiveOperationException {
    Field field = AxeThrow.class.getDeclaredField("MODDED_HITS");
    field.setAccessible(true);
    return ((Map<Id, BiConsumer<PlayerRef, ThrownHit>>) field.get(null)).get(Id.adapt("axes/pair/hatchet_tether"));
  }

  private ThrownHit stuck(int z) {
    FakeEntity axe = rig.axes.bench.world.add(new FakeEntity(Id.adapt("thrown_item"), rig.player.location().add(0D, 1D, z)));
    Thrown flying = new Thrown() {
      @Override
      public EntityRef entity() {
        return axe;
      }

      @Override
      public boolean active() {
        return true;
      }

      @Override
      public void recall() {
      }

      @Override
      public void remove() {
        axe.remove();
      }
    };
    BlockRef block = rig.axes.bench.world.blockAt(0, 62, z);
    return new ThrownHit(flying, null, block, block.location(), new Vec3(0D, 0D, 1D));
  }

  /** A motion port that counts the armed Hatchet Tether pulls. */
  private static final class Grants implements MotionPort {
    private int tethers;

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      if (AxesDeclarations.KERNEL_HATCHET_TETHER.equals(kernel) && tuning.scalars().getOrDefault("active", 0D) > 0D) {
        tethers++;
      }
    }
  }
}
