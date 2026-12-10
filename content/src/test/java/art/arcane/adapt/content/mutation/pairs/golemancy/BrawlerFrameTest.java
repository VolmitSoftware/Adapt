package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Golemancy leading Unarmed, first ability: Brawler Frame hurls the target on the last punch of a golem's run. */
class BrawlerFrameTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillUnarmed.class;
  }

  @Override
  String partner() {
    return "unarmed";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void theSixthPunchHurlsTheTargetAtTheFirstLevel() {
    learn(1);
    assertThat(handler(BrawlerFrame.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);
    for (int punch = 0; punch < 5; punch++) {
      rig.hit(zombie, golem.mob(), 2D);
    }
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);

    rig.hit(zombie, golem.mob(), 2D);

    assertThat(zombie.velocity().x()).isPositive();
    assertThat(zombie.velocity().y()).isPositive();
  }

  @Test
  void theTopLevelHurlsOnTheFourthPunch() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);
    for (int punch = 0; punch < 4; punch++) {
      rig.hit(zombie, golem.mob(), 2D);
    }

    assertThat(zombie.velocity().y()).isPositive();
  }

  @Test
  void anOwnerWithoutItNeverHurls() {
    mutateOnly();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);
    for (int punch = 0; punch < 8; punch++) {
      rig.hit(zombie, golem.mob(), 2D);
    }

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theHurlOutlastsTheKnockbackOfThePunchThatThrewIt() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);
    for (int punch = 0; punch < 3; punch++) {
      rig.hit(zombie, golem.mob(), 2D);
    }

    rig.strike(zombie, golem.mob(), 2D);
    GolemRig.knockBack(zombie, golem.mob());
    bench.advance(1);

    assertThat(zombie.velocity().y()).isCloseTo(handler(BrawlerFrame.class).getConfig().hurlLift, within(1.0E-9D));
    assertThat(zombie.velocity().x()).isCloseTo(handler(BrawlerFrame.class).getConfig().hurlSpeed, within(1.0E-9D));
  }
}
