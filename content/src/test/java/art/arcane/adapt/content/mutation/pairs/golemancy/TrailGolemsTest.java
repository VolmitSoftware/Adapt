package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.testkit.FakeLiving;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TrailGolemsTest extends GolemAbilityTest {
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
    return AbilitySlot.FIRST;
  }

  @Test
  void aMobWoundedIntoATrailIsChasedByYourGuardian() {
    learn(1);
    assertThat(handler(TrailGolems.class)).isNotNull();
    rig.learn("hunter", StalkersTrail.class, 1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 5.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 12D, false);
    bench.advance(2);

    verify(rig.brain).command(any(EntityRef.class), anyLong());
  }

  @Test
  void aLightHitStartsNoChase() {
    learn(3);
    rig.learn("hunter", StalkersTrail.class, 1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 5.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(2);

    verify(rig.brain, never()).command(any(EntityRef.class), anyLong());
  }
}
