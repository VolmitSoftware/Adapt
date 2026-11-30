package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;

import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BrineGolemsTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillSeaborne.class;
  }

  @Override
  String partner() {
    return "seaborne";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aGolemInWaterRegeneratesAndTakesLessDamage() {
    learn(1);
    BrineGolems brine = handler(BrineGolems.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setInWater(true);
    golem.mob().setHealth(50D);

    brine.pulse(bench.player);
    bench.advance(2);
    EntityDamageEvent hit = hurt(golem);

    assertThat(golem.mob().hasEffect(Id.minecraft("regeneration"))).isTrue();
    assertThat(hit.damage()).isCloseTo(9.5D, within(1.0E-9D));
  }

  @Test
  void aDryOrFrostGolemGetsNothing() {
    learn(3);
    BrineGolems brine = handler(BrineGolems.class);
    GolemRig.Golem dry = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    GolemRig.Golem frost = rig.golem(GolemBody.FROST, GolemCoreType.GUARDIAN, 5.5D, 0.5D);
    frost.mob().setInWater(true);
    dry.mob().setHealth(50D);
    frost.mob().setHealth(50D);

    brine.pulse(bench.player);
    bench.advance(2);

    assertThat(dry.mob().effects()).isEmpty();
    assertThat(frost.mob().effects()).isEmpty();
    assertThat(hurt(dry).damage()).isEqualTo(10D);
    assertThat(hurt(frost).damage()).isEqualTo(10D);
  }

  private EntityDamageEvent hurt(GolemRig.Golem golem) {
    return bench.adapt.post(new EntityDamageEvent(golem.mob(), DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY));
  }
}
