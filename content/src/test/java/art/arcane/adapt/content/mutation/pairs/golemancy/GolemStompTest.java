package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Excavation, second ability: Golem Stomp throws slammed mobs up and slows them. */
class GolemStompTest extends GolemAbilityTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillExcavation.class;
  }

  @Override
  String partner() {
    return "excavation";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void anIronGolemSlamThrowsTheMobUpAndSlowsIt() {
    learn(1);
    assertThat(handler(GolemStomp.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(zombie.velocity().y()).isPositive();
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(20);
  }

  @Test
  void eachGolemWaitsBetweenStomps() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);
    rig.hit(zombie, golem.mob(), 5D);
    zombie.removeEffect(SLOWNESS);

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aFrostGolemDoesNotStomp() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.FROST, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theStompOutlastsTheKnockbackOfTheSlam() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.strike(zombie, golem.mob(), 5D);
    GolemRig.knockBack(zombie, golem.mob());
    bench.advance(1);

    assertThat(zombie.velocity().y()).isGreaterThanOrEqualTo(handler(GolemStomp.class).getConfig().lift);
  }

  @Test
  void theStompLiftsToItsConfiguredHeightNotOnTopOfTheKnockback() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.strike(zombie, golem.mob(), 5D);
    GolemRig.knockBack(zombie, golem.mob());
    bench.advance(1);

    assertThat(zombie.velocity().y()).isEqualTo(handler(GolemStomp.class).getConfig().lift);
  }
}
