package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GolemClapTest extends GolemAbilityTest {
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
    return AbilitySlot.SECOND;
  }

  @Test
  void threeHostilesCloseInAndAGuardianClapsThemBack() {
    learn(1);
    GolemClap clap = handler(GolemClap.class);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving a = mob("zombie", 2.5D, 0.5D);
    FakeLiving b = mob("zombie", -1.5D, 0.5D);
    FakeLiving c = mob("zombie", 0.5D, 2.5D);

    List<AdaptEffectEvent> cues = watchCues();
    clap.pulse(bench.player);
    bench.advance(2);

    assertThat(a.velocity().x()).as("the push waits for the slam").isZero();
    bench.advance(10);
    assertThat(a.velocity().x()).isPositive();
    assertThat(b.velocity().x()).isNegative();
    assertThat(c.velocity().z()).isPositive();
    assertThat(named(cues, GolemancyDeclarations.CUE_GOLEM_CLAP)).singleElement().satisfies((AdaptEffectEvent clapped) -> {
      assertThat(clapped.location().distanceSquared(bench.player.location())).isLessThan(1.0E-6D);
      assertThat(clapped.args().vector("from", null).x()).isEqualTo(3D);
      assertThat(clapped.args().number("radius", 0D)).isEqualTo(4D);
      assertThat(clapped.args().vector("m2", null)).isNotNull();
    });
  }

  @Test
  void twoHostilesAreNoSwarm() {
    learn(3);
    GolemClap clap = handler(GolemClap.class);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving a = mob("zombie", 2.5D, 0.5D);
    mob("zombie", -1.5D, 0.5D);

    clap.pulse(bench.player);
    bench.advance(2);

    assertThat(a.velocity().x()).isZero();
  }

  @Test
  void withoutAGuardianNearNobodyClaps() {
    learn(3);
    GolemClap clap = handler(GolemClap.class);
    FakeLiving a = mob("zombie", 2.5D, 0.5D);
    mob("zombie", -1.5D, 0.5D);
    mob("zombie", 0.5D, 2.5D);

    clap.pulse(bench.player);
    bench.advance(2);

    assertThat(a.velocity().x()).isZero();
  }
}
