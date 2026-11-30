package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.testkit.FakeLiving;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PetWardenTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillTaming.class;
  }

  @Override
  String partner() {
    return "taming";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aMobThatHurtsYourPetNearAGuardianBecomesItsTarget() {
    learn(1);
    assertThat(handler(PetWarden.class)).isNotNull();
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving wolf = pet(6.5D);
    FakeLiving zombie = mob("zombie", 7.5D, 0.5D);

    rig.hit(wolf, zombie, 4D);

    verify(rig.brain).command(eq(zombie), anyLong());
  }

  @Test
  void aPetFarFromAnyGuardianGetsNoHelp() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving wolf = pet(40.5D);
    FakeLiving zombie = mob("zombie", 41.5D, 0.5D);

    rig.hit(wolf, zombie, 4D);

    verify(rig.brain, never()).command(any(EntityRef.class), anyLong());
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = mob("wolf", x, 0.5D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    return wolf;
  }
}
