package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CleanCullTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillHunter.class;
  }

  @Override
  String partner() {
    return "hunter";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void anAnimalYourRancherCullsCanPayATrophy() {
    learn(3);
    assertThat(handler(CleanCull.class)).isNotNull();
    rig.learn("hunter", StalkersTrail.class, 3);
    GolemRig.Golem rancher = rig.golem(GolemBody.COPPER, GolemCoreType.RANCHER, 3.5D, 0.5D);
    boolean paid = false;
    for (int i = 0; i < 200 && !paid; i++) {
      paid = !cull(rancher).isEmpty();
    }

    assertThat(paid).isTrue();
  }

  @Test
  void theHeadRollOfAnAnimalWithNoHeadPaysBones() {
    learn(3);
    rig.learn("hunter", StalkersTrail.class, 3);
    GolemRig.Golem rancher = rig.golem(GolemBody.COPPER, GolemCoreType.RANCHER, 3.5D, 0.5D);
    boolean bones = false;
    for (int i = 0; i < 2000 && !bones; i++) {
      bones = cull(rancher).stream().anyMatch((ItemRef drop) -> drop.type().equals(Id.minecraft("bone")));
    }

    assertThat(bones).isTrue();
  }

  @Test
  void aKillByAnotherGolemPaysNothing() {
    learn(3);
    rig.learn("hunter", StalkersTrail.class, 3);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    boolean paid = false;
    for (int i = 0; i < 50 && !paid; i++) {
      paid = !cull(guardian).isEmpty();
    }

    assertThat(paid).isFalse();
  }

  private List<ItemRef> cull(GolemRig.Golem golem) {
    FakeLiving cow = mob("cow", 5.5D, 0.5D);
    cow.setHealth(0D);
    cow.setDead(true);
    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(cow, null, golem.mob(), golem.mob(), DamageCause.ENTITY_ATTACK,
        List.of(), 0));
    bench.advance(1);
    return death.drops();
  }
}
