package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.internal.LevelGate;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.platform.PlatformLog;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.ManualScheduler;
import art.arcane.adapt.testkit.MockedEngine;
import art.arcane.adapt.testkit.RuntimeSpy;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/** Flies seeking arrows tick by tick against mobs and counts the hits each pass lands. */
class HeartseekerChainTest {
  private static final int FLIGHT_TICKS = 400;

  @TempDir
  Path dataDirectory;

  private final AtomicLong clock = new AtomicLong(1_000_000_000L);
  private final Map<UUID, Integer> hits = new HashMap<>();
  private final List<UUID> hitOrder = new ArrayList<>();
  private final List<Vec3> hitPoints = new ArrayList<>();
  private final List<Vec3> flown = new ArrayList<>();
  private final Map<UUID, Integer> immunity = new HashMap<>();
  private final Map<UUID, Set<UUID>> pierced = new HashMap<>();
  private AdaptCore previousCore;
  private PlatformLog previousLog;
  private TestPlatform platform;
  private MockedEngine engine;
  private RangedHeartseeker adaptation;
  private FakeWorld world;
  private FakePlayer owner;
  private AdaptationHost host;

  @BeforeEach
  void installPlatform() {
    previousCore = AdaptCore.current();
    previousLog = AdaptEnvironment.log();
    AdaptEnvironment.install(previousLog, () -> dataDirectory);
    ViewerHost viewers = mock(ViewerHost.class);
    doReturn(true).when(viewers).canSee(any(), any());
    platform = TestPlatform.builder(dataDirectory).viewers(viewers).build();
    engine = new MockedEngine(TestCores.install(platform.platform()));
    adaptation = engine.adaptation(engine.skill(SkillRanged::new), () -> new RangedHeartseeker(clock::get));
    adaptation.getConfig().ignorePassiveMobs = false;
    host = RuntimeSpy.install(adaptation, adaptation);
    doReturn(3).when(host).activeLevel(any(), any(LevelGate.class), any(), any(), any(), anyBoolean());
    doAnswer(call -> call.<PlayerPreference<?>>getArgument(1).defaultValue()).when(host).preference(any(), any());
    doReturn(true).when(host).allows(any(), any(), any(), any());
    doReturn(false).when(host).isProtectedFriendly(any(), any());
    doReturn(false).when(host).isProtectedFriendlyOwned(any(), any());
    doNothing().when(host).addStat(any(PlayerRef.class), anyString(), anyDouble());
    doNothing().when(host).xp(any(), any(), anyDouble(), any(), anyBoolean());
    world = platform.world();
    owner = platform.player("Archer", 0.5D, 64D, 0.5D);
  }

  @AfterEach
  void restoreCore() {
    AdaptPorts.uninstall(BoltPort.class);
    if (engine != null) {
      engine.close();
    }
    AdaptEnvironment.install(previousLog, () -> null);
    TestCores.use(previousCore);
  }

  @Test
  void piercedArrowDetachesAndSeeksTheNextMobAfterEachHit() throws ReflectiveOperationException {
    FakeLiving first = mob(12D, 0.5D);
    FakeLiving second = mob(15D, 4.5D);
    FakeLiving third = mob(12D, -4D);

    fly(first, 2);

    assertThat(hitOrder).hasSize(3);
    assertThat(hitOrder.getFirst()).isEqualTo(first.uuid());
    assertThat(new HashSet<>(hitOrder)).containsExactlyInAnyOrder(first.uuid(), second.uuid(), third.uuid());
  }

  @Test
  void aLoneMobIsCircledAndStruckOncePerPassPlusTheFirstHit() throws ReflectiveOperationException {
    FakeLiving lone = mob(12D, 0.5D);

    fly(lone, 3);

    assertThat(hits.get(lone.uuid())).isEqualTo(4);
  }

  @Test
  void lockedShotFliesAsTheFiredArrowAndNeverAsAStandIn() throws ReflectiveOperationException {
    AtomicInteger adopted = new AtomicInteger();
    AdaptPorts.install(BoltPort.class, new BoltPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Bolt> adopt(ProjectileRef projectile, BoltSpec spec) {
        adopted.incrementAndGet();
        return Optional.empty();
      }

      @Override
      public Optional<Bolt> fire(EntityRef shooter, Loc from, Vec3 velocity, BoltSpec spec) {
        adopted.incrementAndGet();
        return Optional.empty();
      }
    });
    FakeLiving target = mob(12D, 0.5D);
    putLock(target);
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(world, 1D, 65.5D, 0.5D)));
    arrow.setShooter(owner);
    arrow.setVelocity(new Vec3(3D, 0D, 0D));
    FakeItem bow = new FakeItem(Id.minecraft("bow"), 1);

    adaptation.on(new EntityShootBowEvent(owner, bow, new FakeItem(Id.minecraft("arrow"), 1), arrow, Hand.MAIN_HAND,
        1F, true));

    assertThat(adopted).hasValue(0);
    assertThat(arrow.isValid()).isTrue();
    assertThat(RangedHeartseeker.isSeekingProjectile(arrow)).isTrue();
  }

  @Test
  void thePreviewPredictsTheChainTheArrowFlies() throws ReflectiveOperationException {
    FakeLiving first = mob(12D, 0.5D);
    FakeLiving second = mob(15D, 4.5D);
    FakeLiving third = mob(12D, -4D);
    List<HeartseekerPath.Mark> marks = new ArrayList<>();
    for (FakeLiving living : List.of(first, second, third)) {
      marks.add(new HeartseekerPath.Mark(living.uuid(), living.boundingBox(), living.maxNoDamageTicks()));
    }
    HeartseekerPath.Path predicted = HeartseekerPath.predict(adaptation.previewSettings(3),
        new Vec3(1D, 65.5D, 0.5D), new Vec3(1.5D, 0D, 0D), first.uuid(), marks);

    fly(first, 3, true);

    assertThat(predicted.hits()).hasSameSizeAs(hitPoints).hasSize(4);
    for (int index = 0; index < hitPoints.size(); index++) {
      assertThat(predicted.hits().get(index).distance(hitPoints.get(index))).isLessThan(0.5D);
    }
    for (Vec3 point : predicted.points()) {
      assertThat(distanceToFlight(point)).isLessThan(0.5D);
    }
  }

  @Test
  void aMasterworkKillGoesOnToTheNearestHostileAndPassesOverAPlayer() throws ReflectiveOperationException {
    doReturn(true).when(host).masterworked(any());
    FakeLiving husk = hostile(12D, 0.5D);
    husk.setHealth(1D);
    FakePlayer opponent = platform.player("Opponent", 14D, 64D, 3D);
    FakeLiving brute = hostile(17D, -3D);

    fly(husk, 0);

    assertThat(hitOrder).doesNotContain(opponent.uuid()).containsExactly(husk.uuid(), brute.uuid());
  }

  private double distanceToFlight(Vec3 point) {
    double best = Double.MAX_VALUE;
    for (int index = 1; index < flown.size(); index++) {
      Vec3 from = flown.get(index - 1);
      Vec3 segment = flown.get(index).subtract(from);
      double length = segment.lengthSquared();
      double share = length <= 0.000001D ? 0D : Math.max(0D, Math.min(1D, point.subtract(from).dot(segment) / length));
      best = Math.min(best, point.distance(from.add(segment.multiply(share))));
    }
    return best;
  }

  private FakeLiving mob(double x, double z) {
    FakeLiving living = new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 64D, z));
    living.setHealth(1_000D);
    return world.add(living);
  }

  private FakeLiving hostile(double x, double z) {
    FakeLiving living = new FakeLiving(Id.minecraft("husk"), new Loc(world, x, 64D, z));
    living.trait(EntityTrait.MONSTER);
    living.trait(EntityTrait.ENEMY);
    return world.add(living);
  }

  /** Fires a seeking arrow carrying {@code passes} Piercing passes at {@code target} and flies it to the end. */
  private void fly(FakeLiving target, int passes) throws ReflectiveOperationException {
    fly(target, passes, false);
  }

  private void fly(FakeLiving target, int passes, boolean initialArc) throws ReflectiveOperationException {
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(world, 1D, 65.5D, 0.5D)));
    arrow.setShooter(owner);
    arrow.setVelocity(new Vec3(1.5D, 0D, 0D));
    arrow.setOnGround(false);
    admit(arrow, target, new HeartseekerPassBudget(passes, 0), initialArc);
    flown.add(arrow.location().position());
    ManualScheduler scheduler = platform.scheduler();
    for (int tick = 0; tick < FLIGHT_TICKS; tick++) {
      for (FakeProjectile flying : arrows()) {
        flying.setOnGround(false);
      }
      clock.addAndGet(50_000_000L);
      adaptation.onTick();
      scheduler.advance(1);
      immunity.replaceAll((UUID id, Integer ticks) -> Math.max(0, ticks - 1));
      for (FakeProjectile flying : arrows()) {
        move(flying);
      }
      for (FakeProjectile flying : arrows()) {
        if (pierced.getOrDefault(flying.uuid(), Set.of()).isEmpty()) {
          flown.add(flying.location().position());
        }
      }
    }
  }

  private List<FakeProjectile> arrows() {
    List<FakeProjectile> found = new ArrayList<>();
    for (EntityRef entity : world.entities()) {
      if (entity instanceof FakeProjectile projectile && projectile.isValid()
          && RangedHeartseeker.isSeekingProjectile(projectile)) {
        found.add(projectile);
      }
    }
    return found;
  }

  /** One vanilla arrow step: sweeps the path, hits the first mob, keeps flying only while it pierces. */
  private void move(FakeProjectile arrow) {
    Vec3 from = arrow.location().position();
    Vec3 velocity = arrow.velocity();
    Set<UUID> ignored = pierced.computeIfAbsent(arrow.uuid(), (UUID id) -> new HashSet<>());
    for (int step = 1; step <= 10; step++) {
      Vec3 at = from.add(velocity.multiply(step / 10D));
      for (EntityRef entity : new ArrayList<>(world.entities())) {
        if (!(entity instanceof FakeLiving living) || entity == owner || ignored.contains(living.uuid())
            || !grown(living.boundingBox()).contains(at)) {
          continue;
        }
        arrow.moveTo(new Loc(world, at.x(), at.y(), at.z()));
        if (!strike(arrow, living)) {
          return;
        }
        ignored.add(living.uuid());
      }
    }
    if (arrow.isValid()) {
      arrow.moveTo(new Loc(world, from.x() + velocity.x(), from.y() + velocity.y(), from.z() + velocity.z()));
    }
  }

  /** True when the arrow survives the strike and keeps flying. */
  private boolean strike(FakeProjectile arrow, FakeLiving victim) {
    ProjectileHitEvent hit = new ProjectileHitEvent(arrow, victim, null, null);
    adaptation.passThroughPreviousVictim(hit);
    if (hit.isCancelled()) {
      return true;
    }
    adaptation.on(hit);
    if (immunity.getOrDefault(victim.uuid(), 0) > 10) {
      remove(arrow);
      return false;
    }
    immunity.put(victim.uuid(), 20);
    hits.merge(victim.uuid(), 1, Integer::sum);
    hitOrder.add(victim.uuid());
    hitPoints.add(arrow.location().position());
    adaptation.on(new EntityDamageByEntityEvent(victim, arrow, owner, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
        false, FinalDamage.IDENTITY));
    victim.damage(4D, arrow);
    if (arrow.pierceLevel() <= 0) {
      remove(arrow);
      return false;
    }
    return arrow.isValid();
  }

  private void remove(FakeProjectile arrow) {
    if (!arrow.isValid()) {
      return;
    }
    arrow.remove();
    adaptation.on(new EntityRemoveEvent(arrow, null));
  }

  private static Box grown(Box box) {
    return new Box(box.minX() - 0.3D, box.minY() - 0.3D, box.minZ() - 0.3D, box.maxX() + 0.3D, box.maxY() + 0.3D,
        box.maxZ() + 0.3D);
  }

  private void admit(FakeProjectile arrow, LivingRef target, HeartseekerPassBudget budget, boolean initialArc)
      throws ReflectiveOperationException {
    Object snapshot = snapshot(target);
    Field lifecycleField = RangedHeartseeker.class.getDeclaredField("lifecycle");
    lifecycleField.setAccessible(true);
    long token = ((HeartseekerLifecycle) lifecycleField.get(adaptation)).current();
    Class<?> admissionType = nested("HomingAdmission");
    Constructor<?> admissionConstructor = admissionType.getDeclaredConstructors()[0];
    admissionConstructor.setAccessible(true);
    Object admission = admissionConstructor.newInstance(owner, owner.uuid(), arrow, snapshot, budget, 1.5D, initialArc,
        token);
    Method admitMethod = RangedHeartseeker.class.getDeclaredMethod("admitArrowOwned", admissionType);
    admitMethod.setAccessible(true);
    assertThat(admitMethod.invoke(adaptation, admission)).isNotNull();
  }

  private void putLock(LivingRef target) throws ReflectiveOperationException {
    Class<?> lockType = nested("Lock");
    Constructor<?> lockConstructor = lockType.getDeclaredConstructors()[0];
    lockConstructor.setAccessible(true);
    Object lock = lockConstructor.newInstance(snapshot(target), System.currentTimeMillis());
    Field locksField = RangedHeartseeker.class.getDeclaredField("locks");
    locksField.setAccessible(true);
    @SuppressWarnings("unchecked")
    Map<UUID, Object> locks = (Map<UUID, Object>) locksField.get(adaptation);
    locks.put(owner.uuid(), lock);
  }

  private Object snapshot(LivingRef target) throws ReflectiveOperationException {
    Constructor<?> snapshotConstructor = nested("TargetSnapshot").getDeclaredConstructors()[0];
    snapshotConstructor.setAccessible(true);
    Loc aim = target.location().add(0D, target.height() * 0.6D, 0D);
    return snapshotConstructor.newInstance(target, target.uuid(), world.uid(), target.location(), aim, false, true,
        false, false, clock.get());
  }

  private static Class<?> nested(String simpleName) {
    for (Class<?> type : RangedHeartseeker.class.getDeclaredClasses()) {
      if (type.getSimpleName().equals(simpleName)) {
        return type;
      }
    }
    throw new IllegalStateException("Missing nested type " + simpleName);
  }
}
