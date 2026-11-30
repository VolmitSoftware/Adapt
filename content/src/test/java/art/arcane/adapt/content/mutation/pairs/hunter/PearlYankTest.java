package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Rift, first ability: Pearl Yank pulls trailed prey to a landing pearl. */
class PearlYankTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "rift", SkillRift.class);
    hunter.mutateOnly();
    trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aLandingPearlPullsTheTrailedMob() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    HunterMob prey = trailed(6.5D);

    pearlLandsAt(10.5D);

    assertThat(prey.location().x()).isEqualTo(10.5D);
  }

  @Test
  void theTopLevelReachesPreyThirtyBlocksOut() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob prey = trailed(28.5D);

    pearlLandsAt(10.5D);

    assertThat(prey.location().x()).isEqualTo(10.5D);
  }

  @Test
  void preyPastTheFirstLevelReachStaysPut() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    HunterMob prey = trailed(28.5D);

    pearlLandsAt(10.5D);

    assertThat(prey.location().z()).isEqualTo(28.5D);
  }

  private HunterMob trailed(double z) {
    HunterMob prey = hunter.zombie(0.5D, z);
    trail.wounds.mark(hunter.bench.player, prey, 2_000L, 48D, 64);
    return prey;
  }

  private void pearlLandsAt(double x) {
    FakeProjectile pearl = hunter.bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"),
        new Loc(hunter.bench.world, x, SignatureBench.Y, 0.5D)));
    pearl.setShooter(hunter.bench.player);
    hunter.bench.adapt.post(new ProjectileHitEvent(pearl, null, null, null));
  }
}
