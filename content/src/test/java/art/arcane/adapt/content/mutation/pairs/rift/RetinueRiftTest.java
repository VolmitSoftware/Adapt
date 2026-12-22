package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.TeleportCause;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Rift leading Golemancy, first ability: Retinue Rift brings golems that follow you along a teleport. */
class RetinueRiftTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<GolemHandle> golems = new ArrayList<>();
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillGolemancy.class));
    RiftArrivalMoves.floor(bench);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(bench.player.uuid())).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void twoFollowingGolemsArriveBesideYouAfterAPearl() {
    bench.ability("rift", "golemancy", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "golemancy", AbilitySlot.FIRST, RetinueRift.class)).isNotNull();
    MobRef near = golem(3.5D, GolemMode.FOLLOW);
    MobRef second = golem(5.5D, GolemMode.FOLLOW);

    MobRef third = golem(7.5D, GolemMode.FOLLOW);
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(near.location().distance(bench.player.location())).isLessThan(3D);
    assertThat(second.location().distance(bench.player.location())).isLessThan(3D);
    assertThat(third.location().x()).isEqualTo(7.5D);
  }

  @Test
  void theTopLevelBringsThreeGolemsAlongABlink() {
    bench.ability("rift", "golemancy", AbilitySlot.FIRST, 3);
    List<MobRef> following = List.of(golem(3.5D, GolemMode.FOLLOW), golem(-6.5D, GolemMode.FOLLOW),
        golem(14.5D, GolemMode.FOLLOW));

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    for (MobRef golem : following) {
      assertThat(golem.location().distance(bench.player.location())).isLessThan(3D);
    }
  }

  @Test
  void golemsAtWorkAndOtherTeleportsStayPut() {
    bench.ability("rift", "golemancy", AbilitySlot.FIRST, 3);
    MobRef working = golem(3.5D, GolemMode.WORK);
    MobRef following = golem(4.5D, GolemMode.FOLLOW);

    RiftArrivalMoves.move(bench, RiftArrivalMoves.far(bench), TeleportCause.COMMAND);
    assertThat(following.location().x()).isEqualTo(4.5D);

    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(working.location().x()).isEqualTo(3.5D);
    assertThat(following.location().distance(bench.player.location())).isLessThan(3D);
  }

  private MobRef golem(double x, GolemMode mode) {
    RiftArrivalMob body = bench.world.add(new RiftArrivalMob(Id.minecraft("iron_golem"),
        new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    GolemState state = mock(GolemState.class);
    when(state.mode()).thenReturn(mode);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(state);
    golems.add(handle);
    return body;
  }
}
