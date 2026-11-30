package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GolemSpringboardTest extends GolemAbilityTest {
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
    return AbilitySlot.FIRST;
  }

  @Test
  void landingOnYourGolemBouncesYouWithNoFallDamage() {
    learn(1);
    assertThat(handler(GolemSpringboard.class)).isNotNull();
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    bench.player.moveTo(new Loc(bench.world, 0.6D, 61D + 1.8D, 0.5D));
    bench.player.setFallDistance(8F);

    EntityDamageEvent fall = land();

    assertThat(fall.isCancelled()).isTrue();
    assertThat(bench.player.velocity().y()).isPositive();
  }

  @Test
  void fallingThroughYourGolemToTheFloorStillBounces() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    bench.player.moveTo(new Loc(bench.world, 0.6D, 61D, 0.5D));
    bench.player.setFallDistance(8F);

    assertThat(land().isCancelled()).as("players pass through mobs and land at the golem's feet").isTrue();
  }

  @Test
  void landingBesideTheGolemHurtsAsUsual() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 6.5D, 0.5D);
    bench.player.setFallDistance(8F);

    assertThat(land().isCancelled()).isFalse();
  }

  private EntityDamageEvent land() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 5D, FinalDamage.IDENTITY));
  }
}
