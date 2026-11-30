package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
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

/** Blocking leading Golemancy, third ability: Hammer and Anvil has your golem launch what you bash toward it. */
class HammerAndAnvilTest {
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
  void aBashTowardTheGolemGetsTheMobPunchedUp() {
    shield.ability(AbilitySlot.THIRD, 1, HammerAndAnvil.class);
    golem(0.5D, 5.5D);
    FakeLiving target = shield.zombie(0.5D, 2D);

    double bash = shield.bash(target, 4D).damage();
    shield.bench.advance(5);

    assertThat(target.damageTaken()).isCloseTo(2D, within(0.001D));
    assertThat(target.velocity().y()).isCloseTo(0.9D, within(0.001D));
    assertThat(bash).isPositive();
  }

  @Test
  void theTopLevelPunchesHarderFromFartherAway() {
    shield.ability(AbilitySlot.THIRD, 3, HammerAndAnvil.class);
    golem(0.5D, 11D);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);
    shield.bench.advance(5);

    assertThat(target.damageTaken()).isCloseTo(4D, within(0.001D));
  }

  @Test
  void aGolemBehindYouDoesNotJoinIn() {
    shield.ability(AbilitySlot.THIRD, 3, HammerAndAnvil.class);
    golem(0.5D, -4D);
    FakeLiving target = shield.zombie(0.5D, 2D);

    shield.bash(target, 4D);
    shield.bench.advance(5);

    assertThat(target.damageTaken()).isZero();
  }

  private ShieldMob golem(double x, double z) {
    ShieldMob body = ShieldMob.golem(shield.bench.platform, x, z);
    body.setAttributeBase(Attributes.ATTACK_DAMAGE, 15D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(shield.bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(mock(GolemState.class));
    golems.add(handle);
    return body;
  }
}
