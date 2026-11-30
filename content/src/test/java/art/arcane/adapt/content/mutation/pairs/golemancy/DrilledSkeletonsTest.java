package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Swords, first ability: Drilled Skeletons carry your sword effects onto bone golem hits. */
class DrilledSkeletonsTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillSwords.class;
  }

  @Override
  String partner() {
    return "swords";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aBoneGolemWithASwordPoisonsAndSlowsWithYourSwordAdaptations() {
    learn(1);
    assertThat(handler(DrilledSkeletons.class)).isNotNull();
    rig.learn("swords", Witherblade.class, 1);
    rig.learn("swords", SwordsHamstring.class, 2);
    GolemRig.Golem golem = rig.golem(GolemBody.BONE, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isTrue();
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void anEmptyHandedGolemCarriesNothing() {
    learn(3);
    rig.learn("swords", Witherblade.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.BONE, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isFalse();
  }

  @Test
  void anIronGolemCarriesNothing() {
    learn(3);
    rig.learn("swords", Witherblade.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    FakeLiving zombie = mob("zombie", 4.5D, 0.5D);

    rig.hit(zombie, golem.mob(), 4D);

    assertThat(zombie.effects()).isEmpty();
  }
}
