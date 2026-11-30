package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SinkholeRetreatTest extends GolemAbilityTest {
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
    return AbilitySlot.THIRD;
  }

  @Test
  void aBadlyHurtGolemOnSandBurrowsHealsAndComesBack() {
    learn(1);
    assertThat(handler(SinkholeRetreat.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D);
    bench.world.set(5, SignatureBench.Y - 1, 0, "sand");
    golem.mob().setHealth(30D);
    FakeLiving zombie = mob("zombie", 6.5D, 0.5D);

    rig.hit(golem.mob(), zombie, 10D);
    assertThat(golem.mob().isInvulnerable()).isTrue();
    assertThat(golem.mob().location().y()).isLessThan(SignatureBench.Y);

    bench.advance(200);

    assertThat(golem.mob().isInvulnerable()).isFalse();
    assertThat(golem.mob().location().y()).isEqualTo(SignatureBench.Y);
    assertThat(golem.mob().health()).isGreaterThan(30D);
  }

  @Test
  void aGolemOnStoneStandsItsGround() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D);
    bench.world.set(5, SignatureBench.Y - 1, 0, "stone");
    golem.mob().setHealth(30D);
    FakeLiving zombie = mob("zombie", 6.5D, 0.5D);

    rig.hit(golem.mob(), zombie, 10D);

    assertThat(golem.mob().isInvulnerable()).isFalse();
  }
}
