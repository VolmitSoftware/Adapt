package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Golemancy leading Kinetics, second ability: Ground Pound throws punched packs away from you. */
class GroundPoundTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillKinetics.class;
  }

  @Override
  String partner() {
    return "kinetics";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void anIronGolemPunchThrowsTheMobAndItsPackAwayFromYou() {
    learn(1);
    assertThat(handler(GroundPound.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 5.5D, 0.5D);
    FakeLiving neighbour = mob("zombie", 6.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(zombie.velocity().x()).isPositive();
    assertThat(zombie.velocity().y()).isPositive();
    assertThat(neighbour.velocity().x()).isPositive();
  }

  @Test
  void eachGolemWaitsBetweenThrows() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 5.5D, 0.5D);
    rig.hit(zombie, golem.mob(), 5D);
    zombie.setVelocity(Vec3.ZERO);

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void otherBodiesDoNotThrow() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.BONE, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 5.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void thePunchedMobsThrowOutlastsTheKnockbackOfThePunch() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 5.5D, 0.5D);

    rig.strike(zombie, golem.mob(), 5D);
    GolemRig.knockBack(zombie, golem.mob());
    bench.advance(1);

    assertThat(zombie.velocity().y()).isCloseTo(handler(GroundPound.class).getConfig().lift, within(1.0E-9D));
  }
}
