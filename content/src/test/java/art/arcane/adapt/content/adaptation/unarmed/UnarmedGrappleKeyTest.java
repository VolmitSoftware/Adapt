package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** On a modded server the grapple key grabs on press, holds while down and throws on release. */
class UnarmedGrappleKeyTest {
  private static final String HURLED = "unarmed.grapple.hurled-mobs";

  @TempDir
  Path data;

  private final Holds holds = new Holds();
  private FakeBindings keys;
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    keys = FakeBindings.install();
    AdaptPorts.install(HoldPort.class, holds);
    platform = TestPlatform.builder(data).build();
    player = platform.player("Grappler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    profile.getData().getSkillLine("unarmed").setAdaptation(registry.getAdaptation(UnarmedGrapple.ID), 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    FakeBindings.uninstall();
    AdaptPorts.uninstall(HoldPort.class);
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void onlyTheCarriedMobIsBlockedUntilItsThrowClearsTheHolder() {
    AdaptPorts.uninstall(HoldPort.class);
    FakeLiving held = zombie(2.5D);
    FakeLiving other = zombie(2.5D, 2.5D);
    press();
    assertThat(retaliate(held).isCancelled()).isTrue();
    assertThat(retaliate(other).isCancelled()).isFalse();
    release();
    assertThat(retaliate(held).isCancelled()).isTrue();
    assertThat(retaliate(other).isCancelled()).isFalse();
    platform.scheduler().advance(3);
    assertThat(retaliate(held).isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent retaliate(FakeLiving attacker) {
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, null);
    adapt.post(hit);
    return hit;
  }

  @Test
  void withoutNativeHoldsTheCreatureFollowsTheHandsUntilRelease() {
    AdaptPorts.uninstall(HoldPort.class);
    FakeLiving mob = zombie(2.5D);
    press();

    assertThat(mob.velocity().y()).isPositive();
    assertThat(mob.velocity().z()).isNegative();
    player.teleport(player.location().add(0, 0, 2).withRotation(-90F, 0F), TeleportCause.PLUGIN);
    platform.scheduler().advance(2);
    assertThat(mob.velocity().x()).isPositive();
    assertThat(mob.velocity().z()).isCloseTo(0D, org.assertj.core.data.Offset.offset(1E-6D));

    release();
    assertThat(mob.velocity().x()).isGreaterThan(0.8D);
    assertThat(profile.getData().getStat(HURLED)).isEqualTo(1D);
    mob.setVelocity(Vec3.ZERO);
    platform.scheduler().advance(3);
    assertThat(mob.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aLostGripCannotMoveOrHurlTheCreatureLater() {
    AdaptPorts.uninstall(HoldPort.class);
    FakeLiving mob = zombie(2.5D);
    press();
    player.teleport(player.location().add(20, 0, 0), TeleportCause.PLUGIN);
    mob.setVelocity(Vec3.ZERO);
    platform.scheduler().advance(2);
    player.teleport(player.location().add(-20, 0, 0), TeleportCause.PLUGIN);
    release();
    assertThat(mob.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(profile.getData().getStat(HURLED)).isZero();
  }

  @Test
  void pressGrabsTheCreatureInReachAndHoldsItWhileDown() {
    FakeLiving zombie = zombie(2.5D);

    press();

    assertThat(holds.begun).hasSize(1);
    assertThat(holds.begun.get(0).target).isSameAs(zombie);
    assertThat(holds.begun.get(0).active()).isTrue();
    assertThat(profile.getData().getStat(HURLED)).isZero();
  }

  @Test
  void releaseThrowsWhereThePlayerLooks() {
    zombie(2.5D);
    press();
    float hunger = player.exhaustion();

    release();

    FakeHold hold = holds.begun.get(0);
    assertThat(hold.active()).isFalse();
    assertThat(hold.thrown).isNotNull();
    assertThat(hold.thrown.z()).isGreaterThan(0D);
    assertThat(profile.getData().getStat(HURLED)).isEqualTo(1D);
    assertThat(player.exhaustion()).isGreaterThan(hunger);
  }

  @Test
  void pressWithNothingInReachSpendsNoCooldown() {
    zombie(6.5D);

    press();
    release();

    assertThat(holds.begun).isEmpty();
    player.teleport(player.location().withPosition(new Vec3(0.5D, 61D, 4.5D)), TeleportCause.PLUGIN);
    press();
    assertThat(holds.begun).hasSize(1);
  }

  @Test
  void theCooldownAfterAThrowBlocksTheNextGrab() {
    zombie(2.5D);
    press();
    release();

    press();

    assertThat(holds.begun).hasSize(1);
  }

  @Test
  void releaseAfterTheHoldTimedOutThrowsNothing() {
    zombie(2.5D);
    press();
    holds.begun.get(0).end(HoldEnd.Reason.TIMED_OUT);
    platform.scheduler().advance(1);

    release();

    assertThat(holds.begun.get(0).thrown).isNull();
    assertThat(profile.getData().getStat(HURLED)).isZero();
  }

  @Test
  void aHoldThatTimedOutStartsTheCooldown() {
    zombie(2.5D);
    press();
    holds.begun.get(0).end(HoldEnd.Reason.TIMED_OUT);
    platform.scheduler().advance(1);
    release();

    press();

    assertThat(holds.begun).hasSize(1);
  }

  @Test
  void aHoldTheTargetBrokeFreeOfStartsTheCooldown() {
    zombie(2.5D);
    press();
    holds.begun.get(0).end(HoldEnd.Reason.BROKE_FREE);
    platform.scheduler().advance(1);
    release();

    press();

    assertThat(holds.begun).hasSize(1);
  }

  @Test
  void sneakPunchAndUnsneakLeaveAKeyedPlayerAlone() {
    FakeLiving zombie = zombie(2.5D);
    player.setSneaking(true);
    adapt.post(punch(zombie));
    platform.scheduler().advance(1);
    assertThat(holds.begun).isEmpty();

    press();
    adapt.post(new PlayerToggleSneakEvent(player, false));
    platform.scheduler().advance(1);

    assertThat(holds.begun.get(0).active()).isTrue();
  }

  @Test
  void aMasterworkedThrowCostsTheSameExhaustionAsAMaxLevelThrow() {
    FakePlayer master = masterworkedGrappler();
    learnMax(profile);
    zombie(0.5D, 2.5D);
    zombie(20.5D, 2.5D);

    float plain = throwOnce(player);
    float masterworked = throwOnce(master);

    assertThat(plain).isPositive();
    assertThat(masterworked).isEqualTo(plain);
  }

  @Test
  void aMasterworkedThrowStillLandsWithAShockwave() {
    FakePlayer master = masterworkedGrappler();
    learnMax(profile);
    FakeLiving plainThrown = zombie(0.5D, 2.5D);
    FakeLiving plainBystander = zombie(1.5D, 2.5D);
    FakeLiving masterThrown = zombie(20.5D, 2.5D);
    FakeLiving masterBystander = zombie(21.5D, 2.5D);

    throwOnce(player);
    throwOnce(master);
    land(0, plainThrown);
    land(1, masterThrown);

    assertThat(plainBystander.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(masterBystander.velocity().x()).isPositive();
  }

  private FakePlayer masterworkedGrappler() {
    FakePlayer master = platform.player("Master", 20.5D, 61D, 0.5D);
    AdaptPlayer masterProfile = adapt.join(master);
    learnMax(masterProfile);
    PlayerProfile owner = AdaptApi.players().require(master);
    owner.skill(SkillUnarmed.ID).setLevel(100);
    assertThat(owner.masterwork(SkillUnarmed.ID).succeeded()).isTrue();
    return master;
  }

  private void learnMax(AdaptPlayer target) {
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    Adaptation<?> grapple = registry.getAdaptation(UnarmedGrapple.ID);
    target.getData().getSkillLine("unarmed").setAdaptation(grapple, grapple.getMaxLevel());
  }

  private float throwOnce(FakePlayer thrower) {
    thrower.setExhaustion(0F);
    press(thrower);
    release(thrower);
    return thrower.exhaustion();
  }

  private void land(int hold, FakeLiving thrown) {
    FakeHold thrownHold = holds.begun.get(hold);
    thrownHold.spec.onImpact().accept(new HoldImpact(thrownHold, thrown, thrown.location(), 1D, null));
    platform.scheduler().advance(2);
  }

  private void press() {
    press(player);
  }

  private void press(FakePlayer presser) {
    keys.press(presser, UnarmedDeclarations.GRAPPLE);
    platform.scheduler().advance(1);
  }

  private void release() {
    release(player);
  }

  private void release(FakePlayer presser) {
    keys.release(presser, UnarmedDeclarations.GRAPPLE);
    platform.scheduler().advance(2);
  }

  private FakeLiving zombie(double z) {
    return zombie(0.5D, z);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, z)));
    zombie.trait(EntityTrait.MONSTER);
    return zombie;
  }

  private EntityDamageByEntityEvent punch(FakeLiving victim) {
    return new EntityDamageByEntityEvent(victim, player, player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"),
        1D, false, null);
  }

  /** A modded server's holds: every begin succeeds and ends only when released, dropped or ended by the test. */
  private static final class Holds implements HoldPort {
    private final List<FakeHold> begun = new ArrayList<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public Optional<Hold> begin(EntityRef holder, EntityRef target, HoldSpec spec) {
      FakeHold hold = new FakeHold(holder, target, spec);
      begun.add(hold);
      return Optional.of(hold);
    }
  }

  private static final class FakeHold implements Hold {
    private final EntityRef holder;
    private final EntityRef target;
    private final HoldSpec spec;
    private boolean active = true;
    private Vec3 thrown;

    private FakeHold(EntityRef holder, EntityRef target, HoldSpec spec) {
      this.holder = holder;
      this.target = target;
      this.spec = spec;
    }

    void end(HoldEnd.Reason reason) {
      active = false;
      if (spec.onEnd() != null) {
        spec.onEnd().accept(new HoldEnd(this, reason, thrown));
      }
    }

    @Override
    public EntityRef holder() {
      return holder;
    }

    @Override
    public Optional<EntityRef> target() {
      return Optional.of(target);
    }

    @Override
    public double mass() {
      return 10D;
    }

    @Override
    public int heldTicks() {
      return 0;
    }

    @Override
    public boolean active() {
      return active;
    }

    @Override
    public void release(Vec3 throwVelocity) {
      thrown = throwVelocity;
      end(HoldEnd.Reason.THROWN);
    }

    @Override
    public void drop() {
      end(HoldEnd.Reason.DROPPED);
    }
  }
}
