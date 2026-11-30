package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSuckerPunch;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Unarmed, third ability: Opening Bell turns your next bare punch into a Sucker Punch. */
class OpeningBellTest extends GolemAbilityTest {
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
    return AbilitySlot.THIRD;
  }

  @Test
  void aHitOnYourIronGolemBesideYouArmsTheNextBarePunch() {
    learn(1);
    assertThat(handler(OpeningBell.class)).isNotNull();
    UnarmedSuckerPunch sucker = rig.learn("unarmed", UnarmedSuckerPunch.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);
    double plain = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    rig.hit(golem.mob(), zombie, 4D);
    double armed = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    assertThat(armed).isGreaterThan(plain);
    assertThat(sucker.getDamage(sucker.getLevelPercent(1))).isPositive();
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(plain);
  }

  @Test
  void aGolemFarFromYouArmsNothing() {
    learn(3);
    rig.learn("unarmed", UnarmedSuckerPunch.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 20.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);
    double plain = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    rig.hit(golem.mob(), zombie, 4D);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(plain);
  }
}
