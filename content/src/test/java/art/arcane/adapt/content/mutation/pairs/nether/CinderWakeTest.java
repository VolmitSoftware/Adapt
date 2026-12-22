package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CinderWakeTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aZombieCrossingTheWakeIsSearedEachSecondForThreeSecondsAndSlowed() {
    nether.learn(AbilitySlot.FIRST, 1, CinderWake.class);
    FakeLiving zombie = sprintPast("zombie");

    assertThat(zombie.effect(Id.minecraft("slowness"))).isNotNull();
    away(zombie);
    nether.bench.advance(100);

    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelSearsHarder() {
    nether.learn(AbilitySlot.FIRST, 3, CinderWake.class);
    FakeLiving zombie = sprintPast("zombie");
    away(zombie);
    nether.bench.advance(100);

    assertThat(zombie.damageTaken()).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void aFireImmuneBlazeIsStillSeared() {
    nether.learn(AbilitySlot.FIRST, 1, CinderWake.class);
    FakeLiving blaze = sprintPast("blaze");
    away(blaze);
    nether.bench.advance(100);

    assertThat(blaze.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void waterEndsTheSear() {
    nether.learn(AbilitySlot.FIRST, 1, CinderWake.class);
    FakeLiving zombie = sprintPast("zombie");
    away(zombie);
    zombie.setInWater(true);
    nether.bench.advance(100);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void walkingLeavesNoWake() {
    nether.learn(AbilitySlot.FIRST, 3, CinderWake.class);
    FakeLiving zombie = nether.zombie(0.5D, 0.5D);
    nether.step(nether.bench.player);
    nether.bench.advance(60);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(zombie.effect(Id.minecraft("slowness"))).isNull();
  }

  @Test
  void glidingDoesNotCountAsSprinting() {
    nether.learn(AbilitySlot.FIRST, 3, CinderWake.class);
    nether.bench.player.setSprinting(true);
    nether.bench.player.setGliding(true);
    FakeLiving zombie = nether.zombie(0.5D, 0.5D);
    nether.step(nether.bench.player);
    nether.bench.advance(60);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theOldestPointGoesOutPastTheCap() {
    CinderWake ability = nether.learn(AbilitySlot.FIRST, 1, CinderWake.class);
    ability.getConfig().maxPoints = 1;
    nether.bench.player.setSprinting(true);
    nether.step(nether.bench.player);
    nether.bench.advance(20);
    nether.bench.player.moveTo(new Loc(nether.bench.world, 10.5D, SignatureBench.Y, 0.5D));
    nether.bench.advance(10);

    FakeLiving zombie = nether.zombie(0.5D, 0.5D);
    nether.bench.advance(20);

    assertThat(zombie.effect(Id.minecraft("slowness"))).isNull();
    ability.getConfig().maxPoints = 12;
  }

  /** Sprints in place for the warm-up with a {@code type} standing on the spot, so the first point lands under it. */
  private FakeLiving sprintPast(String type) {
    FakeLiving mob = nether.mob(type, 0.5D, 0.5D);
    nether.bench.player.setSprinting(true);
    nether.step(nether.bench.player);
    nether.bench.advance(20);
    return mob;
  }

  private void away(FakeLiving mob) {
    mob.teleport(new Loc(nether.bench.world, 30.5D, SignatureBench.Y, 30.5D), TeleportCause.PLUGIN);
  }
}
