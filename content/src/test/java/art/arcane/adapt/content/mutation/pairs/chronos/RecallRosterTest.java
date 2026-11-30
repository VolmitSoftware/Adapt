package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.TeleportCause;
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
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Chronos leading Golemancy, second ability: an Instant Recall takes nearby golems back with you. */
class RecallRosterTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench recall;
  private MockedStatic<GolemancyRuntime> runtime;
  private final List<GolemHandle> golems = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillGolemancy.class));
    recall = new RecallKitBench(bench);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void aNearbyGolemReturnsToItsSpotWithHalfItsLostHealth() {
    bench.ability("chronos", "golemancy", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("chronos", "golemancy", AbilitySlot.SECOND, RecallRoster.class)).isNotNull();
    Golem golem = golem(3.5D);
    recall.mark();
    golem.at = new Loc(bench.world, 7.5D, SignatureBench.Y, 0.5D);
    golem.health = 40D;
    recall.walkTo(5.5D, 0.5D);

    recall.recall();

    assertThat(golem.at.x()).isEqualTo(3.5D);
    assertThat(golem.health).isCloseTo(70D, within(1.0E-9D));
  }

  @Test
  void aGolemBeyondReachStaysWhereItIs() {
    bench.ability("chronos", "golemancy", AbilitySlot.SECOND, 1);
    Golem golem = golem(7.5D);
    recall.mark();
    golem.at = new Loc(bench.world, 30.5D, SignatureBench.Y, 0.5D);
    recall.walkTo(5.5D, 0.5D);

    recall.recall();

    assertThat(golem.at.x()).isEqualTo(30.5D);
  }

  private Golem golem(double x) {
    Golem golem = new Golem();
    golem.at = new Loc(bench.world, x, SignatureBench.Y, 0.5D);
    MobRef body = mock(MobRef.class);
    UUID id = UUID.randomUUID();
    when(body.uuid()).thenReturn(id);
    when(body.isValid()).thenReturn(true);
    when(body.maxHealth()).thenReturn(100D);
    when(body.location()).thenAnswer(invocation -> golem.at);
    when(body.health()).thenAnswer(invocation -> golem.health);
    doAnswer(invocation -> {
      golem.health = invocation.getArgument(0, Double.class);
      return null;
    }).when(body).setHealth(anyDouble());
    doAnswer(invocation -> {
      golem.at = invocation.getArgument(0, Loc.class);
      return CompletableFuture.completedFuture(true);
    }).when(body).teleport(any(Loc.class), any(TeleportCause.class));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    golems.add(handle);
    return golem;
  }

  private static final class Golem {
    private Loc at;
    private double health = 100D;
  }
}
