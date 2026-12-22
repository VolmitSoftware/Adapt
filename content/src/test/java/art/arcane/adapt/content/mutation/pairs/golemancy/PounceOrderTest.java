package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Golemancy leading Agility, second ability: Pounce Order sends the escort leaping onto what you dash at. */
class PounceOrderTest extends GolemAbilityTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAgility.class;
  }

  @Override
  String partner() {
    return "agility";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  private PounceOrder ready(int level) {
    learn(level);
    bench.upgrade("agility", Skyrunner.class, 1);
    return handler(PounceOrder.class);
  }

  /** Lands a dash at whatever the player looks at and runs the crouch, the leap and the landing. */
  private void dashAt(PounceOrder pounce) {
    pounce.dashed(bench.player);
    bench.advance(10);
  }

  @Test
  void aSkyrunnerDashAtAZombieWithinSixteenBlocksLaunchesEveryGolemOffCooldown() {
    ready(1);
    FakeLiving zombie = mob("zombie", 0.5D, 15.5D);
    GolemRig.Golem left = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 2.5D);
    GolemRig.Golem right = rig.golem(GolemBody.COPPER, GolemCoreType.GUARDIAN, -0.5D, 2.5D);
    List<AdaptEffectEvent> cues = watchCues();

    sprintJump();
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.advance(3);

    assertThat(left.mob().velocity().y()).isPositive();
    assertThat(right.mob().velocity().y()).isPositive();
    assertThat(left.mob().velocity().z()).isPositive();
    assertThat(left.mob().target()).isSameAs(zombie);
    verify(rig.brain, atLeastOnce()).command(eq(zombie), anyLong());
    assertThat(named(cues, GolemancyDeclarations.CUE_POUNCE_ORDER)).isNotEmpty();
  }

  @Test
  void theLandingHitsFiftyPercentHarderAtLevelOneAndSeventyFiveAtLevelTwo() {
    PounceOrder pounce = ready(1);
    FakeLiving zombie = mob("zombie", 0.5D, 8.5D);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 6.5D);
    FakeLiving bystander = mob("skeleton", 1.8D, 6.5D);

    dashAt(pounce);

    assertThat(zombie.health()).isCloseTo(20D - 15D, within(1.0E-6D));
    assertThat(bystander.health()).isCloseTo(20D - 7.5D, within(1.0E-6D));
    assertThat(bystander.effect(SLOWNESS)).isNotNull();
    assertThat(bystander.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(bystander.effect(SLOWNESS).durationTicks()).isEqualTo(20);

    bench.kit.learn("golemancy", "agility", AbilitySlot.SECOND, 2);
    FakeLiving second = mob("zombie", 0.5D, 8.5D);
    zombie.setHealth(0D);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 6.5D);
    dashAt(pounce);

    assertThat(second.health()).isCloseTo(20D - 17.5D, within(1.0E-6D));
  }

  @Test
  void aDashAtAPlayerSendsNoGolem() {
    PounceOrder pounce = ready(3);
    FakePlayer other = bench.platform.player("Other", 0.5D, SignatureBench.Y, 8.5D);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 6.5D);
    double health = other.health();

    dashAt(pounce);

    assertThat(golem.mob().velocity()).isEqualTo(Vec3.ZERO);
    assertThat(other.health()).isEqualTo(health);
    verify(rig.brain, never()).command(eq(other), anyLong());
  }

  @Test
  void aGolemOnItsCooldownDoesNotLeapAgain() {
    PounceOrder pounce = ready(1);
    mob("zombie", 0.5D, 10.5D);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 3.5D);
    dashAt(pounce);
    assertThat(golem.mob().velocity().y()).isPositive();

    golem.mob().setVelocity(Vec3.ZERO);
    dashAt(pounce);

    assertThat(golem.mob().velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theLandingSplashNeverHurtsTheOwnersPetsOrGolems() {
    PounceOrder pounce = ready(3);
    FakeLiving zombie = mob("zombie", 0.5D, 8.5D);
    GolemRig.Golem striker = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 6.5D);
    GolemRig.Golem beside = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 1.5D, 7.5D);
    FakeLiving wolf = mob("wolf", -0.5D, 7.0D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());

    dashAt(pounce);

    assertThat(zombie.health()).isLessThan(20D);
    assertThat(wolf.health()).isEqualTo(20D);
    assertThat(wolf.effect(SLOWNESS)).isNull();
    assertThat(striker.mob().health()).isEqualTo(100D);
    assertThat(beside.mob().health()).isEqualTo(100D);
  }

  private void sprintJump() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    move();
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }
}
