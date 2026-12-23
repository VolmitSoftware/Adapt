package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemFormation;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BastionRallyTest extends GolemAbilityTest {
  /** A ring slot three blocks to the owner's west, whoever asks. */
  private final GolemFormation.Formation ring = (GolemHandle handle, Loc ownerAt) -> ownerAt.add(-3D, 0D, 0D);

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

  @BeforeEach
  void formation() {
    GolemFormation.register(ring);
  }

  @AfterEach
  void unform() {
    GolemFormation.unregister(ring);
  }

  private void stance() {
    rig.learn("blocking", LivingWall.class, 1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setBlocking(true);
    bench.player.setSneaking(true);
  }

  private void lower() {
    bench.player.setBlocking(false);
    bench.player.setSneaking(false);
  }

  /** A guardian whose handle remembers the mode it is set to. */
  private GolemRig.Golem golem(double x, double z) {
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, x, z);
    when(golem.state().cores()).thenReturn(List.of(GolemCoreType.GUARDIAN));
    when(golem.handle().mode()).thenAnswer((InvocationOnMock call) -> golem.state().mode());
    doAnswer((InvocationOnMock call) -> {
      when(golem.state().mode()).thenReturn(call.getArgument(0));
      return null;
    }).when(golem.handle()).setMode(any(GolemMode.class));
    return golem;
  }

  @Test
  void theStanceDrawsGolemsInRangeToFollowAndLeavesFarOnesAlone() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    GolemRig.Golem near = golem(20.5D, 0.5D);
    GolemRig.Golem far = golem(40.5D, 0.5D);
    stance();

    rally.pulse(bench.player);

    verify(near.handle()).setMode(GolemMode.FOLLOW);
    assertThat(far.state().mode()).isNotEqualTo(GolemMode.FOLLOW);
  }

  @Test
  void aGolemStillWalkingInAlreadyTakesReducedDamage() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    GolemRig.Golem golem = golem(20.5D, 0.5D);
    stance();
    rally.pulse(bench.player);

    assertThat(rig.hit(golem.mob(), mob("zombie", 22.5D, 0.5D), 10D).damage()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void loweringTheShieldEndsTheReduction() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    GolemRig.Golem golem = golem(3.5D, 0.5D);
    stance();
    rally.pulse(bench.player);
    lower();

    assertThat(rig.hit(golem.mob(), mob("zombie", 5.5D, 0.5D), 10D).damage()).isEqualTo(10D);
  }

  @Test
  void aLevelChangeScalesTheReductionAndTheRadius() {
    learn(3);
    BastionRally rally = handler(BastionRally.class);
    GolemRig.Golem golem = golem(44.5D, 0.5D);
    stance();
    rally.pulse(bench.player);

    assertThat(rig.hit(golem.mob(), mob("zombie", 46.5D, 0.5D), 10D).damage()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void rallyingGolemsHealAndIgnoreKnockback() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    rally.getConfig().regenByLevel = new double[]{1.0E6D, 1.0E6D, 1.0E6D};
    GolemRig.Golem golem = golem(3.5D, 0.5D);
    golem.mob().setHealth(50D);
    stance();
    rally.pulse(bench.player);
    long now = AdaptApi.clock().millis();
    while (AdaptApi.clock().millis() <= now) {
      Thread.onSpinWait();
    }

    rally.pulse(bench.player);
    bench.advance(2);
    EntityKnockbackEvent knock = bench.adapt.post(new EntityKnockbackEvent(golem.mob(), EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(1D, 0D, 0D)));

    assertThat(golem.mob().health()).isGreaterThan(50D);
    assertThat(knock.knockback().x()).isZero();
  }

  @Test
  void withoutTheStanceNothingChanges() {
    learn(3);
    BastionRally rally = handler(BastionRally.class);
    GolemRig.Golem golem = golem(3.5D, 0.5D);
    golem.mob().setHealth(50D);

    rally.pulse(bench.player);
    bench.advance(2);
    EntityKnockbackEvent knock = bench.adapt.post(new EntityKnockbackEvent(golem.mob(), EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(1D, 0D, 0D)));

    assertThat(golem.mob().health()).isEqualTo(50D);
    assertThat(knock.knockback().x()).isEqualTo(1D);
  }

  @Test
  void aGolemInTheRingBashesOutwardWhenTheShieldComesDown() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    golem(-2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 2.5D, 0.5D);
    stance();
    rally.pulse(bench.player);
    lower();
    List<AdaptEffectEvent> cues = watchCues();

    rally.pulse(bench.player);

    assertThat(zombie.health()).isCloseTo(10D, within(1.0E-9D));
    assertThat(zombie.velocity().x()).isPositive();
    assertThat(named(cues, GolemancyDeclarations.CUE_BASTION_BASH)).hasSize(1);
  }

  @Test
  void onlyGolemsInTheRingBash() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    golem(-2.5D, 0.5D);
    GolemRig.Golem walking = golem(3.5D, 0.5D);
    walking.mob().setAttributeBase(Attributes.ATTACK_DAMAGE, 30D);
    FakeLiving zombie = mob("zombie", 2.5D, 0.5D);
    stance();
    rally.pulse(bench.player);
    lower();

    rally.pulse(bench.player);

    assertThat(zombie.health()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void withoutAFormationTheGolemsStandingByYouBash() {
    GolemFormation.unregister(ring);
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    golem(-3.5D, 0.5D);
    golem(3.5D, 12.5D);
    FakeLiving zombie = mob("zombie", 2.5D, 0.5D);
    stance();
    rally.pulse(bench.player);
    lower();
    List<AdaptEffectEvent> cues = watchCues();

    rally.pulse(bench.player);

    assertThat(zombie.health()).isCloseTo(10D, within(1.0E-9D));
    assertThat(named(cues, GolemancyDeclarations.CUE_BASTION_BASH)).hasSize(1);
  }

  @Test
  void aSecondBashWithinTheCooldownDoesNothing() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    golem(-2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 2.5D, 0.5D);
    stance();
    rally.pulse(bench.player);
    lower();
    rally.pulse(bench.player);
    zombie.setHealth(20D);
    stance();
    rally.pulse(bench.player);
    lower();

    rally.pulse(bench.player);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aRalliedGolemHoldsOneBraceForTheWholeStanceAndPlantsOnce() {
    learn(1);
    BastionRally rally = handler(BastionRally.class);
    GolemRig.Golem golem = golem(3.5D, 0.5D);
    mob("zombie", 6.5D, 0.5D);
    stance();
    List<AdaptEffectEvent> cues = watchCues();

    rally.pulse(bench.player);
    rally.pulse(bench.player);
    rally.pulse(bench.player);
    bench.advance(2);

    assertThat(named(cues, GolemancyDeclarations.CUE_BASTION_BRACE)).singleElement().satisfies((AdaptEffectEvent brace) -> {
      assertThat(brace.entity()).isSameAs(golem.mob());
      assertThat(brace.args().vector("facing", null).x()).isGreaterThan(0.9D);
    });
    assertThat(named(cues, GolemancyDeclarations.CUE_BASTION_PLANT)).hasSize(1);
  }
}
