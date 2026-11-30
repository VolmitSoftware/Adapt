package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BastionRallyTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBlocking.class;
  }

  @Override
  String partner() {
    return "blocking";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void holdingTheStanceHealsNearbyGolemsAndCutsTheirKnockback() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setHealth(50D);
    stance();

    rally.pulse(bench.player);
    bench.advance(2);
    EntityKnockbackEvent knock = bench.adapt.post(new EntityKnockbackEvent(golem.mob(), EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(1D, 0D, 0D)));

    assertThat(golem.mob().health()).isGreaterThan(50D);
    assertThat(knock.knockback().x()).isCloseTo(0.85D, within(1.0E-9D));
  }

  @Test
  void withoutTheStanceNothingChanges() {
    learn(3);
    BastionRally rally = handler(BastionRally.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setHealth(50D);

    rally.pulse(bench.player);
    bench.advance(2);
    EntityKnockbackEvent knock = bench.adapt.post(new EntityKnockbackEvent(golem.mob(), EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(1D, 0D, 0D)));

    assertThat(golem.mob().health()).isEqualTo(50D);
    assertThat(knock.knockback().x()).isEqualTo(1D);
  }

  private void stance() {
    rig.learn("blocking", LivingWall.class, 1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setBlocking(true);
    bench.player.setSneaking(true);
  }
}
