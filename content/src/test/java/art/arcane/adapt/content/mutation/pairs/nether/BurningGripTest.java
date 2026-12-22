package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class BurningGripTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillUnarmed.class, "unarmed");
    nether.bench.world.environment(Environment.NORMAL, 0L);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void anUnburnedFighterCanSearAHeldMobInTheNether() {
    nether.learn(AbilitySlot.SECOND, 3, BurningGrip.class);
    nether.bench.world.environment(Environment.NETHER, 1L);
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    FakeLiving target = nether.zombie(1.5D, 1.5D);
    nether.bench.player.setSneaking(true);
    nether.bench.kit.hit(nether.bench.player, target, 1D, false);
    nether.bench.advance(21);
    assertThat(target.fireTicks()).isPositive();
    assertThat(nether.bench.player.fireTicks()).isNotPositive();
  }

  @Test
  void aGrappledCreatureBurnsWhileHeld() {
    nether.learn(AbilitySlot.SECOND, 1, BurningGrip.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    grab(zombie);

    nether.bench.advance(21);

    assertThat(zombie.fireTicks()).isPositive();
    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(1D);
  }

  @Test
  void lettingGoStopsTheBurn() {
    nether.learn(AbilitySlot.SECOND, 3, BurningGrip.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    grab(zombie);
    nether.bench.player.setSneaking(false);

    nether.bench.advance(21);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aColdGripDoesNotBurn() {
    nether.learn(AbilitySlot.SECOND, 3, BurningGrip.class);
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.player.setSneaking(true);
    nether.bench.kit.hit(nether.bench.player, zombie, 1D, false);

    nether.bench.advance(21);

    assertThat(zombie.fireTicks()).isZero();
  }

  private void grab(FakeLiving zombie) {
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    nether.bench.player.setSneaking(true);
    nether.bench.player.setFireTicks(200);
    nether.bench.kit.hit(nether.bench.player, zombie, 1D, false);
    zombie.setFireTicks(0);
  }
}
