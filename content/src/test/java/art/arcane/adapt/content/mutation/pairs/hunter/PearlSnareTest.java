package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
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

/** Hunter leading Rift, third ability: Pearl Snare lets your next pearl move a snared mob. */
class PearlSnareTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void theNextPearlMovesTheSnaredMob() {
    hunter.learn(AbilitySlot.THIRD, 1);
    HunterMob zombie = hunter.zombie(0.5D, 4.5D);
    hunter.snared(zombie);

    pearlLandsAt(12.5D);

    assertThat(zombie.location().x()).isEqualTo(12.5D);
  }

  @Test
  void onlyOnePearlMovesIt() {
    hunter.learn(AbilitySlot.THIRD, 3);
    HunterMob zombie = hunter.zombie(0.5D, 4.5D);
    hunter.snared(zombie);
    pearlLandsAt(12.5D);

    pearlLandsAt(20.5D);

    assertThat(zombie.location().x()).isEqualTo(12.5D);
  }

  @Test
  void anUnsnaredMobStaysPut() {
    hunter.learn(AbilitySlot.THIRD, 3);
    HunterMob zombie = hunter.zombie(0.5D, 4.5D);

    pearlLandsAt(12.5D);

    assertThat(zombie.location().x()).isEqualTo(0.5D);
  }

  private void pearlLandsAt(double x) {
    FakeProjectile pearl = hunter.bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"),
        new Loc(hunter.bench.world, x, SignatureBench.Y, 0.5D)));
    pearl.setShooter(hunter.bench.player);
    hunter.bench.adapt.post(new ProjectileHitEvent(pearl, null, null, null));
  }
}
