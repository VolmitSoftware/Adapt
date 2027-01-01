package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.FxHost;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * In a crowd every listener gets a bounded number of decorative sounds, near ones first and chords whole. Functional
 * effects, gameplay sounds and a player's own effects are never counted, and a small group hears everything.
 */
class FxCrowdTest {
  private static final int CROWD = 100;
  private static final int CHORDS = 40;
  private static final double RANGE = 16D;

  private final List<PlayerRef> players = new ArrayList<>();
  private final List<AdaptPlayer> online = new ArrayList<>();
  private final Map<PlayerRef, Integer> sounds = new HashMap<>();
  private final Map<PlayerRef, Integer> particles = new HashMap<>();
  private WorldRef world;
  private MockedStatic<Tasks> scheduling;

  @BeforeEach
  void install() {
    AdaptCore core = TestCores.install();
    FxHost fx = core.getPlatform().fx();
    doAnswer(call -> particles.merge(call.getArgument(0), 1, Integer::sum)).when(fx).particle(any(PlayerRef.class),
        any(ParticleSpec.class), anyDouble(), anyDouble(), anyDouble(), anyInt(), anyDouble(), anyDouble(), anyDouble(),
        anyDouble(), anyBoolean());
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    AdaptServer server = mock(AdaptServer.class);
    TestCores.setField(core, "adaptServer", server);
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(online);
    FxViewers.reset();
    FxViewers.bumpTick();
    FxBudget.resetTick();
    scheduling = SchedulerForwarding.mockTasks();
    scheduling.when(() -> Tasks.runEntity(any(PlayerRef.class), any(Runnable.class))).thenAnswer(call -> {
      call.<Runnable>getArgument(1).run();
      return true;
    });
  }

  @AfterEach
  void clear() {
    scheduling.close();
    FxViewers.reset();
    FxBudget.resetTick();
    TestCores.clear();
  }

  @Test
  void aListenerInACrowdHearsABoundedNumberOfDecorativeSoundsAndNearOnesFirst() {
    gather(CROWD);

    playChords(decorative(FxPriority.COMBAT));

    int near = heard(players.getFirst());
    int far = heard(players.getLast());
    assertThat(near).isGreaterThan(far).isLessThanOrEqualTo(FxBudget.CROWD_SOUND_CAP);
    assertThat(far).isPositive();
    assertThat(players).allSatisfy((PlayerRef player) -> assertThat(heard(player) % 2).isZero());
    assertThat(sounds.values().stream().mapToInt(Integer::intValue).sum()).isLessThan(CROWD * CHORDS * 2 / 5);
  }

  @Test
  void aNearSoundStillReachesAListenerFarSoundsHaveFilled() {
    gather(CROWD);
    PlayerRef far = players.getLast();
    playChords(decorative(FxPriority.COMBAT));
    int before = heard(far);

    WorldEmitter.create(world, RANGE, 64D, 0D, FxPriority.COMBAT, 24D, false, true, Fx.WHITE)
        .sound(Sounds.UI_BUTTON_CLICK, 1F, 1F);

    assertThat(heard(far)).isEqualTo(before + 1);
  }

  @Test
  void aSmallGroupHearsEverything() {
    gather(FxBudget.CROWD);

    playChords(decorative(FxPriority.AMBIENT));

    assertThat(players).allSatisfy((PlayerRef player) -> assertThat(heard(player)).isEqualTo(CHORDS * 2));
  }

  @Test
  void functionalAndGameplaySoundsReachTheWholeCrowd() {
    gather(CROWD);
    playChords(decorative(FxPriority.COMBAT));
    Map<PlayerRef, Integer> before = Map.copyOf(sounds);

    playChords(decorative(FxPriority.GAMEPLAY));
    playChords(Fx.open(owner(), new Loc(world, 0D, 64D, 0D), FxPriority.AMBIENT, FxKind.FUNCTIONAL, null));

    assertThat(players).allSatisfy((PlayerRef player) ->
        assertThat(heard(player) - before.get(player)).isEqualTo(CHORDS * 4));
  }

  @Test
  void aFunctionalTimelineReachesTheWholeCrowd() {
    gather(CROWD);
    FxTimeline timeline = FxTimeline.at(owner(), new Loc(world, 0D, 64D, 0D), FxKind.FUNCTIONAL, null)
        .priority(FxPriority.TRANSITION)
        .duration(CHORDS)
        .frame((FxEmitter emitter, int tick, double progress) -> emitter.sound(Sounds.UI_BUTTON_CLICK, 1F, 1F));

    for (int frame = 0; frame < CHORDS; frame++) {
      timeline.advance(false);
    }

    assertThat(players).allSatisfy((PlayerRef player) -> assertThat(heard(player)).isEqualTo(CHORDS));
  }

  @Test
  void aPlayerHearsAllOfTheirOwnEffect() {
    gather(CROWD);
    PlayerRef cause = players.getLast();

    playChords(decorative(FxPriority.COMBAT).caused(FxKind.AESTHETIC, cause));

    assertThat(heard(cause)).isEqualTo(CHORDS * 2);
    assertThat(heard(players.get(CROWD - 2))).isLessThan(CHORDS);
  }

  @Test
  void theSoundCountStartsOverWithTheNextSnapshot() {
    gather(CROWD);
    playChords(decorative(FxPriority.COMBAT));
    int first = heard(players.getFirst());

    for (int tick = 0; tick < 5; tick++) {
      FxViewers.bumpTick();
    }
    playChords(decorative(FxPriority.COMBAT));

    assertThat(heard(players.getFirst())).isEqualTo(first * 2);
  }

  @Test
  void aTeleportInTheCrowdDoesNotStartTheSoundCountOver() {
    gather(CROWD);
    playChords(decorative(FxPriority.COMBAT));
    int first = heard(players.getFirst());

    FxViewers.stale();
    playChords(decorative(FxPriority.COMBAT));

    assertThat(heard(players.getFirst())).isEqualTo(first);
  }

  @Test
  void soundsWithinAnEffectsReachDoNotSearchForListenersAgain() {
    gather(CROWD);
    WorldEmitter emitter = decorative(FxPriority.COMBAT);
    clearInvocations(world);

    playChords(emitter);

    verify(world, never()).uid();
    assertThat(heard(players.getFirst())).isPositive();
  }

  @Test
  void aSnapshotBuiltBetweenTwoWindowsStillCountsOnce() {
    for (int tick = 0; tick < 2; tick++) {
      FxViewers.bumpTick();
    }
    gather(CROWD);
    playChords(decorative(FxPriority.COMBAT));
    int first = heard(players.getFirst());

    for (int tick = 0; tick < 4; tick++) {
      FxViewers.bumpTick();
      playChords(decorative(FxPriority.COMBAT));
    }

    assertThat(heard(players.getFirst())).isEqualTo(first);
  }

  @Test
  void viewersWhoseClientPlayedTheCueSpendNothingOnItsFallback() {
    gather(CROWD);
    Set<PlayerRef> modded = new HashSet<>(players.subList(0, CROWD / 2));
    Predicate<PlayerRef> plays = modded::contains;
    FxEmitter rest = WorldEmitter.split(decorative(FxPriority.COMBAT), plays, (PlayerRef player) -> {
    });

    playChords(rest);
    rest.particle(Particles.FLAME, 2, 0D, 0D, 0D, 0D, 0D);

    assertThat(rest.viewerCount()).isEqualTo(CROWD);
    assertThat(FxBudget.usedPackets()).isEqualTo(CROWD);
    assertThat(modded).allSatisfy((PlayerRef player) -> {
      assertThat(heard(player)).isZero();
      assertThat(particles).doesNotContainKey(player);
    });

    playChords(decorative(FxPriority.COMBAT));

    assertThat(modded).allSatisfy((PlayerRef player) -> assertThat(heard(player)).isPositive());
  }

  @Test
  void packetsAFullViewerDidNotTakeGoBackToTheBudget() {
    gather(1);
    FxEmitter emitter = decorative(FxPriority.GAMEPLAY);
    for (int emission = 0; emission < FxBudget.PER_VIEWER_EMISSION_CAP; emission++) {
      emitter.particle(Particles.FLAME, 1, 0D, 0D, 0D, 0D, 0D);
    }

    emitter.particle(Particles.FLAME, 8, 0D, 0D, 0D, 0D, 0D);

    assertThat(particles.get(players.getFirst())).isEqualTo(FxBudget.PER_VIEWER_EMISSION_CAP);
    assertThat(FxBudget.usedPackets()).isEqualTo(FxBudget.PER_VIEWER_EMISSION_CAP);
  }

  @Test
  void decorationInACrowdLeavesRoomForFunctionalParticles() {
    gather(FxBudget.CROWD + 1);
    FxEmitter decoration = decorative(FxPriority.AMBIENT);
    for (int emission = 0; emission < FxBudget.PER_VIEWER_EMISSION_CAP; emission++) {
      decoration.particle(Particles.FLAME, 1, 0D, 0D, 0D, 0D, 0D);
    }
    int decorated = particles.get(players.getFirst());

    decorative(FxPriority.AMBIENT).caused(FxKind.FUNCTIONAL, null).particle(Particles.END_ROD, 1, 0D, 0D, 0D, 0D, 0D);

    assertThat(decorated).isEqualTo(FxBudget.PER_VIEWER_EMISSION_CAP / 2);
    assertThat(players).allSatisfy((PlayerRef player) -> assertThat(particles.get(player)).isEqualTo(decorated + 1));
  }

  @Test
  void decorationInASmallGroupLeavesRoomForGameplayParticles() {
    gather(1);
    FxEmitter decoration = decorative(FxPriority.AMBIENT);
    FxEmitter gameplay = decorative(FxPriority.GAMEPLAY);
    for (int emission = 0; emission <= FxBudget.PER_VIEWER_EMISSION_CAP; emission++) {
      decoration.particle(Particles.FLAME, 1, 0D, 0D, 0D, 0D, 0D);
    }
    int decorated = particles.get(players.getFirst());

    for (int emission = 0; emission <= FxBudget.PER_VIEWER_EMISSION_CAP; emission++) {
      gameplay.particle(Particles.END_ROD, 1, 0D, 0D, 0D, 0D, 0D);
    }

    assertThat(decorated).isEqualTo(FxBudget.PER_VIEWER_EMISSION_CAP);
    assertThat(particles.get(players.getFirst())).isEqualTo(decorated + FxBudget.PER_VIEWER_EMISSION_CAP);
  }

  @Test
  void aPlayerInACrowdKeepsTheirOwnParticles() {
    gather(CROWD);
    PlayerRef cause = players.getLast();
    FxEmitter others = decorative(FxPriority.AMBIENT);
    for (int emission = 0; emission < FxBudget.PER_VIEWER_EMISSION_CAP; emission++) {
      others.particle(Particles.FLAME, 1, 0D, 0D, 0D, 0D, 0D);
    }
    int before = particles.get(cause);

    decorative(FxPriority.AMBIENT).caused(FxKind.AESTHETIC, cause).particle(Particles.END_ROD, 1, 0D, 0D, 0D, 0D, 0D);

    assertThat(particles.get(cause)).isEqualTo(before + 1);
    assertThat(particles.get(players.getFirst())).isEqualTo(before);
  }

  private WorldEmitter decorative(FxPriority priority) {
    return WorldEmitter.create(world, 0D, 64D, 0D, priority, 24D, true, true, Fx.WHITE);
  }

  private static void playChords(FxEmitter emitter) {
    for (int chord = 0; chord < CHORDS; chord++) {
      emitter.chord(Sounds.UI_BUTTON_CLICK, 1F, 1F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 1F, 1.2F);
    }
  }

  private int heard(PlayerRef player) {
    return sounds.getOrDefault(player, 0);
  }

  /** {@code count} players in a line from the origin to the edge of a normal sound's range. */
  private void gather(int count) {
    for (int index = 0; index < count; index++) {
      PlayerRef player = mock(PlayerRef.class);
      when(player.uuid()).thenReturn(UUID.randomUUID());
      doAnswer(call -> sounds.merge(player, 1, Integer::sum)).when(player).playSound(any(Loc.class), any(Id.class),
          any(SoundCategory.class), anyFloat(), anyFloat());
      AdaptPlayer runtime = mock(AdaptPlayer.class);
      when(runtime.getData()).thenReturn(new PlayerData());
      when(runtime.getPlayer()).thenReturn(player);
      double x = count == 1 ? 0D : RANGE * index / (count - 1);
      when(runtime.getFxPosition()).thenReturn(new AdaptPlayer.FxPosition(world, x, 64D, 0D));
      players.add(player);
      online.add(runtime);
    }
  }

  private static ContentComponent owner() {
    ContentComponent owner = mock(ContentComponent.class);
    when(owner.getId()).thenReturn(Id.adapt("test"));
    return owner;
  }
}
