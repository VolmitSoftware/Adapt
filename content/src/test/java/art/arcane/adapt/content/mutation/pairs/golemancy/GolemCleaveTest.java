package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Axes, second ability: Golem Cleave leaves Sunder and sweeps your Cleave cone. */
class GolemCleaveTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAxes.class;
  }

  @Override
  String partner() {
    return "axes";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void anIronGolemPunchStripsArmorWithSunder() {
    learn(1);
    assertThat(handler(GolemCleave.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = armoured("zombie", 3.5D, 1.5D, 10D);

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isLessThan(10D);
  }

  @Test
  void withCleaveThePunchSweepsAMobInFrontOfTheGolem() {
    learn(3);
    rig.learn("axes", SunderingCleave.class, 3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    FakeLiving beside = mob("zombie", 3.9D, 1.8D);

    rig.hit(zombie, golem.mob(), 8D);

    assertThat(beside.damageTaken()).isPositive();
  }

  @Test
  void withoutCleaveNothingElseIsHit() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    FakeLiving beside = mob("zombie", 3.9D, 1.8D);

    rig.hit(zombie, golem.mob(), 8D);

    assertThat(beside.damageTaken()).isZero();
  }
}
