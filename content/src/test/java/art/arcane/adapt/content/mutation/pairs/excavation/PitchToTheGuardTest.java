package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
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

import java.nio.file.Path;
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

  private final java.util.List<art.arcane.adapt.content.golem.GolemHandle> golems = new java.util.ArrayList<>();
  private org.mockito.MockedStatic<art.arcane.adapt.content.golem.GolemancyRuntime> runtime;

  private void golemRuntime() {
    art.arcane.adapt.content.golem.GolemRegistry registry = org.mockito.Mockito.mock(art.arcane.adapt.content.golem.GolemRegistry.class);
    org.mockito.Mockito.when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = org.mockito.Mockito.mockStatic(art.arcane.adapt.content.golem.GolemancyRuntime.class, org.mockito.Mockito.CALLS_REAL_METHODS);
    runtime.when(art.arcane.adapt.content.golem.GolemancyRuntime::registry).thenReturn(java.util.Optional.of(registry));
  }

  @AfterEach
  void closeRuntime() {
    if (runtime != null) {
      runtime.close();
    }
  }

  private DigMob golem(art.arcane.adapt.content.golem.GolemCoreType core, double x, double z,
                       art.arcane.adapt.content.golem.GolemAnchor chest) {
    if (runtime == null) {
      golemRuntime();
    }
    DigMob body = bench.world.add(new DigMob(Id.minecraft("iron_golem"), new Loc(bench.world, x, 61D, z)));
    body.setAttributeBase(art.arcane.adapt.api.attribute.Attributes.ATTACK_DAMAGE, 10D);
    art.arcane.adapt.content.golem.GolemHandle handle = org.mockito.Mockito.mock(art.arcane.adapt.content.golem.GolemHandle.class);
    art.arcane.adapt.content.golem.GolemState state = org.mockito.Mockito.mock(art.arcane.adapt.content.golem.GolemState.class);
    org.mockito.Mockito.when(handle.entity()).thenReturn(body);
    org.mockito.Mockito.when(handle.state()).thenReturn(state);
    org.mockito.Mockito.when(state.cores()).thenReturn(List.of(core));
    org.mockito.Mockito.when(state.homeChest()).thenReturn(chest);
    golems.add(handle);
    return body;
  }

  @Test
  void aLaunchedMobIsThrownAtYourGuardianWhichStrikesIt() {
    FakeLiving zombie = learn(1);
    golem(art.arcane.adapt.content.golem.GolemCoreType.GUARDIAN, 4.5D, 0.5D, null);

    Ground.sneakUseAir(bench);
    double heaved = zombie.damageTaken();
    bench.advance(25);

    assertThat(zombie.damageTaken() - heaved).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void aWavePaperPostsOnADeniedBlockStillPitches() {
    FakeLiving zombie = learn(1);
    golem(art.arcane.adapt.content.golem.GolemCoreType.GUARDIAN, 4.5D, 0.5D, null);

    Ground.sneakUseDeniedBlock(bench, UseResult.DEFAULT);
    double heaved = zombie.damageTaken();
    bench.advance(25);

    assertThat(zombie.damageTaken() - heaved).isCloseTo(12D, within(1.0E-9D));
  }

  @Test
  void withNoGuardianTheLaunchIsPlain() {
    FakeLiving zombie = learn(3);

    Ground.sneakUseAir(bench);
    double heaved = zombie.damageTaken();
    bench.advance(25);

    assertThat(zombie.damageTaken()).isEqualTo(heaved);
  }
}
