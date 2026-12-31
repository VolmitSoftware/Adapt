package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.AdaptPlatform;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChronosRecallHistoryTest {
  @Test
  void aSampleReadsTheWholePoseFromOneLocation() {
    PlayerRef player = mock(PlayerRef.class);
    Loc at = new Loc(new FakeWorld("world"), 1D, 62D, 3D, 45F, -12F);
    when(player.location()).thenReturn(at);
    when(player.world()).thenReturn(at.world());

    ChronosRecallHistory.Snapshot sample = ChronosRecallHistory.snapshotFromPlayer(player, 100L);

    verify(player).location();
    assertThat(sample.worldKey()).isEqualTo(at.world().key().toString());
    assertThat(sample.x()).isEqualTo(at.x());
    assertThat(sample.yaw()).isEqualTo(at.yaw());
    assertThat(sample.pitch()).isEqualTo(at.pitch());
  }

  @Test
  void ticksSampleAStationaryLearnerWithoutEnumeratingTheOtherPlayers(@TempDir Path data) throws Exception {
    SignatureBench bench = new SignatureBench(data, List.of(SkillChronos.class));
    try {
      for (int index = 1; index < 100; index++) {
        bench.platform.player("Other" + index, index, SignatureBench.Y, 0D);
      }
      ChronosInstantRecall recall = (ChronosInstantRecall) bench.registry.getAdaptation(ChronosInstantRecall.ID);
      ChronosRewind rewind = (ChronosRewind) bench.registry.getAdaptation(ChronosRewind.ID);
      PlayerSkillLine line = bench.profile.getData().getSkillLine("chronos");
      line.setAdaptation(recall, 1);
      line.setAdaptation(rewind, 1);
      line.markGrantedLevels(rewind, 0, 1, true);

      AdaptPlatform live = AdaptApi.platform();
      PlatformHost host = mock(PlatformHost.class, delegatesTo(live.host()));
      AdaptPlatform observed = new AdaptPlatform(host, live.scheduler(), live.fx(), live.viewers(), live.menus(),
          live.permissions(), live.protection(), live.recipes());
      try (MockedStatic<AdaptApi> api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS)) {
        api.when(AdaptApi::platform).thenReturn(observed);
        recall.onTick();
        rewind.onTick();
        verify(host, never()).onlinePlayers();
      }

      ChronosRecallHistory history = (ChronosRecallHistory) field(recall, "history");
      Map<?, ?> trails = (Map<?, ?>) field(rewind, "trails");
      assertThat(history.trail(bench.player.uuid())).isNotEmpty();
      assertThat(trails.get(bench.player.uuid())).isInstanceOf(ChronosRewindTrail.class);
      line.setAdaptation(rewind, 0);
      rewind.onTick();
      assertThat(trails).isEmpty();
    } finally {
      bench.close();
    }
  }

  @Test
  @SuppressWarnings("unchecked")
  void noLearnersStillClearsExpiredCooldownsAndKeepsLiveOnes(@TempDir Path data) throws Exception {
    SignatureBench bench = new SignatureBench(data, List.of(SkillChronos.class));
    try {
      ChronosInstantRecall recall = (ChronosInstantRecall) bench.registry.getAdaptation(ChronosInstantRecall.ID);
      ChronosRewind rewind = (ChronosRewind) bench.registry.getAdaptation(ChronosRewind.ID);
      Map<UUID, Long> shared = (Map<UUID, Long>) field(rewind, "SHARED_COOLDOWNS");
      Map<UUID, Long> personal = (Map<UUID, Long>) field(recall, "cooldowns");
      UUID expired = UUID.randomUUID();
      UUID running = bench.player.uuid();
      long until = System.currentTimeMillis() + 60_000L;
      for (Map<UUID, Long> cooldowns : List.of(shared, personal)) {
        cooldowns.put(expired, 1L);
        cooldowns.put(running, until);
      }
      try {
        assertThat(rewind.hasTickDemand()).isTrue();
        assertThat(recall.hasTickDemand()).isTrue();
        rewind.onTick();
        recall.onTick();
        assertThat(shared).doesNotContainKey(expired).containsEntry(running, until);
        assertThat(personal).doesNotContainKey(expired).containsEntry(running, until);
      } finally {
        shared.remove(expired);
        shared.remove(running);
      }
    } finally {
      bench.close();
    }
  }

  private static Object field(Object owner, String name) throws ReflectiveOperationException {
    Field field = owner.getClass().getDeclaredField(name);
    field.setAccessible(true);
    return field.get(owner);
  }
}
