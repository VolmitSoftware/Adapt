package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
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
  void whereKernelsRunTheBounceStillLendsItsArcToAMaceSmash() {
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }
    });
    try {
      learn(3);
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
      bench.player.moveTo(new Loc(bench.world, 0.6D, 61D, 0.5D));
      bench.player.setFallDistance(8F);
      assertThat(land().isCancelled()).isTrue();
      bench.player.setFallDistance(0F);

      bench.adapt.post(new EntityAttemptSmashAttackEvent(bench.player, golem.mob(), FakeItem.of("mace"), false, UseResult.DEFAULT));

      assertThat(bench.player.fallDistance()).isPositive();
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
  }

  @Test
  void landingRightBesideYourGolemBounces() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    double edge = golem.mob().width() * 0.5D;
    bench.player.moveTo(new Loc(bench.world, 0.5D + edge + 1.4D, 61D, 0.5D));
    bench.player.setFallDistance(8F);

    EntityDamageEvent fall = land();

    assertThat(fall.isCancelled()).as("a landing 1.4 blocks past the golem's edge no longer has to be on top of it").isTrue();
    assertThat(bench.player.velocity().y()).isPositive();
  }

  @Test
  void landingThreeBlocksPastTheEdgeHurtsAsUsual() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    double edge = golem.mob().width() * 0.5D;
    bench.player.moveTo(new Loc(bench.world, 0.5D + edge + 3D, 61D, 0.5D));
    bench.player.setFallDistance(8F);

    assertThat(land().isCancelled()).isFalse();
  }

  @Test
  void sneakingBesideYourGolemHurtsAsUsual() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    bench.player.moveTo(new Loc(bench.world, 1.5D, 61D, 0.5D));
    bench.player.setSneaking(true);
    bench.player.setFallDistance(8F);

    assertThat(land().isCancelled()).isFalse();
  }

  @Test
  void anotherPlayersGolemIsNoSpringboard() {
    learn(3);
    rig.golem(bench.platform.player("Stranger", 10.5D, 61D, 10.5D), GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 0.5D);
    bench.player.moveTo(new Loc(bench.world, 1.5D, 61D, 0.5D));
    bench.player.setFallDistance(8F);

    assertThat(land().isCancelled()).isFalse();
  }

  private EntityDamageEvent land() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 5D, FinalDamage.IDENTITY));
  }
}
