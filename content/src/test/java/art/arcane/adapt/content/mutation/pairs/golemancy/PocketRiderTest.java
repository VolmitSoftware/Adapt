package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PocketRiderTest extends GolemAbilityTest {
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
    return AbilitySlot.THIRD;
  }

  @Test
  void inPocketFormYouRideYourCopperGolem() {
    learn(1);
    assertThat(handler(PocketRider.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 1.5D, 0.5D);
    bench.player.setAttributeBase(Attributes.SCALE, 0.5D);

    click(golem);

    assertThat(golem.mob().passengers()).contains(bench.player);
  }

  @Test
  void atFullSizeTheGolemCarriesNobody() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 1.5D, 0.5D);
    bench.player.setAttributeBase(Attributes.SCALE, 1D);

    click(golem);

    assertThat(golem.mob().passengers()).isEmpty();
  }

  private void click(GolemRig.Golem golem) {
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(1.5D, 62D, 0.5D)));
    bench.advance(2);
  }
}
