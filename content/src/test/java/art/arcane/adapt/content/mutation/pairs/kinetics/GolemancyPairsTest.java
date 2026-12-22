package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MemoryData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Kinetics leading Golemancy: Lance Rally, Bulwark Call and Golem Catapult. */
class GolemancyPairsTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;
  private MockedStatic<GolemancyRuntime> runtime;
  private final List<GolemHandle> golems = new ArrayList<>();
  private final GolemBrain brain = mock(GolemBrain.class);

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "golemancy", SkillGolemancy.class);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(k.bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.brain(any(EntityRef.class))).thenReturn(Optional.of(brain));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
  }

  @AfterEach
  void stop() {
    runtime.close();
    k.close();
  }

  @Test
  void lanceRallySendsGolemsAtTheTargetWithPartOfTheSpeedBonus() {
    k.learn(AbilitySlot.FIRST, 1, LanceRally.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    MobRef golem = golem(3D, 0.5D);
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    run(0.3D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    k.bench.advance(1);
    EntityDamageByEntityEvent golemHit = k.bench.adapt.post(new EntityDamageByEntityEvent(zombie, golem, golem,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));

    verify(brain).command(eq(zombie), anyLong());
    assertThat(golemHit.damage()).isGreaterThan(10D);
  }

  @Test
  void lanceRallyNeedsARun() {
    k.learn(AbilitySlot.FIRST, 1, LanceRally.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    golem(3D, 0.5D);
    FakeLiving zombie = k.zombie(0.5D, 2.5D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    k.bench.advance(1);

    verify(brain, never()).command(any(EntityRef.class), anyLong());
  }

  @Test
  void lanceRallyReachGrowsWithTheLevel() {
    k.learn(AbilitySlot.FIRST, 3, LanceRally.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    golem(14D, 0.5D);
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    run(0.3D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    k.bench.advance(1);

    verify(brain).command(eq(zombie), anyLong());
  }

  @Test
  void lanceRallyLevelOneDoesNotReachFarGolems() {
    k.learn(AbilitySlot.FIRST, 1, LanceRally.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    golem(14D, 0.5D);
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    run(0.3D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    k.bench.advance(1);

    verify(brain, never()).command(any(EntityRef.class), anyLong());
  }

  @Test
  void bulwarkCallTurnsHostilesNearAGolemOntoIt() {
    k.learn(AbilitySlot.SECOND, 1, BulwarkCall.class);
    k.holdMace();
    MobRef golem = golem(5D, 0.5D);
    FakeLiving zombie = k.zombie(1.5D, 2.5D);
    FakeLiving bystander = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(targetOf(bystander)).isSameAs(golem);
  }

  @Test
  void bulwarkCallReachGrowsWithTheLevel() {
    k.learn(AbilitySlot.SECOND, 1, BulwarkCall.class);
    k.holdMace();
    MobRef golem = golem(9D, 0.5D);
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    FakeLiving far = k.zombie(1.5D, 3.5D);
    k.smash(zombie, 4F);
    assertThat(targetOf(far)).isNotSameAs(golem);
  }

  @Test
  void bulwarkCallLevelThreeReachesTenBlocks() {
    k.learn(AbilitySlot.SECOND, 3, BulwarkCall.class);
    k.holdMace();
    MobRef golem = golem(9D, 0.5D);
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    FakeLiving far = k.zombie(1.5D, 3.5D);

    k.smash(zombie, 4F);

    assertThat(targetOf(far)).isSameAs(golem);
  }

  @Test
  void bulwarkCallNeedsAGolem() {
    k.learn(AbilitySlot.SECOND, 1, BulwarkCall.class);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(targetOf(zombie)).isSameAs(k.bench.player);
  }

  @Test
  void bulwarkCallGolemTakesLessDamageWhileItHolds() {
    k.learn(AbilitySlot.SECOND, 1, BulwarkCall.class);
    k.holdMace();
    MobRef golem = golem(3D, 0.5D);
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);
    EntityDamageByEntityEvent hit = k.bench.adapt.post(new EntityDamageByEntityEvent(golem, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
    k.bench.advance(100);
    EntityDamageByEntityEvent late = k.bench.adapt.post(new EntityDamageByEntityEvent(golem, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isCloseTo(8D, within(1.0E-9D));
    assertThat(late.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void bulwarkCallEachGolemCallsOnceEveryTenSeconds() {
    k.learn(AbilitySlot.SECOND, 1, BulwarkCall.class);
    k.holdMace();
    MobRef golem = golem(3D, 0.5D);
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);
    k.bench.advance(100);
    k.smash(zombie, 4F);
    assertThat(takesFor(golem, zombie)).isCloseTo(10D, within(1.0E-9D));

    k.bench.advance(120);
    k.smash(zombie, 4F);
    assertThat(takesFor(golem, zombie)).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void bulwarkCallAlsoAnswersARunningSpearHit() {
    k.learn(AbilitySlot.SECOND, 1, BulwarkCall.class);
    k.holdSpear();
    MobRef golem = golem(5D, 0.5D);
    FakeLiving zombie = k.zombie(1.5D, 2.5D);
    run(0.3D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    k.bench.advance(1);

    assertThat(targetOf(zombie)).isSameAs(golem);
  }

  @Test
  void bulwarkCallLeavesBossesAlone() {
    k.learn(AbilitySlot.SECOND, 1, BulwarkCall.class);
    k.holdMace();
    golem(5D, 0.5D);
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    FakeLiving boss = k.zombie(1.5D, 2.5D);
    boss.trait(EntityTrait.BOSS);

    k.smash(zombie, 4F);

    assertThat(targetOf(boss)).isSameAs(k.bench.player);
  }

  private LivingRef targetOf(FakeLiving mob) {
    EntityTargetEvent e = k.bench.adapt.post(new EntityTargetEvent(mob, k.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
    return e.target();
  }

  private double takesFor(MobRef golem, FakeLiving attacker) {
    return k.bench.adapt.post(new EntityDamageByEntityEvent(golem, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY)).damage();
  }

  @Test
  void golemCatapultThrowsAGolemThatLandsOnTheNearestCreature() {
    k.learn(AbilitySlot.THIRD, 1, GolemCatapult.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    MobRef golem = golem(2D, 0.5D);
    FakeLiving zombie = k.zombie(3.5D, 0.5D);

    k.smash(zombie, 4F);
    double afterSmash = zombie.damageTaken();
    k.bench.advance(20);

    verify(golem).setVelocity(any(Vec3.class));
    assertThat(zombie.damageTaken() - afterSmash).isGreaterThanOrEqualTo(6D - 1.0E-9D);
  }

  @Test
  void golemCatapultNeedsWindburst() {
    k.learn(AbilitySlot.THIRD, 1, GolemCatapult.class);
    k.holdMace();
    MobRef golem = golem(2D, 0.5D);
    FakeLiving zombie = k.zombie(3.5D, 0.5D);

    k.smash(zombie, 4F);

    verify(golem, never()).setVelocity(any(Vec3.class));
  }

  @Test
  void golemCatapultLevelTwoThrowsTwoGolems() {
    k.learn(AbilitySlot.THIRD, 2, GolemCatapult.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    MobRef first = golem(2D, 0.5D);
    MobRef second = golem(2D, 1.5D);
    FakeLiving zombie = k.zombie(3.5D, 0.5D);

    k.smash(zombie, 4F);

    verify(first).setVelocity(any(Vec3.class));
    verify(second).setVelocity(any(Vec3.class));
  }

  private MobRef golem(double x, double z) {
    MobRef body = mock(MobRef.class);
    UUID id = UUID.randomUUID();
    when(body.uuid()).thenReturn(id);
    when(body.type()).thenReturn(Id.minecraft("iron_golem"));
    when(body.isValid()).thenReturn(true);
    when(body.data()).thenReturn(new MemoryData());
    when(body.location()).thenReturn(new Loc(k.bench.world, x, Y, z));
    when(body.world()).thenReturn(k.bench.world);
    when(body.velocity()).thenReturn(new Vec3(0D, 0D, 0D));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(k.bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(mock(GolemState.class));
    golems.add(handle);
    return body;
  }

  private void run(double step) {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(step, 0D, 0D)));
  }
}
