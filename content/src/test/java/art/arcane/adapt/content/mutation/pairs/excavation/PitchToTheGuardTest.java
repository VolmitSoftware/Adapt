package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.platform.event.player.UseResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Optional;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PitchToTheGuardTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillGolemancy.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    Ground.setUp(bench, "golemancy", AbilitySlot.SECOND, level, Map.of(ExcavationEarthMover.class, 1));
    if (level > 0) {
      assertThat(bench.handler("excavation", "golemancy", AbilitySlot.SECOND, PitchToTheGuard.class)).isNotNull();
    }
    return Ground.hostile(bench, Ground.find(bench, ExcavationEarthMover.class), 2.5D, 61D, 0.5D);
  }

  private FakeLiving extra(double x, double z) {
    return Ground.hostile(bench, Ground.find(bench, ExcavationEarthMover.class), x, 61D, z);
  }

  private EntityDamageEvent fall(FakeLiving mob, double damage) {
    return bench.adapt.post(new EntityDamageEvent(mob, DamageCause.FALL, Id.minecraft("fall"), damage, FinalDamage.IDENTITY));
  }

  private final List<GolemHandle> golems = new ArrayList<>();
  private MockedStatic<GolemancyRuntime> runtime;

  private void golemRuntime() {
    GolemRegistry registry = Mockito.mock(GolemRegistry.class);
    Mockito.when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = Mockito.mockStatic(GolemancyRuntime.class, Mockito.CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void closeRuntime() {
    if (runtime != null) {
      runtime.close();
    }
  }

  private DigMob golem(GolemCoreType core, double x, double z) {
    if (runtime == null) {
      golemRuntime();
    }
    DigMob body = bench.world.add(new DigMob(Id.minecraft("iron_golem"), new Loc(bench.world, x, 61D, z)));
    body.setAttributeBase(Attributes.ATTACK_DAMAGE, 10D);
    GolemHandle handle = Mockito.mock(GolemHandle.class);
    GolemState state = Mockito.mock(GolemState.class);
    Mockito.when(handle.entity()).thenReturn(body);
    Mockito.when(handle.state()).thenReturn(state);
    Mockito.when(state.cores()).thenReturn(List.of(core));
    golems.add(handle);
    return body;
  }

  private double struck(int level, UseKind kind) {
    FakeLiving zombie = learn(level);
    golem(GolemCoreType.GUARDIAN, 4.5D, 0.5D);
    kind.fire(bench);
    double heaved = zombie.damageTaken();
    bench.advance(25);
    return zombie.damageTaken() - heaved;
  }

  private enum UseKind {
    WAVE {
      @Override
      void fire(SignatureBench bench) {
        Ground.sneakUseAir(bench);
      }
    },
    DENIED_BLOCK {
      @Override
      void fire(SignatureBench bench) {
        Ground.sneakUseDeniedBlock(bench, UseResult.DEFAULT);
      }
    };

    abstract void fire(SignatureBench bench);
  }

  @Test
  void aSlammedMobIsThrownAtYourGuardianWhichStrikesIt() {
    assertThat(struck(1, UseKind.WAVE)).isCloseTo(15D, within(1.0E-9D));
  }

  @Test
  void theStrikeGrowsWithTheLevel() {
    assertThat(struck(2, UseKind.WAVE)).isCloseTo(17.5D, within(1.0E-9D));
  }

  @Test
  void levelThreeStrikesForDouble() {
    assertThat(struck(3, UseKind.WAVE)).isCloseTo(20D, within(1.0E-9D));
  }

  @Test
  void aWavePaperPostsOnADeniedBlockStillPitches() {
    assertThat(struck(1, UseKind.DENIED_BLOCK)).isCloseTo(15D, within(1.0E-9D));
  }

  @Test
  void withNoGuardianTheSlamIsPlain() {
    FakeLiving zombie = learn(3);
    golem(GolemCoreType.BREAKER, 4.5D, 0.5D);

    Ground.sneakUseAir(bench);
    double heaved = zombie.damageTaken();
    bench.advance(25);

    assertThat(zombie.damageTaken()).isEqualTo(heaved);
  }

  @Test
  void aGuardianBeyondTheRangeIsIgnoredAndOneInsideIsNot() {
    learn(1);
    DigMob far = golem(GolemCoreType.GUARDIAN, 14.5D, 0.5D);

    Ground.sneakUseAir(bench);
    bench.advance(2);

    assertThat(far.modifier(Attributes.MOVEMENT_SPEED, Id.adapt("excavation/pitch_to_the_guard"))).isNull();
  }

  @Test
  void levelTwoReachesAGuardianThatLevelOneCannot() {
    learn(2);
    DigMob far = golem(GolemCoreType.GUARDIAN, 14.5D, 0.5D);

    Ground.sneakUseAir(bench);
    bench.advance(2);

    assertThat(far.modifier(Attributes.MOVEMENT_SPEED, Id.adapt("excavation/pitch_to_the_guard"))).isNotNull();
  }

  @Test
  void golemsInRangeRunFasterForFiveSecondsThenSlowDown() {
    learn(1);
    DigMob guard = golem(GolemCoreType.GUARDIAN, 4.5D, 0.5D);
    DigMob breaker = golem(GolemCoreType.BREAKER, 5.5D, 0.5D);
    Id key = Id.adapt("excavation/pitch_to_the_guard");

    Ground.sneakUseAir(bench);
    bench.advance(2);

    assertThat(guard.modifier(Attributes.MOVEMENT_SPEED, key).amount()).isCloseTo(0.25D, within(1.0E-9D));
    assertThat(breaker.modifier(Attributes.MOVEMENT_SPEED, key)).isNotNull();

    bench.advance(110);

    assertThat(guard.modifier(Attributes.MOVEMENT_SPEED, key)).isNull();
    assertThat(breaker.modifier(Attributes.MOVEMENT_SPEED, key)).isNull();
  }
}
