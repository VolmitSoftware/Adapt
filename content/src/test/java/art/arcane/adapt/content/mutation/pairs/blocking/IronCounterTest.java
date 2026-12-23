package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.VanillaFlight;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Blocking leading Golemancy, first ability: Iron Counter sends your golems leaping at whatever you parry. */
class IronCounterTest {
  private static final double PUNCH = 15D;

  @TempDir
  Path data;

  private final List<GolemHandle> golems = new ArrayList<>();
  private ShieldBench shield;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "golemancy", SkillGolemancy.class);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(shield.bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
  }

  @AfterEach
  void stop() {
    runtime.close();
    shield.close();
  }

  @Test
  void aParryBringsAGolemLeapingInForItsOwnPunchPlusTheStackBonus() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    ShieldMob golem = golem(10.5D, 0.5D, GolemBody.IRON, false);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.stacks(2);

    shield.parry(attacker);
    double counter = attacker.damageTaken();
    double lift = golem.velocity().y();
    fly(25);

    assertThat(counter).isCloseTo(3D, within(0.001D));
    assertThat(lift).isGreaterThan(0D);
    assertThat(golem.pathedTo()).isNull();
    assertThat(golem.location().distance(attacker.location())).isLessThan(2D);
    assertThat(attacker.damageTaken()).isCloseTo(3D + PUNCH + 2D, within(0.001D));
  }

  @Test
  void aGolemThatComesDownShortWalksInBeforeItStrikes() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    ShieldMob golem = golem(10.5D, 0.5D, GolemBody.IRON, false);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(10);
    assertThat(attacker.damageTaken()).isZero();
    assertThat(golem.pathedTo()).isNotNull();

    golem.moveTo(new Loc(shield.bench.world, 2.5D, SignatureBench.Y, 2.5D));
    shield.bench.advance(2);
    assertThat(attacker.damageTaken()).isCloseTo(PUNCH, within(0.001D));
  }

  @Test
  void aParryWithNoStacksStillSendsTheGolem() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    golem(6.5D, 0.5D, GolemBody.IRON, false);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    fly(25);

    assertThat(attacker.damageTaken()).isCloseTo(PUNCH, within(0.001D));
  }

  @Test
  void theTopLevelAddsMorePerStack() {
    shield.ability(AbilitySlot.FIRST, 3, IronCounter.class);
    golem(6.5D, 0.5D, GolemBody.IRON, false);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.stacks(2);

    shield.parry(attacker);
    fly(25);

    assertThat(attacker.damageTaken()).isCloseTo(3D + PUNCH + 4D, within(0.001D));
  }

  @Test
  void aBoundGolemThirtyBlocksAwayDoesNotAnswer() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    golem(30.5D, 0.5D, GolemBody.IRON, false);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(20);

    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void aBulwarkGolemTwentyFiveBlocksAwayStepsInAndStrikes() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    ShieldMob golem = golem(25.5D, 0.5D, GolemBody.IRON, true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(10);

    assertThat(golem.location().distance(attacker.location())).isLessThan(3D);
    assertThat(attacker.damageTaken()).isCloseTo(PUNCH, within(0.001D));
  }

  @Test
  void aBulwarkGolemPastItsRangeDoesNotAnswer() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    golem(34.5D, 0.5D, GolemBody.IRON, true);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(20);

    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void aBlockedArcSendsTheGolemWalkingInstead() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    ShieldMob golem = golem(8.5D, 0.5D, GolemBody.IRON, false);
    for (int y = SignatureBench.Y; y < SignatureBench.Y + 5; y++) {
      for (int z = -2; z <= 3; z++) {
        shield.bench.world.set(4, y, z, "stone");
      }
    }
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(2);

    assertThat(golem.pathedTo()).isNotNull();
    assertThat(golem.velocity().y()).isZero();
  }

  @Test
  void aCopperGolemNeverAnswers() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    golem(4.5D, 0.5D, GolemBody.COPPER, false);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.parry(attacker);
    shield.bench.advance(20);

    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void atMostThreeGolemsAnswerAtLevelOne() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    assertThat(golemsLeapingAmongSix()).isEqualTo(3);
  }

  @Test
  void atMostFourGolemsAnswerAtLevelTwo() {
    shield.ability(AbilitySlot.FIRST, 2, IronCounter.class);
    assertThat(golemsLeapingAmongSix()).isEqualTo(4);
  }

  @Test
  void atMostFiveGolemsAnswerAtLevelThree() {
    shield.ability(AbilitySlot.FIRST, 3, IronCounter.class);
    assertThat(golemsLeapingAmongSix()).isEqualTo(5);
  }

  private long golemsLeapingAmongSix() {
    List<ShieldMob> bodies = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      bodies.add(golem(3.5D + i, 0.5D, GolemBody.IRON, false));
    }
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    shield.parry(attacker);
    shield.bench.advance(1);
    return bodies.stream().filter((ShieldMob body) -> body.velocity().y() > 0D).count();
  }

  @Test
  void eachGolemWaitsFourSecondsBeforeAnsweringAgain() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    golem(6.5D, 0.5D, GolemBody.IRON, false);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    attacker.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    attacker.setHealth(1000D);

    shield.parry(attacker);
    fly(25);
    shield.parry(attacker);
    fly(25);

    assertThat(attacker.damageTaken()).isCloseTo(PUNCH, within(0.001D));
  }

  /** Lets {@code ticks} pass with every golem moving as the game moves it. */
  private void fly(int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      for (GolemHandle golem : golems) {
        ShieldMob body = (ShieldMob) golem.entity();
        Loc at = body.location();
        VanillaFlight moved = new VanillaFlight(at.position(), body.velocity(), body.isOnGround()).tick(SignatureBench.Y);
        body.moveTo(at.withPosition(moved.position()));
        body.setVelocity(moved.velocity());
        body.setOnGround(moved.onGround());
      }
      shield.bench.advance(1);
    }
  }

  private ShieldMob golem(double x, double z, GolemBody body, boolean summoned) {
    ShieldMob mob = ShieldMob.golem(shield.bench.platform, x, z);
    mob.setAttributeBase(Attributes.ATTACK_DAMAGE, PUNCH);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(shield.bench.player.uuid());
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(mock(GolemState.class));
    when(handle.body()).thenReturn(body);
    when(handle.summoned()).thenReturn(summoned);
    golems.add(handle);
    runtime.when(() -> GolemancyRuntime.handle(mob)).thenReturn(Optional.of(handle));
    return mob;
  }
}
