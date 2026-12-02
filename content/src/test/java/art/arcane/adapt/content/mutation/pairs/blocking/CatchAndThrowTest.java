package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Unarmed, first ability: Catch and Throw grabs a parried attacker and throws it. */
class CatchAndThrowTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "unarmed", SkillUnarmed.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParryGrabsAndAPunchThrowsAlongYourLook() {
    shield.ability(AbilitySlot.FIRST, 1, CatchAndThrow.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(2);
    punch();

    assertThat(attacker.velocity().z()).isCloseTo(1.6D, within(0.01D));
    assertThat(attacker.velocity().y()).isCloseTo(0.3D, within(0.01D));
  }

  @Test
  void aThrowIntoAWallSpendsTheTopLevelStacks() {
    shield.ability(AbilitySlot.FIRST, 3, CatchAndThrow.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);
    shield.stacks(5);
    shield.parry(attacker);
    double countered = attacker.damageTaken();
    shield.stacks(5);
    punch();

    wallAhead();
    attacker.setVelocity(Vec3.ZERO);
    shield.bench.advance(2);

    assertThat(attacker.damageTaken() - countered).isCloseTo(2D + (4D * 0.5D), within(0.001D));
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(1);
  }

  @Test
  void blockedHitsBuildTheStacksAWallHitSpends() {
    shield.ability(AbilitySlot.FIRST, 3, CatchAndThrow.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);
    for (int hit = 0; hit < 3; hit++) {
      shield.blocked(attacker, 3D);
    }
    shield.parry(attacker);
    double parried = attacker.damageTaken();
    punch();

    wallAhead();
    attacker.setVelocity(Vec3.ZERO);
    shield.bench.advance(2);

    assertThat(attacker.damageTaken() - parried).isCloseTo(2D + (3D * 0.5D), within(0.001D));
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isZero();
  }

  @Test
  void aCounterOnTheGrabbingParryLeavesTheWallHitItsStacks() {
    shield.ability(AbilitySlot.FIRST, 3, CatchAndThrow.class);
    shield.bench.kit.learn("blocking", "unarmed", AbilitySlot.THIRD, 1);
    assertThat(shield.bench.handler("blocking", "unarmed", AbilitySlot.THIRD, PressureCounter.class)).isNotNull();
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);
    shield.stacks(5);
    shield.parry(attacker);
    double countered = attacker.damageTaken();
    punch();

    wallAhead();
    attacker.setVelocity(Vec3.ZERO);
    shield.bench.advance(2);

    assertThat(countered).isCloseTo(2D + (5D * 0.5D), within(0.001D));
    assertThat(attacker.damageTaken() - countered).isCloseTo(2D + (4D * 0.5D), within(0.001D));
  }

  @Test
  void aThrowThatSlowsOnOpenGroundKeepsTheStacks() {
    shield.ability(AbilitySlot.FIRST, 3, CatchAndThrow.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);
    shield.stacks(5);
    shield.parry(attacker);
    double countered = attacker.damageTaken();
    shield.stacks(5);
    punch();

    for (int tick = 0; tick < 25; tick++) {
      attacker.setOnGround(tick > 3);
      attacker.setVelocity(attacker.velocity().multiply(tick > 3 ? 0.546D : 0.91D));
      shield.bench.advance(1);
    }

    assertThat(attacker.damageTaken()).isEqualTo(countered);
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(5);
  }

  @Test
  void aPlainBlockGrabsNothing() {
    shield.ability(AbilitySlot.FIRST, 3, CatchAndThrow.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.bench.advance(2);
    punch();

    assertThat(attacker.velocity().lengthSquared()).isZero();
  }

  /** Stone in front of the attacker along the throw. */
  private void wallAhead() {
    shield.bench.world.set(new BlockPos(0, SignatureBench.Y, 3), FakeBlockState.of("stone"));
    shield.bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 3), FakeBlockState.of("stone"));
  }

  private void punch() {
    shield.bench.adapt.post(new PlayerInteractEvent(shield.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.empty(),
        null, BlockFace.UP, new Vec3(0.5D, 62D, 1.5D), UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
