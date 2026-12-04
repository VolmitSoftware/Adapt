package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeEntity;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Agility, second ability: Hatchet Tether pulls you to an axe stuck in a block. */
class HatchetTetherTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void anAxeInABlockPullsYouToItWithTheAxeBackInHand() {
    axes.bench.ability("axes", "agility", AbilitySlot.SECOND, 1);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(axes.bench.player.velocity().z()).isPositive();
    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_axe"));
  }

  @Test
  void aFarAnchorNeedsAHigherLevel() {
    axes.bench.ability("axes", "agility", AbilitySlot.SECOND, 1);
    axes.land(axes.stamped(12D), axes.bench.world.blockAt(0, 62, 13));
    assertThat(axes.bench.player.velocity().z()).isZero();

    axes.bench.kit.learn("axes", "agility", AbilitySlot.SECOND, 2);
    axes.land(axes.stamped(12D), axes.bench.world.blockAt(0, 62, 13));
    assertThat(axes.bench.player.velocity().z()).isPositive();
  }

  @Test
  void aModdedTetherWaitsOutTheCooldown() throws Exception {
    Grants grants = new Grants();
    AdaptPorts.install(MotionPort.class, grants);
    try {
      axes.bench.ability("axes", "agility", AbilitySlot.SECOND, 1);
      axes.bench.upgrade("axes", Worldsplitter.class, 1);
      BiConsumer<PlayerRef, ThrownHit> hit = moddedHit();

      hit.accept(axes.bench.player, stuck(9));
      hit.accept(axes.bench.player, stuck(8));

      assertThat(grants.tethers).isEqualTo(1);
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
  }

  @SuppressWarnings("unchecked")
  private static BiConsumer<PlayerRef, ThrownHit> moddedHit() throws ReflectiveOperationException {
    Field field = AxeThrow.class.getDeclaredField("MODDED_HITS");
    field.setAccessible(true);
    return ((Map<Id, BiConsumer<PlayerRef, ThrownHit>>) field.get(null)).get(Id.adapt("axes/pair/hatchet_tether"));
  }

  private ThrownHit stuck(int z) {
    FakeEntity axe = axes.bench.world.add(new FakeEntity(Id.adapt("thrown_item"), axes.bench.player.location().add(0D, 1D, z)));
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
    BlockRef block = axes.bench.world.blockAt(0, 62, z);
    return new ThrownHit(flying, null, block, block.location(), new Vec3(0D, 0D, 1D));
  }

  /** A motion port that runs kernels and counts the armed Hatchet Tether pulls. */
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

  @Test
  void withoutTheAbilityNothingPulls() {
    axes.bench.kit.mutate("axes", "agility");

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(axes.bench.player.velocity().z()).isZero();
  }
}
