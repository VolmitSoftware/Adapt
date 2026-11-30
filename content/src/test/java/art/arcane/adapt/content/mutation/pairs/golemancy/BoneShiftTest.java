package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Trag'oul, second ability: Bone Shift raises a servant where your golem fell. */
class BoneShiftTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillTragOul.class;
  }

  @Override
  String partner() {
    return "tragoul";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aFallenGolemLeavesAServantBehind() {
    learn(1);
    rig.learn("tragoul", TragoulSkeletalServant.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 4.5D, 0.5D);

    fall(golem);

    assertThat(skeletons()).isEqualTo(1);
  }

  @Test
  void aGolemTheRegistryRetiresAtHighestStillLeavesAServant() {
    learn(1);
    rig.learn("tragoul", TragoulSkeletalServant.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 4.5D, 0.5D);
    bench.adapt.bus().register(this, EntityDeathEvent.class, EventPriority.HIGHEST,
        (EntityDeathEvent e) -> rig.retire(golem));

    BridgedPost.post(bench.adapt.bus(),
        () -> new EntityDeathEvent(golem.mob(), null, null, null, DamageCause.ENTITY_ATTACK, List.of(), 0));
    bench.advance(2);

    assertThat(skeletons()).isEqualTo(1);
  }

  @Test
  void withoutTheAbilityNothingRises() {
    mutateOnly();
    rig.learn("tragoul", TragoulSkeletalServant.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 4.5D, 0.5D);

    fall(golem);

    assertThat(skeletons()).isZero();
  }

  @Test
  void aMobThatIsNoGolemRaisesNothing() {
    learn(3);
    rig.learn("tragoul", TragoulSkeletalServant.class, 1);

    bench.adapt.post(new EntityDeathEvent(mob("zombie", 4.5D, 0.5D), null, null, null, DamageCause.ENTITY_ATTACK, List.of(), 0));
    bench.advance(2);

    assertThat(skeletons()).isZero();
  }

  private void fall(GolemRig.Golem golem) {
    bench.adapt.post(new EntityDeathEvent(golem.mob(), null, null, null, DamageCause.ENTITY_ATTACK, List.of(), 0));
    bench.advance(2);
  }

  private int skeletons() {
    return bench.world.entitiesIn(Box.around(new Vec3(4.5D, 61D, 0.5D), 4D, 4D, 4D),
        (EntityRef entity) -> Id.minecraft("skeleton").equals(entity.type())).size();
  }
}
