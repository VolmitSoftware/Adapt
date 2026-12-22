package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Agility, second ability: Wall Run runs a sprint-jumper along a wall and kicks them off it. */
class WallRunTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSprintJumpBesideAWallStartsALowGravityRunAlongIt() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    wall(1, 0);

    sprintJump();
    move(0D, 0.4D);

    assertThat(ability.running(k.bench.player)).isTrue();
    assertThat(k.bench.player.modifier(Attributes.GRAVITY, WallRun.GRAVITY_MOD)).isNotNull();
    assertThat(k.bench.player.velocity().z()).isCloseTo(0.4D, within(1.0E-9D));
    assertThat(k.bench.player.velocity().x()).isCloseTo(0D, within(1.0E-9D));
  }

  @Test
  void aWallOnTheOtherSideRunsToo() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    wall(-1, 0);

    sprintJump();
    move(0D, -0.4D);

    assertThat(ability.running(k.bench.player)).isTrue();
    assertThat(k.bench.player.velocity().z()).isLessThan(0D);
  }

  @Test
  void aPlainJumpWithoutASprintDoesNotRun() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    wall(1, 0);

    k.bench.player.setSprinting(false);
    jump();
    move(0D, 0.4D);

    assertThat(ability.running(k.bench.player)).isFalse();
    assertThat(k.bench.player.modifier(Attributes.GRAVITY, WallRun.GRAVITY_MOD)).isNull();
  }

  @Test
  void glassIsNotAWallToRun() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    k.bench.world.set(1, Y, 0, "glass");
    k.bench.world.set(1, Y + 1, 0, "glass");

    sprintJump();
    move(0D, 0.4D);

    assertThat(ability.running(k.bench.player)).isFalse();
  }

  @Test
  void theJumpKicksOffDiagonallyAtTheCappedSpeedAndDropsTheGravity() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    wall(1, 0);
    sprintJump();
    move(0D, 0.7D);

    kick();

    Vec3 v = k.bench.player.velocity();
    assertThat(ability.running(k.bench.player)).isFalse();
    assertThat(k.bench.player.modifier(Attributes.GRAVITY, WallRun.GRAVITY_MOD)).isNull();
    assertThat(v.withY(0D).length()).isLessThanOrEqualTo(0.75D + 1.0E-9D);
    assertThat(v.x()).isLessThan(0D);
    assertThat(v.z()).isGreaterThan(0D);
    assertThat(v.y()).isCloseTo(0.42D, within(1.0E-9D));
    assertThat(WallRun.kick(new Vec3(0D, 0D, 1D), new Vec3(-1D, 0D, 0D), 0.75D, 1.3D, 0.75D, 0.42D).withY(0D).length())
        .isCloseTo(0.75D, within(1.0E-9D));
  }

  @Test
  void theRunBuildsSpeedButNeverPastTheCap() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 3, WallRun.class);
    wall(1, 0);
    sprintJump();
    move(0D, 0.7D);

    for (int tick = 0; tick < 12; tick++) {
      k.bench.advance(4);
      move(0D, 0.7D);
      assertThat(k.bench.player.velocity().withY(0D).length()).isLessThanOrEqualTo(0.75D + 1.0E-9D);
    }
    assertThat(ability.running(k.bench.player)).isTrue();
    assertThat(WallRun.grown(0.5D, 0.05D, 20, 0.75D)).isCloseTo(0.525D, within(1.0E-9D));
    assertThat(WallRun.grown(0.74D, 0.05D, 20, 0.75D)).isEqualTo(0.75D);
  }

  @Test
  void aHigherLevelRunsLonger() {
    WallRun low = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    wall(1, 0);
    sprintJump();
    move(0D, 0.4D);
    k.bench.advance(40);
    move(0D, 0.4D);
    assertThat(low.running(k.bench.player)).isFalse();

    land();
    k.bench.kit.learn("kinetics", "agility", AbilitySlot.SECOND, 3);
    WallRun high = low;
    sprintJump();
    move(0D, 0.4D);
    k.bench.advance(40);
    move(0D, 0.4D);
    assertThat(high.running(k.bench.player)).isTrue();
  }

  @Test
  void aUsedWallFaceWaitsForTheLanding() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    wall(1, 0);
    sprintJump();
    move(0D, 0.4D);
    kick();

    move(0D, 0.4D);
    assertThat(ability.running(k.bench.player)).isFalse();

    land();
    sprintJump();
    move(0D, 0.4D);
    assertThat(ability.running(k.bench.player)).isTrue();
  }

  @Test
  void theLowerLevelsAllowTwoRunsAnAirtimeAndTheTopLevelThree() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    assertThat(runsInOneAirtime(ability)).isEqualTo(2);

    land();
    k.bench.kit.learn("kinetics", "agility", AbilitySlot.SECOND, 3);
    assertThat(runsInOneAirtime(ability)).isEqualTo(3);
  }

  @Test
  void sneakDamageAndTeleportEachEndTheRunAndDropTheGravity() {
    WallRun ability = k.learn(AbilitySlot.SECOND, 1, WallRun.class);
    wall(1, 0);

    sprintJump();
    move(0D, 0.4D);
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    assertThat(ability.running(k.bench.player)).isFalse();
    assertThat(k.bench.player.modifier(Attributes.GRAVITY, WallRun.GRAVITY_MOD)).isNull();

    land();
    sprintJump();
    move(0D, 0.4D);
    k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
        null));
    assertThat(ability.running(k.bench.player)).isFalse();
    assertThat(k.bench.player.modifier(Attributes.GRAVITY, WallRun.GRAVITY_MOD)).isNull();

    land();
    sprintJump();
    move(0D, 0.4D);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerTeleportEvent(k.bench.player, at, at.add(0D, 0D, 20D), TeleportCause.PLUGIN));
    assertThat(ability.running(k.bench.player)).isFalse();
    assertThat(k.bench.player.modifier(Attributes.GRAVITY, WallRun.GRAVITY_MOD)).isNull();

    land();
    sprintJump();
    move(0D, 0.4D);
    land();
    assertThat(ability.running(k.bench.player)).isFalse();
    assertThat(k.bench.player.modifier(Attributes.GRAVITY, WallRun.GRAVITY_MOD)).isNull();
  }

  @Test
  void theStepSoundIsTheWallsOwn() {
    assertThat(WallRun.stepSound(Id.minecraft("block.stone.break"))).isEqualTo(Id.minecraft("block.stone.step"));
  }

  /** Runs one wall after another in a single airtime, each on a fresh face, and counts the runs that start. */
  private int runsInOneAirtime(WallRun ability) {
    int started = 0;
    sprintJump();
    for (int face = 0; face < 4; face++) {
      int z = face * 4;
      k.bench.world.set(1, Y, z, "stone");
      k.bench.world.set(1, Y + 1, z, "stone");
      k.bench.player.teleport(new Loc(k.bench.world, 0.5D, Y, z + 0.5D), TeleportCause.PLUGIN);
      move(0D, 0.4D);
      if (ability.running(k.bench.player)) {
        started++;
        kick();
      }
      k.bench.world.set(1, Y, z, "air");
      k.bench.world.set(1, Y + 1, z, "air");
    }
    return started;
  }

  private void wall(int x, int z) {
    k.bench.world.set(x, Y, z, "stone");
    k.bench.world.set(x, Y + 1, z, "stone");
  }

  private void sprintJump() {
    k.bench.player.setSprinting(true);
    jump();
  }

  private void jump() {
    k.bench.player.setOnGround(true);
    k.bench.adapt.post(new PlayerJumpEvent(k.bench.player, k.bench.player.location()));
    k.bench.player.setOnGround(false);
  }

  private void move(double dx, double dz) {
    k.bench.player.setOnGround(false);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at.add(-dx, 0D, -dz), at));
  }

  private void kick() {
    k.bench.adapt.post(new PlayerInputEvent(k.bench.player, new PlayerInput(false, false, false, false, true, false,
        false)));
  }

  private void land() {
    k.bench.player.setOnGround(true);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at));
  }
}
