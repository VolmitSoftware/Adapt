package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.gui.GolemGuiSupport;
import art.arcane.adapt.content.golem.overseer.GolemSignal;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.PlacedAdaptations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemOverseerHooksTest extends AdaptTestBase {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000c4a1");

  private final WorldRef world = mock(WorldRef.class);
  private MockedStatic<GolemancyRuntime> runtime;
  private GolemRegistry registry;
  private GolemOverseer adaptation;
  private PlayerRef owner;

  @BeforeEach
  void construct() {
    registry = mock(GolemRegistry.class);
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    adaptation = spy(PlacedAdaptations.on(SkillGolemancy.ID, GolemOverseer::new));
    owner = mock(PlayerRef.class);
    lenient().when(owner.uuid()).thenReturn(OWNER);
    lenient().when(owner.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    lenient().when(owner.eyeLocation()).thenReturn(new Loc(world, 0D, 65.6D, 0D));
    lenient().when(owner.world()).thenReturn(world);
    lenient().when(AdaptCore.platform().host().player(OWNER)).thenReturn(owner);
  }

  @AfterEach
  void close() {
    adaptation.unregister();
    runtime.close();
  }

  @Test
  void followingListsOnlyFightingGolemsInFollowMode() {
    GolemHandle follower = golem(2, GolemMode.FOLLOW, GolemBody.IRON);
    GolemHandle worker = golem(3, GolemMode.WORK, GolemBody.IRON);
    GolemHandle copper = golem(1, GolemMode.FOLLOW, GolemBody.COPPER);
    when(registry.loadedOf(OWNER)).thenReturn(List.of(follower, worker, copper));

    assertThat(adaptation.following(owner, 10D)).containsExactly(follower);
  }

  @Test
  void orderCommandsTheBrainOnlyWhenSicWouldAllowTheTarget() {
    GolemHandle golem = golem(2, GolemMode.FOLLOW, GolemBody.IRON);
    LivingRef target = mock(MobRef.class);
    GolemBrain brain = mock(GolemBrain.class);
    runtime.when(() -> GolemancyRuntime.brain(golem.entity())).thenReturn(Optional.of(brain));
    doReturn(false).when(adaptation).canSic(owner, target);

    assertThat(adaptation.order(golem, target)).isFalse();
    verify(brain, never()).command(any(), anyLong());

    doReturn(true).when(adaptation).canSic(owner, target);

    assertThat(adaptation.order(golem, target)).isTrue();
    verify(brain).command(eq(target), anyLong());
  }

  @Test
  void sicTellsListenersWhichGolemsAnswer() {
    GolemHandle follower = golem(2, GolemMode.FOLLOW, GolemBody.IRON);
    when(registry.loadedOf(OWNER)).thenReturn(List.of(follower));
    LivingRef target = mock(MobRef.class);
    doReturn(2).when(adaptation).getActiveLevel(owner);
    doReturn(true).when(adaptation).canSic(owner, target);
    List<List<GolemHandle>> heard = new ArrayList<>();
    GolemOverseer.SicListener listener = (PlayerRef player, LivingRef sent, List<GolemHandle> answering) -> heard.add(answering);
    GolemOverseer.onSic(listener);
    try {
      assertThat(adaptation.sic(owner, target)).isTrue();
    } finally {
      GolemOverseer.clearSic(listener);
    }

    assertThat(heard).containsExactly(List.of(follower));
  }

  @Test
  void sicAtABlockWithNoCreatureTellsBlockListeners() {
    doReturn(2).when(adaptation).getActiveLevel(owner);
    GolemSignal stored = null;
    try (MockedStatic<GolemGuiSupport> support = mockStatic(GolemGuiSupport.class)) {
      do {
        stored = OverseerRules.next(stored, 2, adaptation.getConfig().sicLevel);
        adaptation.cycle(owner);
      } while (stored != GolemSignal.SIC);
      BlockRef block = mock(BlockRef.class);
      when(block.center()).thenReturn(new Loc(world, 4.5D, 65.5D, 0.5D));
      when(world.rayTraceBlock(any(Vec3.class), any(Vec3.class), anyDouble(), anyBoolean())).thenReturn(block);
      List<BlockRef> pointed = new ArrayList<>();
      BiConsumer<PlayerRef, BlockRef> listener = (PlayerRef player, BlockRef at) -> pointed.add(at);
      GolemOverseer.onSicBlock(listener);
      try {
        adaptation.send(owner);
      } finally {
        GolemOverseer.clearSicBlock(listener);
      }

      assertThat(pointed).containsExactly(block);
    }
  }

  private GolemHandle golem(double x, GolemMode mode, GolemBody body) {
    MobRef entity = mock(MobRef.class);
    lenient().when(entity.isValid()).thenReturn(true);
    lenient().when(entity.location()).thenReturn(new Loc(world, x, 64D, 0D));
    GolemState state = mock(GolemState.class);
    GolemHandle handle = mock(GolemHandle.class);
    lenient().when(handle.entity()).thenReturn(entity);
    lenient().when(handle.owner()).thenReturn(OWNER);
    lenient().when(handle.mode()).thenReturn(mode);
    lenient().when(handle.body()).thenReturn(body);
    lenient().when(handle.state()).thenReturn(state);
    return handle;
  }
}
