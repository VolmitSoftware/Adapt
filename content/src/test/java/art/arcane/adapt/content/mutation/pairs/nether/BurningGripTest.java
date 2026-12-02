package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BurningGripTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillUnarmed.class, "unarmed");
  }

  @AfterEach
  void stop() {
    nether.close();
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
