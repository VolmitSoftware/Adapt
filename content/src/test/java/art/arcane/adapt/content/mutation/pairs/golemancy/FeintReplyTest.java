package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/** Golemancy leading Agility, third ability: Feint Reply sends a golem at whoever your evasion just beat. */
class FeintReplyTest extends GolemAbilityTest {
  private static final Id SPEED = Id.minecraft("speed");

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAgility.class;
  }

  @Override
  String partner() {
    return "agility";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  /** The ability at {@code level} with Untouchable, which holds Cat Reflexes and Kip-Up on a mutated line. */
  private void ready(int level) {
    learn(level);
    Untouchable guard = bench.upgrade("agility", Untouchable.class, 1);
    try {
      Object config = guard.getConfig();
      Field base = config.getClass().getDeclaredField("dodgeChanceBase");
      base.setAccessible(true);
      base.set(config, 1D);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
    bench.player.setSprinting(true);
  }

  @Test
  void aSidestepSetsTheNearestGolemOnTheShooter() {
    ready(1);
    FakeLiving skeleton = mob("skeleton", 8.5D, 0.5D);
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    GolemRig.Golem far = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, -6.5D, 0.5D);

    EntityDamageByEntityEvent shot = rig.shot(bench.player, skeleton, "arrow", 4D);

    assertThat(shot.isCancelled()).as("Untouchable sidestepped the arrow").isTrue();
    assertThat(near.mob().target()).isSameAs(skeleton);
    assertThat(near.mob().effect(SPEED)).isNotNull();
    assertThat(near.mob().effect(SPEED).amplifier()).isEqualTo(1);
    assertThat(far.mob().target()).isNull();
    verify(rig.brain).command(eq(skeleton), anyLong());
  }

  @Test
  void theAnsweringHitLandsHarderAndScalesWithLevel() {
    ready(1);
    FakeLiving skeleton = mob("skeleton", 8.5D, 0.5D);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    rig.shot(bench.player, skeleton, "arrow", 4D);

    EntityDamageByEntityEvent punch = rig.hit(skeleton, golem.mob(), 10D);

    assertThat(punch.damage()).isCloseTo(16D, within(1.0E-6D));
    assertThat(skeleton.velocity().x()).as("knocked away from the player").isPositive();
    assertThat(rig.hit(skeleton, golem.mob(), 10D).damage()).as("only the first hit").isEqualTo(10D);

    bench.kit.learn("golemancy", "agility", AbilitySlot.THIRD, 3);
    FakeLiving second = mob("skeleton", 0.5D, 8.5D);
    GolemRig.Golem fresh = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D);
    rig.shot(bench.player, second, "arrow", 4D);

    assertThat(rig.hit(second, fresh.mob(), 10D).damage()).isCloseTo(20D, within(1.0E-6D));
  }

  @Test
  void aKipUpAfterAZombieHitSendsAGolemAtTheZombie() {
    ready(1);
    FakeLiving zombie = mob("zombie", 2.0D, 0.5D);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, -2.5D, 0.5D);
    bench.player.setSprinting(false);
    rig.hit(bench.player, zombie, 4D);
    move(Vec3.ZERO);
    assertThat(golem.mob().target()).as("a hit alone is no reply").isNull();

    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, 0.42D, 0D));
    move(new Vec3(0D, 0.1D, -0.2D));
    move(new Vec3(0D, 0.1D, -0.2D));

    assertThat(golem.mob().target()).isSameAs(zombie);
  }

  @Test
  void aSecondTriggerWithinFourSecondsOnTheSameGolemDoesNothing() {
    ready(3);
    FakeLiving skeleton = mob("skeleton", 8.5D, 0.5D);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    rig.shot(bench.player, skeleton, "arrow", 4D);
    assertThat(golem.mob().target()).isSameAs(skeleton);

    golem.mob().setTarget(null);
    golem.mob().removeEffect(SPEED);
    rig.shot(bench.player, skeleton, "arrow", 4D);

    assertThat(golem.mob().target()).isNull();
    assertThat(golem.mob().effect(SPEED)).isNull();
  }

  @Test
  void aPlayerShooterGetsNoDamageBonus() {
    ready(3);
    FakePlayer archer = bench.platform.player("Archer", 8.5D, SignatureBench.Y, 0.5D);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    rig.shot(bench.player, archer, "arrow", 4D);

    assertThat(rig.hit(archer, golem.mob(), 10D).damage()).isEqualTo(10D);
  }

  private void move(Vec3 by) {
    Loc from = bench.player.location();
    Loc to = from.add(by);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
    bench.advance(1);
  }
}
