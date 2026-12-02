package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.internal.LevelGate;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.platform.PlatformLog;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MockedEngine;
import art.arcane.adapt.testkit.RuntimeSpy;
import art.arcane.adapt.testkit.StandInBolts;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;

/** Where bolts exist, a Ricochet Bolt shot still flies as the projectile that was launched. */
class RicochetBoltLaunchTest {
  @TempDir
  Path dataDirectory;

  private AdaptCore previousCore;
  private PlatformLog previousLog;
  private TestPlatform platform;
  private MockedEngine engine;
  private RangedRicochetBolt adaptation;
  private StandInBolts bolts;

  @BeforeEach
  void installPlatform() {
    previousCore = AdaptCore.current();
    previousLog = AdaptEnvironment.log();
    AdaptEnvironment.install(previousLog, () -> dataDirectory);
    platform = TestPlatform.builder(dataDirectory).build();
    engine = new MockedEngine(TestCores.install(platform.platform()));
    adaptation = engine.adaptation(engine.skill(SkillRanged::new), RangedRicochetBolt::new);
    AdaptationHost host = RuntimeSpy.install(adaptation, adaptation);
    doReturn(1).when(host).activeLevel(any(), any(LevelGate.class), any(), any(), any(), anyBoolean());
    doAnswer(call -> call.<PlayerPreference<?>>getArgument(1).defaultValue()).when(host).preference(any(), any());
    doReturn(true).when(host).allows(any(), any(), any(), any());
    doNothing().when(host).addStat(any(PlayerRef.class), anyString(), anyDouble());
    bolts = StandInBolts.install();
  }

  @AfterEach
  void restoreCore() {
    bolts.close();
    if (engine != null) {
      engine.close();
    }
    AdaptEnvironment.install(previousLog, () -> null);
    TestCores.use(previousCore);
  }

  @ParameterizedTest
  @ValueSource(strings = {"arrow", "trident"})
  void launchedShotIsNeverSwappedForABolt(String type) {
    FakePlayer owner = platform.player("Archer", 0.5D, 64D, 0.5D);
    FakeProjectile shot = platform.world().add(new FakeProjectile(Id.minecraft(type),
        new Loc(platform.world(), 1D, 65.5D, 0.5D)));
    shot.setShooter(owner);
    shot.setVelocity(new Vec3(3D, 0D, 0D));

    adaptation.on(new ProjectileLaunchEvent(shot));

    assertThat(bolts.requests()).isZero();
    assertThat(shot.isValid()).isTrue();
  }
}
