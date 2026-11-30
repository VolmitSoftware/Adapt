package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class EmberMendingTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private MockedStatic<GolemancyRuntime> runtime;
  private final List<GolemHandle> golems = new ArrayList<>();

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillGolemancy.class, "golemancy");
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(nether.bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void stop() {
    runtime.close();
    nether.close();
  }

  @Test
  void aLeechMomentMendsNearbyGolems() {
    EmberMending ability = nether.learn(AbilitySlot.SECOND, 1, EmberMending.class);
    ability.getConfig().leechChance = 1D;
    NetherMob golem = golem(3D);

    nether.burn(1D);

    assertThat(golem.health()).isEqualTo(12D);
  }

  @Test
  void theTopLevelMendsMore() {
    EmberMending ability = nether.learn(AbilitySlot.SECOND, 3, EmberMending.class);
    ability.getConfig().leechChance = 1D;
    NetherMob golem = golem(3D);

    nether.burn(1D);

    assertThat(golem.health()).isEqualTo(14D);
  }

  @Test
  void farGolemsAreLeftAlone() {
    EmberMending ability = nether.learn(AbilitySlot.SECOND, 3, EmberMending.class);
    ability.getConfig().leechChance = 1D;
    NetherMob golem = golem(20D);

    nether.burn(1D);

    assertThat(golem.health()).isEqualTo(10D);
  }

  private NetherMob golem(double x) {
    NetherMob body = nether.bench.world.add(new NetherMob(Id.minecraft("iron_golem"),
        new Loc(nether.bench.world, x, SignatureBench.Y, 0.5D)));
    body.setHealth(10D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(nether.bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    golems.add(handle);
    return body;
  }
}
